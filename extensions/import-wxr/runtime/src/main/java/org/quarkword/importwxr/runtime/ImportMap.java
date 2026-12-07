package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.persistence.runtime.TenantIds;

/**
 * The objects imports created or matched, per site and source (the export's base site URL), so that importing the
 * same source again skips what is already there. A row is written in the same transaction as its object: a batch that
 * rolls back leaves neither. Call it inside a scope bound to the site.
 */
@ApplicationScoped
public class ImportMap implements PanacheRepositoryBase<ImportMapEntity, Long> {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** What a row maps. */
    public enum Kind {
        /** An author; the old key is the login. */
        AUTHOR("author"),
        /** A term; the old key is {@code <taxonomy>:<old term id>}, or {@code <taxonomy>:slug:<slug>} without an id. */
        TERM("term"),
        /** A post of any type; the old key is the old post id. */
        POST("post");

        private final String value;

        Kind(String value) {
            this.value = value;
        }

        /** The stored value. */
        public String value() {
            return value;
        }
    }

    /** The row of {@code oldKey}, when this source already mapped it on the site. */
    public Optional<ImportMapEntity> find(SiteId site, String source, Kind kind, String oldKey) {
        return find(
                        "siteId = ?1 and sourceHash = ?2 and kind = ?3 and oldKey = ?4",
                        TenantIds.param(site),
                        hash(source),
                        kind.value(),
                        oldKey)
                .firstResultOptional();
    }

    /**
     * The id of the object {@code oldKey} is mapped to, when this source already mapped it on the site: as
     * {@link #find}, without loading the row.
     */
    public OptionalLong newId(SiteId site, String source, Kind kind, String oldKey) {
        List<Long> found = getEntityManager()
                .createQuery(
                        "select m.newId from ImportMapEntity m where m.siteId = :site and m.sourceHash = :source"
                                + " and m.kind = :kind and m.oldKey = :key",
                        Long.class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("source", hash(source))
                .setParameter("kind", kind.value())
                .setParameter("key", oldKey)
                .setMaxResults(1)
                .getResultList();
        return found.isEmpty() ? OptionalLong.empty() : OptionalLong.of(found.get(0));
    }

    /**
     * Records that {@code oldKey} of {@code source} is {@code newId} on the site, and writes the row at once (a second
     * row for the same key fails here, inside the caller's transaction).
     *
     * @param created whether the import created the object (false when it matched an existing one)
     * @param data facts later steps need, or null
     * @param pending fix-ups still to do, or null
     */
    public ImportMapEntity record(
            SiteId site,
            String source,
            Kind kind,
            String oldKey,
            long newId,
            ImportId job,
            boolean created,
            JsonNode data,
            JsonNode pending) {
        Objects.requireNonNull(site, "site");
        ImportMapEntity row = new ImportMapEntity();
        row.source = Objects.requireNonNull(source, "source");
        row.sourceHash = hash(source);
        row.kind = kind.value();
        row.oldKey = Objects.requireNonNull(oldKey, "oldKey");
        row.newId = newId;
        row.jobId = job == null ? null : job.value();
        row.created = created;
        row.data = stored(data);
        row.pending = stored(pending);
        persist(row);
        flush();
        return row;
    }

    /** Every row of {@code kind} this source mapped on the site, in the order they were written. */
    public List<ImportMapEntity> list(SiteId site, String source, Kind kind) {
        return list(
                "siteId = ?1 and sourceHash = ?2 and kind = ?3 order by id",
                TenantIds.param(site),
                hash(source),
                kind.value());
    }

    /** The rows of {@code kind} the job wrote last on the site, newest first, at most {@code limit}. */
    public List<ImportMapEntity> recent(SiteId site, ImportId job, Kind kind, int limit) {
        return find(
                        "siteId = ?1 and jobId = ?2 and kind = ?3 order by id desc",
                        TenantIds.param(site),
                        job.value(),
                        kind.value())
                .page(0, Math.max(1, limit))
                .list();
    }

    /**
     * The rows of {@code kind} this source mapped on the site that still name a fix-up to do, after the row
     * {@code after}, oldest first, at most {@code limit}: each as its row's id and its object's id.
     */
    public List<long[]> pending(SiteId site, String source, Kind kind, long after, int limit) {
        return getEntityManager()
                .createQuery(
                        "select m.id, m.newId from ImportMapEntity m where m.siteId = :site"
                                + " and m.sourceHash = :source and m.kind = :kind and m.pending is not null"
                                + " and m.id > :after order by m.id",
                        Object[].class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("source", hash(source))
                .setParameter("kind", kind.value())
                .setParameter("after", after)
                .setMaxResults(Math.max(1, limit))
                .getResultStream()
                .map(row -> new long[] {((Number) row[0]).longValue(), ((Number) row[1]).longValue()})
                .toList();
    }

    /** The site's row with this id, when it has one. */
    public Optional<ImportMapEntity> row(SiteId site, long id) {
        return find("siteId = ?1 and id = ?2", TenantIds.param(site), id).firstResultOptional();
    }

    /**
     * The post rows this source mapped on the site that keep facts for the fix-ups (an attachment's URLs), after the
     * row {@code after}, oldest first, at most {@code limit}.
     */
    public List<ImportMapEntity> withData(SiteId site, String source, long after, int limit) {
        return find(
                        "siteId = ?1 and sourceHash = ?2 and kind = ?3 and data is not null and id > ?4 order by id",
                        TenantIds.param(site),
                        hash(source),
                        Kind.POST.value(),
                        after)
                .page(0, Math.max(1, limit))
                .list();
    }

    /**
     * The posts the job has rows for on the site, created or found there, after the row {@code after}, oldest first,
     * at most {@code limit}: each as its row's id and the post's id.
     */
    public List<long[]> posts(SiteId site, ImportId job, long after, int limit) {
        return getEntityManager()
                .createQuery(
                        "select m.id, m.newId from ImportMapEntity m where m.siteId = :site and m.jobId = :job"
                                + " and m.kind = :kind and m.id > :after order by m.id",
                        Object[].class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("job", job.value())
                .setParameter("kind", Kind.POST.value())
                .setParameter("after", after)
                .setMaxResults(Math.max(1, limit))
                .getResultStream()
                .map(row -> new long[] {((Number) row[0]).longValue(), ((Number) row[1]).longValue()})
                .toList();
    }

    /** The hashes of the sources the job wrote rows for on the site: one, unless the job has no row at all. */
    public List<String> sourceHashes(SiteId site, ImportId job) {
        return getEntityManager()
                .createQuery(
                        "select distinct m.sourceHash from ImportMapEntity m where m.siteId = :site"
                                + " and m.jobId = :job order by m.sourceHash",
                        String.class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("job", job.value())
                .getResultList();
    }

    /**
     * The ids of the terms the source with this hash has rows for on the site, above {@code after}, ascending, each
     * once, at most {@code limit}.
     */
    public List<Long> mappedTerms(SiteId site, String sourceHash, long after, int limit) {
        return getEntityManager()
                .createQuery(
                        "select distinct m.newId from ImportMapEntity m where m.siteId = :site"
                                + " and m.sourceHash = :source and m.kind = :kind and m.newId > :after"
                                + " order by m.newId",
                        Long.class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("source", sourceHash)
                .setParameter("kind", Kind.TERM.value())
                .setParameter("after", after)
                .setMaxResults(Math.max(1, limit))
                .getResultList();
    }

    /**
     * Clears or replaces the fix-ups a row still names, after {@code job} followed some of them: the row becomes that
     * job's, which then answers for what was done to its object. The change is written at once. Pass a new node,
     * never the row's own one changed in place.
     */
    public void followed(ImportMapEntity row, JsonNode pending, ImportId job) {
        Objects.requireNonNull(row, "row");
        Objects.requireNonNull(job, "job");
        row.pending = pending == null || pending.isEmpty() ? null : stored(pending);
        row.jobId = job.value();
        flush();
    }

    /**
     * Points a row at another object: for a row whose object is gone, such as an author whose user was deleted. The
     * change is written at once.
     */
    public void repoint(ImportMapEntity row, long newId, ImportId job, boolean created, JsonNode data) {
        Objects.requireNonNull(row, "row");
        row.newId = newId;
        row.jobId = job == null ? null : job.value();
        row.created = created;
        row.data = stored(data);
        row.pending = stored(row.pending);
        flush();
    }

    /**
     * {@code node} as it reads back from its column, or null: a number the caller built as a long reads back as an
     * int when it fits one, and the two are not equal. A row that holds the node as built is taken for changed at
     * every flush of its session and written again each time.
     */
    static JsonNode stored(JsonNode node) {
        if (node == null) {
            return null;
        }
        try {
            return JSON.readTree(node.toString());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The SHA-256 of {@code source}'s UTF-8 bytes in lower-case hex, as the unique key holds it. */
    public static String hash(String source) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
