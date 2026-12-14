package org.quarkword.it.coreblocks;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;

/**
 * The application's tables as the fixtures left them, put back after every case, as WordPress's side rolls each case
 * back: whatever a case wrote, and whatever its writes or its request made on their own (revisions, term counts, format
 * terms, options, sessions), is gone before the next case. {@link #take} copies every {@code qw_} table (the schema
 * history aside) to a table of its own; {@link #restore} deletes each row that has no equal copy and inserts each copy
 * that has no equal row, all columns compared, nulls equal. No request runs meanwhile, and the application keeps no
 * table's rows across requests, so nothing it holds goes stale.
 *
 * <p>Deleting a changed row can cascade or set a column to null in another table, so the deletes run until a round
 * deletes nothing, then the inserts run parents first; MySQL's foreign key checks are off on the connection for the
 * restore (they do not cascade then), PostgreSQL's stay on. The id counters are not reset, as a rolled back insert
 * does not reset WordPress's either.
 *
 * <p>Limit: one foreign key has no delete rule, {@code qw_network_admin.granted_by} to {@code qw_user_profile}. A case
 * that changed a user profile a network-admin grant names would fail the PostgreSQL restore, loudly, at the profile's
 * delete; no case writes profiles or grants.
 *
 * <p>{@link #differences} counts, per table, the rows that differ from the copies, cheaply enough to run around every
 * request: a change between two counts that the case did not make is a row the request wrote. It sees inserts and
 * deletes, and updates of rows the case had not changed already.
 */
final class CaseSnapshot {

    /** The prefix of the copies' tables. */
    static final String PREFIX = "snap_";

    /** The most delete rounds of one restore: each cascades one level at most. */
    private static final int MAX_ROUNDS = 10;

    private final DataSource dataSource;

    /** The tables, parents before the tables that reference them, with their columns in order. */
    private final Map<String, List<String>> tables = new LinkedHashMap<>();

    private boolean mysql;

    CaseSnapshot(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Copies every table as it is now; a copy taken before is replaced. */
    void take() throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            mysql = connection
                    .getMetaData()
                    .getDatabaseProductName()
                    .toLowerCase(Locale.ROOT)
                    .contains("mysql");
            tables.clear();
            tables.putAll(ordered(connection.getMetaData(), connection.getCatalog(), connection.getSchema()));
            for (String table : tables.keySet()) {
                statement.execute("drop table if exists " + PREFIX + table);
                statement.execute("create table " + PREFIX + table + " as select * from " + table);
            }
        }
    }

    /** Puts every table back as {@link #take} copied it; answers how many rows were deleted and inserted. */
    long restore() throws SQLException {
        if (tables.isEmpty()) {
            throw new IllegalStateException("no snapshot was taken");
        }
        long changed = 0;
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            if (mysql) {
                statement.execute("set foreign_key_checks = 0");
            }
            try {
                List<String> children = new ArrayList<>(tables.keySet()).reversed();
                for (int round = 0; ; round++) {
                    long deleted = 0;
                    for (String table : children) {
                        deleted += statement.executeUpdate(delete(table));
                    }
                    changed += deleted;
                    if (deleted == 0) {
                        break;
                    }
                    if (round == MAX_ROUNDS) {
                        throw new IllegalStateException("rows still changing after " + MAX_ROUNDS + " delete rounds");
                    }
                }
                for (String table : tables.keySet()) {
                    changed += statement.executeUpdate(insert(table));
                }
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                if (mysql) {
                    statement.execute("set foreign_key_checks = 1");
                }
                connection.setAutoCommit(autoCommit);
            }
        }
        return changed;
    }

    /** Per table with any, how many rows have no equal copy plus how many copies have no equal row. */
    Map<String, Long> differences() throws SQLException {
        Map<String, Long> differing = new LinkedHashMap<>();
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            for (String table : tables.keySet()) {
                long count = count(
                                statement,
                                "select count(*) from " + table + " t where not exists (select 1 from " + PREFIX + table
                                        + " s where " + same(table) + ")")
                        + count(
                                statement,
                                "select count(*) from " + PREFIX + table + " s where not exists (select 1 from " + table
                                        + " t where " + same(table) + ")");
                if (count > 0) {
                    differing.put(table, count);
                }
            }
        }
        return differing;
    }

    private static long count(Statement statement, String sql) throws SQLException {
        try (ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private String delete(String table) {
        String target = mysql ? "delete t from " + table + " t" : "delete from " + table + " t";
        return target + " where not exists (select 1 from " + PREFIX + table + " s where " + same(table) + ")";
    }

    private String insert(String table) {
        List<String> quoted = new ArrayList<>();
        for (String column : tables.get(table)) {
            quoted.add(quote(column));
        }
        String columns = String.join(", ", quoted);
        return "insert into " + table + " (" + columns + ") select " + columns + " from " + PREFIX + table
                + " s where not exists (select 1 from " + table + " t where " + same(table) + ")";
    }

    /** Whether row {@code t} equals copy {@code s} in every column, nulls equal. */
    private String same(String table) {
        List<String> equal = new ArrayList<>();
        for (String name : tables.get(table)) {
            String column = quote(name);
            // PostgreSQL compares every type by its text (json has no equality); MySQL's <=> compares every type
            equal.add(
                    mysql
                            ? "t." + column + " <=> s." + column
                            : "t." + column + "::text is not distinct from s." + column + "::text");
        }
        return String.join(" and ", equal);
    }

    private String quote(String column) {
        return mysql ? "`" + column + "`" : "\"" + column + "\"";
    }

    /** The {@code qw_} tables but the schema history, each after the tables it references, with their columns. */
    private static Map<String, List<String>> ordered(DatabaseMetaData meta, String catalog, String schema)
            throws SQLException {
        Map<String, Set<String>> parents = new LinkedHashMap<>();
        try (ResultSet rows = meta.getTables(catalog, schema, "%", new String[] {"TABLE"})) {
            while (rows.next()) {
                String name = rows.getString("TABLE_NAME").toLowerCase(Locale.ROOT);
                if (name.startsWith("qw_") && !name.equals("qw_schema_history")) {
                    parents.put(name, new LinkedHashSet<>());
                }
            }
        }
        for (Map.Entry<String, Set<String>> table : parents.entrySet()) {
            try (ResultSet keys = meta.getImportedKeys(catalog, schema, table.getKey())) {
                while (keys.next()) {
                    String parent = keys.getString("PKTABLE_NAME").toLowerCase(Locale.ROOT);
                    if (!parent.equals(table.getKey()) && parents.containsKey(parent)) {
                        table.getValue().add(parent);
                    }
                }
            }
        }
        Map<String, List<String>> ordered = new LinkedHashMap<>();
        while (ordered.size() < parents.size()) {
            int before = ordered.size();
            for (Map.Entry<String, Set<String>> table : parents.entrySet()) {
                if (!ordered.containsKey(table.getKey()) && ordered.keySet().containsAll(table.getValue())) {
                    ordered.put(table.getKey(), columns(meta, catalog, schema, table.getKey()));
                }
            }
            if (ordered.size() == before) {
                throw new IllegalStateException("tables that reference each other: " + parents);
            }
        }
        return ordered;
    }

    private static List<String> columns(DatabaseMetaData meta, String catalog, String schema, String table)
            throws SQLException {
        List<String> columns = new ArrayList<>();
        String escape = meta.getSearchStringEscape();
        String pattern = table.replace("_", escape + "_");
        try (ResultSet rows = meta.getColumns(catalog, schema, pattern, "%")) {
            while (rows.next()) {
                columns.add(rows.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
            }
        }
        if (columns.isEmpty()) {
            throw new IllegalStateException("no columns read for " + table);
        }
        return columns;
    }
}
