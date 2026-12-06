package org.quarkword.posts.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.hibernate.Session;
import org.hibernate.query.NativeQuery;
import org.quarkword.core.SiteContext;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.persistence.runtime.Dialects;
import org.quarkword.persistence.runtime.QuarkWordJsonFormatMapper;
import org.quarkword.posts.PostException;

/**
 * Inserts new post rows, with native SQL that names the row's site explicitly (it must be the bound site). Two kinds of
 * insert:
 *
 * <p><b>A kept id</b> (WordPress's {@code import_id}): the new post takes the id it was given when no post of the
 * network has it. Post ids are unique across sites, so "free" means free in the whole post table: the check
 * deliberately reads every site's rows by id. On PostgreSQL the identity is first moved to at least the kept id, so that
 * from then on no ordinary insert can draw it; it only ever moves forward. A step of up to {@value #STEP_BY_DRAWS}
 * values is taken by drawing them one at a time, a longer one by one {@code setval}, which could move the identity
 * back only if more than that many values were drawn inside one statement. MySQL moves its auto-increment counter past
 * an explicit id by itself. On MySQL, an id the check finds free is also probed with a locking read that does not wait
 * ({@code for share nowait}): an id held by another transaction's uncommitted insert counts as taken at once, so the
 * import neither waits for that transaction nor locks the other site's new post. An insert that still meets the id
 * inserts nothing ({@code on conflict do nothing} on PostgreSQL, {@code on duplicate key update} on MySQL), and the post
 * takes a new id in the same transaction.
 *
 * <p><b>A new id</b>: an ordinary insert draws its id from the identity, then stores the row, which for a large post
 * takes milliseconds before the id reaches the primary key. A kept-id insert of the same id in that window wins the
 * id. The ordinary insert therefore tolerates a primary-key conflict and draws again: on PostgreSQL with
 * {@code on conflict do nothing}, up to {@value #ATTEMPTS} times, which never aborts the transaction; on MySQL by
 * catching the duplicate-key error on the primary key once, which rolls back only the statement.
 */
@SiteScopedNativeSql
@ApplicationScoped
public class PostInserts {

    /** The longest move of the PostgreSQL identity made by drawing values one at a time. */
    static final long STEP_BY_DRAWS = 1000;

    /** How many ids an ordinary insert draws on PostgreSQL before it gives up. */
    static final int ATTEMPTS = 3;

    private static final int MYSQL_DUPLICATE_KEY = 1062;
    private static final int MYSQL_LOCK_NOWAIT = 3572;

    private static final String SEQUENCE = "cast(pg_get_serial_sequence('qw_post', 'id') as regclass)";
    private static final String LAST_VALUE = "select coalesce(pg_sequence_last_value(" + SEQUENCE + "), 0)";
    private static final String DRAW = "select max(nextval(s.seq)) from (select " + SEQUENCE
            + " as seq) s cross join generate_series(1, cast(?1 as bigint))";
    private static final String SET = "select setval(s.seq, ?1) from (select " + SEQUENCE + " as seq) s"
            + " where coalesce(pg_sequence_last_value(s.seq), 0) < ?1";

    // every site's rows: ids are unique across the network
    private static final String TAKEN = "select count(*) from qw_post where id = ?1";
    private static final String MYSQL_PROBE = "select id from qw_post where id = ? for share nowait";

    private static final String COLUMNS = "site_id, type, status, slug, title, content, excerpt, author_id, parent_id,"
            + " menu_order, published_at, created_at, modified_at, comment_status, ping_status, password, sticky, guid,"
            + " meta, version";
    private static final int COLUMN_COUNT = 20;
    private static final String POSTGRESQL_KEPT = "insert into qw_post (id, " + COLUMNS + ") values (?1, "
            + placeholders(2, true) + ") on conflict (id) do nothing returning id";
    private static final String MYSQL_KEPT = "insert into qw_post (id, " + COLUMNS + ") values (?1, "
            + placeholders(2, false) + ") on duplicate key update id = last_insert_id(id)";
    private static final String MYSQL_RESET = "select last_insert_id(0)";
    private static final String MYSQL_FOUND = "select last_insert_id()";
    private static final String POSTGRESQL_NEW = "insert into qw_post (" + COLUMNS + ") values ("
            + placeholders(1, true) + ") on conflict (id) do nothing returning id";
    private static final String MYSQL_NEW = "insert into qw_post (" + COLUMNS + ") values ("
            + String.join(", ", Collections.nCopies(COLUMN_COUNT, "?")) + ")";

    @Inject
    PostRepository posts;

    @Inject
    PostsConfig config;

    @Inject
    SiteContext site;

    /**
     * Inserts {@code row}, a new post whose columns are filled, with the id {@code id}, and returns the stored row,
     * managed; empty when the id is out of range or taken (nothing is written then, and the caller inserts the row
     * with a new id). Runs in the caller's transaction, under the site's post lock.
     */
    Optional<PostEntity> insertKept(PostEntity row, long id) {
        requireBoundSite(row);
        if (id <= 0 || id > config.maxKeptId()) {
            return Optional.empty();
        }
        Session session = posts.getSession();
        posts.flush();
        boolean postgresql = Dialects.postgresql(session);
        if (postgresql) {
            moveIdentityTo(session, id);
        }
        if (session.createNativeQuery(TAKEN, Long.class).setParameter(1, id).getSingleResult() > 0) {
            return Optional.empty();
        }
        if (!postgresql && heldElsewhere(session, id)) {
            return Optional.empty();
        }
        boolean inserted = postgresql ? insertKeptPostgresql(session, row, id) : insertKeptMysql(session, row, id);
        return inserted ? Optional.of(posts.findById(id)) : Optional.empty();
    }

    /**
     * Inserts {@code row}, a new post whose columns are filled, with a new id, and returns the stored row, managed. An
     * id a kept-id insert took meanwhile is drawn again.
     */
    PostEntity insertNew(PostEntity row) {
        requireBoundSite(row);
        Session session = posts.getSession();
        posts.flush();
        long id = Dialects.postgresql(session) ? insertNewPostgresql(session, row) : insertNewMysql(session, row);
        return posts.findById(id);
    }

    /** The row's site must be the bound one, as the site listener requires of every insert. */
    private void requireBoundSite(PostEntity row) {
        if (!row.site().equals(site.siteId())) {
            throw new IllegalStateException("row for site " + row.site().value() + " written under site "
                    + site.siteId().value());
        }
    }

    /** Moves the PostgreSQL identity forward to at least {@code id}; never back. */
    private static void moveIdentityTo(Session session, long id) {
        long last = session.createNativeQuery(LAST_VALUE, Long.class).getSingleResult();
        if (last >= id) {
            return;
        }
        if (id - last <= STEP_BY_DRAWS) {
            // each draw is above the last value read, so drawing the difference reaches the id whatever runs alongside
            session.createNativeQuery(DRAW, Long.class)
                    .setParameter(1, id - last)
                    .getSingleResult();
        } else {
            session.createNativeQuery(SET, Long.class).setParameter(1, id).getResultList();
        }
    }

    /**
     * MySQL: whether the id is held by a row the check could not see yet, read with a locking read that fails at once
     * instead of waiting for an uncommitted insert (a row committed since the check counts as taken too). The error
     * is caught on the connection, so it rolls back only the statement and leaves the transaction usable.
     */
    private static boolean heldElsewhere(Session session, long id) {
        return session.doReturningWork(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(MYSQL_PROBE)) {
                statement.setLong(1, id);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next();
                }
            } catch (SQLException failure) {
                if (failure.getErrorCode() == MYSQL_LOCK_NOWAIT) {
                    return true;
                }
                throw failure;
            }
        });
    }

    private static boolean insertKeptPostgresql(Session session, PostEntity row, long id) {
        NativeQuery<Object> query = session.createNativeQuery(POSTGRESQL_KEPT, Object.class);
        query.setParameter(1, id);
        bind(query, row, 2);
        return !query.getResultList().isEmpty();
    }

    /**
     * MySQL reports a found duplicate as one affected row, and a row inserted with an explicit id leaves
     * {@code LAST_INSERT_ID()} alone: the duplicate clause sets it to the existing id instead, after a reset to 0 on
     * the same connection. The clause leaves the existing row unchanged.
     */
    private static boolean insertKeptMysql(Session session, PostEntity row, long id) {
        session.createNativeQuery(MYSQL_RESET, Long.class).getSingleResult();
        NativeQuery<Object> query = session.createNativeQuery(MYSQL_KEPT, Object.class);
        query.setParameter(1, id);
        bind(query, row, 2);
        query.executeUpdate();
        return session.createNativeQuery(MYSQL_FOUND, Long.class).getSingleResult() == 0;
    }

    private static long insertNewPostgresql(Session session, PostEntity row) {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            NativeQuery<Object> query = session.createNativeQuery(POSTGRESQL_NEW, Object.class);
            bind(query, row, 1);
            List<Object> ids = query.getResultList();
            if (!ids.isEmpty()) {
                return ((Number) ids.get(0)).longValue();
            }
        }
        throw PostException.dbError(false, "every id drawn was taken by a post inserted with a kept id");
    }

    private static long insertNewMysql(Session session, PostEntity row) {
        List<Object> values = values(row);
        return session.doReturningWork(connection -> {
            try {
                return insertNewMysql(connection, values);
            } catch (SQLException failure) {
                if (!primaryKeyConflict(failure)) {
                    throw failure;
                }
                // a kept-id insert took the id this statement drew; only the statement was rolled back
                return insertNewMysql(connection, values);
            }
        });
    }

    private static long insertNewMysql(Connection connection, List<Object> values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(MYSQL_NEW, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < values.size(); i++) {
                Object value = values.get(i);
                int index = i + 1;
                if (value instanceof Instant instant) {
                    // stored as the UTC wall time, as the persistence unit writes instants
                    statement.setObject(index, LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
                } else if (value instanceof NullLong) {
                    statement.setNull(index, Types.BIGINT);
                } else if (value instanceof NullInstant) {
                    statement.setNull(index, Types.TIMESTAMP);
                } else {
                    statement.setObject(index, value);
                }
            }
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("no id was generated for the new post");
                }
                return keys.getLong(1);
            }
        }
    }

    private static boolean primaryKeyConflict(SQLException failure) {
        return failure.getErrorCode() == MYSQL_DUPLICATE_KEY
                && failure.getMessage() != null
                && failure.getMessage().contains("PRIMARY");
    }

    /** A null id column. */
    private enum NullLong {
        VALUE
    }

    /** A null date column. */
    private enum NullInstant {
        VALUE
    }

    /** The column values of {@link #COLUMNS}, in order. */
    private static List<Object> values(PostEntity row) {
        List<Object> values = new ArrayList<>(COLUMN_COUNT);
        values.add(row.site().value());
        values.add(row.type);
        values.add(row.status);
        values.add(row.slug);
        values.add(row.title);
        values.add(row.content);
        values.add(row.excerpt);
        values.add(row.authorId == null ? NullLong.VALUE : row.authorId);
        values.add(row.parentId == null ? NullLong.VALUE : row.parentId);
        values.add(row.menuOrder);
        values.add(row.publishedAt == null ? NullInstant.VALUE : row.publishedAt);
        values.add(row.createdAt);
        values.add(row.modifiedAt);
        values.add(row.commentStatus);
        values.add(row.pingStatus);
        values.add(row.password);
        values.add(row.sticky);
        values.add(row.guid);
        values.add(QuarkWordJsonFormatMapper.write(row.meta));
        values.add(row.version);
        return values;
    }

    /** Binds the column values of {@link #COLUMNS} to the parameters numbered from {@code first}. */
    private static void bind(NativeQuery<?> query, PostEntity row, int first) {
        List<Object> values = values(row);
        for (int i = 0; i < values.size(); i++) {
            Object value = values.get(i);
            int index = first + i;
            if (value == NullLong.VALUE) {
                query.setParameter(index, null, Long.class);
            } else if (value == NullInstant.VALUE) {
                query.setParameter(index, null, Instant.class);
            } else if (value instanceof Instant instant) {
                query.setParameter(index, instant, Instant.class);
            } else {
                query.setParameter(index, value);
            }
        }
    }

    /** The placeholders {@code ?first} onwards for {@link #COLUMNS}; on PostgreSQL the meta is cast to json. */
    private static String placeholders(int first, boolean postgresql) {
        List<String> marks = new ArrayList<>(COLUMN_COUNT);
        for (int i = 0; i < COLUMN_COUNT; i++) {
            String mark = "?" + (first + i);
            // meta is the nineteenth column
            marks.add(postgresql && i == 18 ? "cast(" + mark + " as json)" : mark);
        }
        return String.join(", ", marks);
    }
}
