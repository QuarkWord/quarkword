package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.LogRecord;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportSource;

/**
 * What the author tests share: the fixture export with its eight authors and WordPress's recorded import of it, users
 * written past the services, and reads of what an import left behind.
 */
public final class AuthorWorld {

    /** The fixture export: eight author blocks, of which WordPress's own import created five users. */
    public static final Path FIXTURE = Path.of("src/test/resources/wxr/fixture-main.xml");

    /** WordPress's database after importing the fixture (fetching attachments, without URL rewriting). */
    public static final Path WORDPRESS_RUN = Path.of("src/test/resources/wordpress/r1.json");

    /** The fixture's base site URL: the source of its map rows. */
    public static final String SOURCE = "http://127.0.0.1:8099/old";

    /** The login of the fixture's author that is too long for a user. */
    public static final String LONG_LOGIN = "x".repeat(70);

    /** Two phpass hashes of the form WordPress stores. */
    public static final String HASH = "$P$BQbwYReOXihWWJAdvqcXgGXK.RFhzU1";

    public static final String OTHER_HASH = "$P$B3ErBeOHJwPVmhOOm6nYNFam34YTbM.";

    public static final Duration WAIT = Duration.ofSeconds(20);

    private AuthorWorld() {}

    public static ImportSource fixture() {
        return new ImportSource.Upload(FIXTURE, "fixture-main.xml");
    }

    /** An export without items whose author blocks are {@code author-1} to {@code author-<count>}, as an upload. */
    public static ImportSource manyAuthors(int count) {
        StringBuilder export = new StringBuilder(count * 300 + 1_000);
        export.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n")
                .append("<rss version=\"2.0\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n<channel>\n")
                .append("<title>Many authors</title>\n<wp:wxr_version>1.2</wp:wxr_version>\n")
                .append("<wp:base_site_url>http://many.example.test</wp:base_site_url>\n")
                .append("<wp:base_blog_url>http://many.example.test</wp:base_blog_url>\n");
        for (int i = 1; i <= count; i++) {
            export.append("<wp:author><wp:author_id>")
                    .append(i)
                    .append("</wp:author_id><wp:author_login><![CDATA[author-")
                    .append(i)
                    .append("]]></wp:author_login><wp:author_email><![CDATA[author-")
                    .append(i)
                    .append("@example.test]]></wp:author_email><wp:author_display_name><![CDATA[Author ")
                    .append(i)
                    .append("]]></wp:author_display_name><wp:author_first_name><![CDATA[]]></wp:author_first_name>")
                    .append("<wp:author_last_name><![CDATA[]]></wp:author_last_name></wp:author>\n");
        }
        export.append("</channel>\n</rss>\n");
        try {
            Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
            Path file = directory.resolve(UUID.randomUUID() + ".xml");
            return new ImportSource.Upload(Files.writeString(file, export, StandardCharsets.UTF_8), "many-authors.xml");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** WordPress's recorded run, as JSON. */
    public static JsonNode wordpressRun() {
        try {
            return new ObjectMapper().readTree(WORDPRESS_RUN.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The user row WordPress's run left for the login {@code login}. */
    public static JsonNode wordpressUser(String login) {
        for (JsonNode user : wordpressRun().path("users")) {
            if (user.path("user_login").asText().equals(login)) {
                return user;
            }
        }
        throw new AssertionError("WordPress's run has no user " + login);
    }

    /** Ends every job, then removes the jobs, the map and every user: each test starts without any. */
    public static void clean(AgroalDataSource dataSource) throws InterruptedException {
        awaitNoActiveJob(dataSource);
        Jdbc.update(
                dataSource,
                "update qw_import_job set state = 'CANCELLED', active_site_id = null where active_site_id is not null");
        Jdbc.update(dataSource, "delete from qw_import_map");
        Jdbc.update(dataSource, "delete from qw_import_job");
        Jdbc.update(dataSource, "delete from qw_user_profile");
        Jdbc.update(dataSource, "delete from qw_network_option where name = 'add_new_users'");
    }

    public static void awaitNoActiveJob(AgroalDataSource dataSource) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline
                && Jdbc.count(dataSource, "select count(*) from qw_import_job where active_site_id is not null") > 0) {
            Thread.sleep(50);
        }
    }

    /** A profile of the identity-provider user {@code subject}, with {@code email} as its confirmed address or none. */
    public static UserId profile(AgroalDataSource dataSource, String subject, String email) {
        Jdbc.update(
                dataSource,
                "insert into qw_user_profile (subject, display_name, nicename, email) values (?, ?, ?, ?)",
                subject,
                subject,
                "n-" + UUID.randomUUID().toString().replace("-", "").substring(0, 30),
                email);
        return UserId.of(Jdbc.count(dataSource, "select id from qw_user_profile where subject = ?", subject));
    }

    /** Makes {@code user} a network administrator. */
    public static void networkAdmin(AgroalDataSource dataSource, UserId user) {
        Jdbc.update(dataSource, "insert into qw_network_admin (user_id) values (?)", user.value());
    }

    /** Sets a network option to the JSON value {@code json}. */
    public static void networkOption(AgroalDataSource dataSource, String name, String json) {
        Jdbc.update(dataSource, "delete from qw_network_option where name = ?", name);
        Jdbc.update(
                dataSource,
                "insert into qw_network_option (name, value) values (?, " + TestDb.json() + ")",
                name,
                json);
    }

    /** The profile the import made for the user the stand-in identity provider created as {@code username}. */
    public static UserId created(AgroalDataSource dataSource, String username) {
        List<String> ids = Jdbc.strings(
                dataSource,
                "select id from qw_user_profile where subject = ?",
                FakeUserProvisioner.subjectOf(username));
        assertThat(ids).as("profiles of %s", username).hasSize(1);
        return UserId.of(Long.parseLong(ids.get(0)));
    }

    /** The user's roles on the site as stored, without spaces, such as {@code ["subscriber"]}; none: not a member. */
    public static List<String> roles(AgroalDataSource dataSource, SiteId site, UserId user) {
        return Jdbc.strings(
                        dataSource,
                        "select roles from qw_site_membership where site_id = ? and user_id = ?",
                        site.value(),
                        user.value())
                .stream()
                .map(roles -> roles.replace(" ", ""))
                .toList();
    }

    /** The site's author rows as {@code <old key> -> <new id> <created>}, in the order they were written. */
    public static List<String> mapRows(AgroalDataSource dataSource, SiteId site) {
        List<String> rows = new ArrayList<>();
        for (String key : Jdbc.strings(
                dataSource,
                "select old_key from qw_import_map where site_id = ? and kind = 'author' order by id",
                site.value())) {
            long user = Jdbc.count(
                    dataSource,
                    "select new_id from qw_import_map where site_id = ? and kind = 'author' and old_key = ?",
                    site.value(),
                    key);
            long created = Jdbc.count(
                    dataSource,
                    "select count(*) from qw_import_map where site_id = ? and kind = 'author' and old_key = ?"
                            + " and created = true",
                    site.value(),
                    key);
            rows.add(key + " -> " + user + " " + (created == 1));
        }
        return rows;
    }

    public static String state(AgroalDataSource dataSource, ImportId id) {
        return Jdbc.strings(dataSource, "select state from qw_import_job where id = ?", id.value())
                .get(0);
    }

    /**
     * Waits for a spooled file of a job the worker ended: the worker commits the end first and deletes the files after,
     * so a test that has seen the ended row can still find the file for a moment.
     */
    public static void awaitGone(Path file) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && Files.exists(file)) {
            Thread.sleep(50);
        }
        assertThat(file).doesNotExist();
    }

    /** Waits until the job has ended, and answers its state. */
    public static String awaitEnd(AgroalDataSource dataSource, ImportId id) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && List.of("QUEUED", "RUNNING").contains(state(dataSource, id))) {
            Thread.sleep(50);
        }
        return state(dataSource, id);
    }

    /** Everything the job's row holds, each column as text. */
    public static String jobRow(AgroalDataSource dataSource, ImportId id) {
        StringBuilder row = new StringBuilder();
        for (String column : List.of(
                "state",
                "phase",
                "source_name",
                "base_site_url",
                "spool_file",
                "csv_file",
                "options",
                "counts",
                "authors",
                "problems",
                "pending_storage_key")) {
            row.append(column)
                    .append('=')
                    .append(Jdbc.strings(
                                    dataSource, "select " + column + " from qw_import_job where id = ?", id.value())
                            .get(0))
                    .append('\n');
        }
        return row.toString();
    }

    /** Everything the site's map rows hold besides their keys: the stored facts and open fix-ups. */
    public static String mapData(AgroalDataSource dataSource, SiteId site) {
        List<String> data = new ArrayList<>();
        data.addAll(Jdbc.strings(dataSource, "select data from qw_import_map where site_id = ?", site.value()));
        data.addAll(Jdbc.strings(dataSource, "select pending from qw_import_map where site_id = ?", site.value()));
        data.addAll(Jdbc.strings(dataSource, "select old_key from qw_import_map where site_id = ?", site.value()));
        data.addAll(Jdbc.strings(dataSource, "select source from qw_import_map where site_id = ?", site.value()));
        return String.join("\n", data.stream().map(String::valueOf).toList());
    }

    /** Writes a users CSV as an upload would leave it. */
    public static Path csv(String text) {
        try {
            Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
            return Files.writeString(directory.resolve(UUID.randomUUID() + ".csv"), text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The text of every users CSV the spool directory still holds, whichever job left it. */
    public static String spooled() {
        Path directory = Path.of(ImportWxrApp.SPOOL);
        if (!Files.isDirectory(directory)) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        try (var files = Files.list(directory)) {
            for (Path file : files.toList()) {
                if (file.getFileName().toString().endsWith(".csv")) {
                    text.append(Files.readString(file, StandardCharsets.ISO_8859_1))
                            .append('\n');
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return text.toString();
    }

    /** Collects what the application logs, each record with its parameters and the whole trace of what it throws. */
    public static final class Log extends Handler implements AutoCloseable {

        private final List<String> records = new CopyOnWriteArrayList<>();

        private Log() {
            setLevel(Level.ALL);
        }

        /** Starts collecting; close it to stop. */
        public static Log capture() {
            Log log = new Log();
            LogManager.getLogManager().getLogger("").addHandler(log);
            return log;
        }

        @Override
        public void publish(LogRecord record) {
            StringBuilder text = new StringBuilder(String.valueOf(record.getMessage()));
            if (record.getParameters() != null) {
                for (Object parameter : record.getParameters()) {
                    text.append(' ').append(parameter);
                }
            }
            if (record.getThrown() != null) {
                StringWriter trace = new StringWriter();
                record.getThrown().printStackTrace(new PrintWriter(trace));
                text.append('\n').append(trace);
            }
            records.add(text.toString());
        }

        /** Every record so far, one after the other. */
        public String text() {
            return String.join("\n", records);
        }

        @Override
        public void flush() {}

        @Override
        public void close() {
            LogManager.getLogManager().getLogger("").removeHandler(this);
        }
    }
}
