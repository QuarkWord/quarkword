package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.runtime.ImportWorker;

/**
 * The import routes over HTTP, on a network (site administrators keep {@code import}; only a network administrator may
 * name a server path): starting from an upload or a server path, polling, listing, cancelling, the refusals, and what the answers never show. Requests carry
 * {@code Authorization: Bearer test-<user id>}; the request body limit is 200 KB and the import limit 1 MB, so the
 * application warns at start that uploads stop at the body limit.
 */
class ImportRoutesDbTest {

    /** Fixed, not random: the test class is initialized again inside the application, which must see the same. */
    private static final Path ALLOWED =
            Path.of("target", "import-routes-allowed").toAbsolutePath();

    private static final String IMPORTS = "/wp-json/quarkword/v1/imports";

    private static final Duration WAIT = Duration.ofSeconds(60);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** A password hash of the users CSV, which no answer may hold. */
    private static final String HASH = "$P$BroutesTestHash0123456789abcde";

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
                    ImportRoutesDbTest.class, TestBearer.class, TestBearer.Request.class)
            .overrideConfigKey("quarkus.http.limits.max-body-size", "200K")
            .overrideConfigKey("quarkword.import.max-size", "1M")
            .overrideConfigKey("quarkword.import.allowed-directories", ALLOWED.toString())
            .setLogRecordPredicate(record -> record.getLoggerName().equals(ImportWorker.class.getName()))
            .assertLogRecords(records -> {
                List<String> warnings = new ArrayList<>();
                for (LogRecord record : records) {
                    if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                        warnings.add(record.getMessage());
                    }
                }
                assertThat(warnings)
                        .anySatisfy(text -> assertThat(text)
                                .contains("quarkword.import.max-size (1048576 bytes)")
                                .contains("quarkus.http.limits.max-body-size (204800 bytes)"));
            });

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    ImportWorker worker;

    static UserId admin;

    static UserId editor;

    /** A network administrator, who is no member of the site. */
    static UserId networkAdmin;

    @BeforeEach
    void members() throws IOException {
        if (admin != null) {
            return;
        }
        AgroalDataSource data = dataSource;
        // a site administrator who is no super admin
        admin = TestData.profile(data, "admin");
        TestData.member(data, TestData.MAIN, admin, "[\"administrator\"]");
        editor = TestData.profile(data, "editor");
        TestData.member(data, TestData.MAIN, editor, "[\"editor\"]");
        networkAdmin = TestData.profile(data, "network-admin");
        Jdbc.update(data, "insert into qw_network_admin (user_id) values (?)", networkAdmin.value());
        Files.createDirectories(ALLOWED);
        Files.write(ALLOWED.resolve("export.xml"), fixture());
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        worker.startForTest();
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline
                && Jdbc.count(dataSource, "select count(*) from qw_import_job where active_site_id is not null") > 0) {
            Thread.sleep(50);
        }
    }

    @Test
    void multipartStartsAndPolls() throws Exception {
        Response started = as(admin)
                .multiPart("file", "fixture-main.xml", fixture(), "application/xml")
                .multiPart("fetch_attachments", "false")
                .post(IMPORTS);
        assertThat(started.statusCode()).as(started.asString()).isEqualTo(202);
        JsonNode job = json(started);
        long id = job.get("id").longValue();
        assertThat(started.header("Location")).endsWith("/wp-json/quarkword/v1/imports/" + id);
        assertThat(job.get("status").asText()).isIn("queued", "running");
        assertThat(job.get("created").asText()).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d");
        assertThat(job.get("finished").isNull()).isTrue();
        assertThat(job.get("cancel_requested").booleanValue()).isFalse();

        JsonNode done = awaitEnd(admin, id);
        assertThat(done.get("status").asText()).isEqualTo("done");
        // the export's 41 items, created by the first test to import it into the site, found again by any later one
        assertThat(done.at("/progress/total").asLong()).isEqualTo(41);
        assertThat(done.get("counts").size()).isPositive();
        assertThat(done.get("finished").asText()).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d");
        assertThat(done.get("problems").isArray()).isTrue();
        assertThat(done.get("authors")).isNotEmpty().allSatisfy(author -> {
            assertThat(author.get("login").isTextual()).isTrue();
            assertThat(author.get("outcome").asText()).isIn("created", "matched", "default_author");
        });
        // the list finds it, newest first, so a reloaded page finds its import again
        JsonNode list = json(ok(as(admin).get(IMPORTS + "?per_page=5")));
        assertThat(list.get(0).get("id").longValue()).isEqualTo(id);
    }

    @Test
    void callersWithoutImportAreRefused() {
        refused(as(editor).get(IMPORTS), 403, "rest_forbidden");
        refused(as(editor).get(IMPORTS + "/1"), 403, "rest_forbidden");
        refused(as(editor).delete(IMPORTS + "/1"), 403, "rest_forbidden");
        refused(
                as(editor)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .post(IMPORTS),
                403,
                "rest_forbidden");
        refused(as(null).get(IMPORTS), 401, "rest_forbidden");
        refused(
                as(null).multiPart("file", "a.xml", fixture(), "application/xml")
                        .post(IMPORTS),
                401,
                "rest_forbidden");
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_import_job where user_id = ?", editor.value()))
                .isZero();
    }

    @Test
    void aSessionCookieWithoutABearerTokenIsAnonymous() {
        // as every REST route: only a Bearer token names the caller, so a cross-site form post carries no user
        Response posted = RestAssured.given()
                .header("Host", "localhost")
                .cookie(TestBearer.SESSION, "test-" + admin.value())
                .multiPart("file", "a.xml", fixture(), "application/xml")
                .post(IMPORTS);
        refused(posted, 401, "rest_forbidden");
    }

    @Test
    void aServerPathOutsideTheAllowedDirectoriesIs400() throws IOException {
        long before = jobsOf(networkAdmin);
        for (String path : List.of(
                "/etc/passwd",
                ALLOWED.resolve("../../pom.xml").toString(),
                ALLOWED.resolve("missing.xml").toString(),
                "relative/export.xml")) {
            refused(
                    as(networkAdmin)
                            .contentType("application/json")
                            .body("{\"path\":" + MAPPER.writeValueAsString(path) + "}")
                            .post(IMPORTS),
                    400,
                    "quarkword_import_path_not_allowed");
        }
        // a link inside the allowed directory that leads out of it
        Path link = ALLOWED.resolve("link-" + UUID.randomUUID() + ".xml");
        Files.createSymbolicLink(link, Path.of("/etc/hostname"));
        refused(
                as(networkAdmin)
                        .contentType("application/json")
                        .body("{\"path\":" + MAPPER.writeValueAsString(link.toString()) + "}")
                        .post(IMPORTS),
                400,
                "quarkword_import_path_not_allowed");
        assertThat(jobsOf(networkAdmin)).isEqualTo(before);
    }

    @Test
    void aSiteAdministratorMayNotNameAServerPathWhateverItNames() throws IOException {
        long before = jobsOf(admin);
        Path link = ALLOWED.resolve("link-" + UUID.randomUUID() + ".xml");
        Files.createSymbolicLink(link, Path.of("/etc/hostname"));
        // a file that exists and may be read, one that does not exist, one outside, a link out: one answer for all
        List<String> bodies = new ArrayList<>();
        for (String path : List.of(
                ALLOWED.resolve("export.xml").toString(),
                ALLOWED.resolve("missing.xml").toString(),
                "/etc/passwd",
                link.toString())) {
            JsonNode body = refused(
                    as(admin)
                            .contentType("application/json")
                            .body("{\"path\":" + MAPPER.writeValueAsString(path) + "}")
                            .post(IMPORTS),
                    403,
                    "quarkword_import_forbidden");
            bodies.add(body.toString());
        }
        assertThat(bodies).containsOnly(bodies.get(0));
        assertThat(bodies.get(0)).contains("not allowed to import a file from the server");
        // the same site administrator uploads (see multipartStartsAndPolls); the network administrator names paths
        assertThat(jobsOf(admin)).isEqualTo(before);
    }

    @Test
    void aSecondImportIs409AndDeleteCancelsAQueuedOneAtOnce() throws Exception {
        worker.stopForTest();
        Response first = serverPath(networkAdmin);
        assertThat(first.statusCode()).as(first.asString()).isEqualTo(202);
        long id = json(first).get("id").longValue();
        assertThat(json(first).get("status").asText()).isEqualTo("queued");

        refused(serverPath(networkAdmin), 409, "quarkword_import_running");
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .post(IMPORTS),
                409,
                "quarkword_import_running");

        JsonNode cancelled = json(ok(as(admin).delete(IMPORTS + "/" + id)));
        assertThat(cancelled.get("status").asText()).isEqualTo("cancelled");
        assertThat(cancelled.get("finished").isNull()).isFalse();
        // the site is free again
        Response again = serverPath(networkAdmin);
        assertThat(again.statusCode()).as(again.asString()).isEqualTo(202);
        ok(as(admin).delete(IMPORTS + "/" + json(again).get("id").longValue()));
    }

    @Test
    void deleteAsksARunningJobToStopAtItsNextBatch() {
        worker.stopForTest();
        long running = TestData.job(dataSource, TestData.MAIN, admin, "RUNNING", TestData.MAIN.value());
        try {
            JsonNode asked = json(ok(as(admin).delete(IMPORTS + "/" + running)));
            assertThat(asked.get("status").asText()).isEqualTo("running");
            assertThat(asked.get("cancel_requested").booleanValue()).isTrue();
            assertThat(json(ok(as(admin).get(IMPORTS + "/" + running)))
                            .get("cancel_requested")
                            .booleanValue())
                    .isTrue();
        } finally {
            // the row has no file to run: end it past the service before the worker is back
            Jdbc.update(
                    dataSource,
                    "update qw_import_job set state = 'CANCELLED', active_site_id = null where id = ?",
                    running);
        }
    }

    @Test
    void deleteAnswersAFailedOrCancelledImportUnchanged() {
        for (String state : List.of("FAILED", "CANCELLED")) {
            long ended = TestData.job(dataSource, TestData.MAIN, admin, state, null);
            Jdbc.update(dataSource, "update qw_import_job set finished_at = created_at where id = ?", ended);
            JsonNode before = json(ok(as(admin).get(IMPORTS + "/" + ended)));
            JsonNode after = json(ok(as(admin).delete(IMPORTS + "/" + ended)));
            assertThat(after.get("status").asText()).isEqualTo(state.toLowerCase(java.util.Locale.ROOT));
            assertThat(after.get("cancel_requested").booleanValue()).isFalse();
            assertThat(after.get("finished").asText())
                    .isEqualTo(before.get("finished").asText());
            assertThat(Jdbc.strings(dataSource, "select state from qw_import_job where id = ?", ended))
                    .containsExactly(state);
        }
    }

    @Test
    void anotherSitesJobIsNotFoundAndNeverShown() {
        SiteId other = TestData.site(dataSource);
        UserId both = TestData.profile(dataSource, "both");
        TestData.member(dataSource, TestData.MAIN, both, "[\"administrator\"]");
        TestData.member(dataSource, other, both, "[\"administrator\"]");
        long foreign = TestData.job(dataSource, other, both, "DONE", null);

        JsonNode missing = refused(as(both).get(IMPORTS + "/" + foreign), 404, "quarkword_import_not_found");
        assertThat(missing.toString()).doesNotContain("job-");
        refused(as(both).delete(IMPORTS + "/" + foreign), 404, "quarkword_import_not_found");
        refused(as(admin).get(IMPORTS + "/" + foreign), 404, "quarkword_import_not_found");
        refused(as(admin).get(IMPORTS + "/99999999999999999999"), 404, "quarkword_import_not_found");
        for (JsonNode job : json(ok(as(both).get(IMPORTS + "?per_page=100")))) {
            assertThat(job.get("id").longValue()).isNotEqualTo(foreign);
        }
        assertThat(Jdbc.strings(dataSource, "select state from qw_import_job where id = ?", foreign))
                .containsExactly("DONE");
    }

    @Test
    void optionsAreReadStrictly() {
        long before = jobsOf(admin);
        // a misspelt option, a file part of another name, a mapping that is no mapping, a value of the wrong type
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .multiPart("fetchAttachments", "false")
                        .post(IMPORTS),
                400,
                "quarkword_import_invalid_option");
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .multiPart("other", "b.xml", new byte[] {1}, "application/xml")
                        .post(IMPORTS),
                400,
                "quarkword_import_invalid_option");
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .multiPart("file", "b.xml", fixture(), "application/xml")
                        .post(IMPORTS),
                400,
                "quarkword_import_invalid_option");
        for (String mapping : List.of("{\"alice\":\"someone\"}", "[1]", "{\"alice\":-1}", "{\"\":1}", "{not json")) {
            refused(
                    as(admin)
                            .multiPart("file", "a.xml", fixture(), "application/xml")
                            .multiPart("author_mapping", mapping)
                            .post(IMPORTS),
                    400,
                    "quarkword_import_invalid_option");
        }
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .multiPart("author_mapping", "{\"alice\":999999999}")
                        .post(IMPORTS),
                400,
                "quarkword_import_invalid_option");
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .multiPart("fetch_attachments", "maybe")
                        .post(IMPORTS),
                400,
                "rest_invalid_param");
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .multiPart("default_author", "0")
                        .post(IMPORTS),
                400,
                "rest_invalid_param");
        // both sources, no source, a users CSV without an uploaded export
        refused(
                as(admin)
                        .multiPart("file", "a.xml", fixture(), "application/xml")
                        .multiPart("path", ALLOWED.resolve("export.xml").toString())
                        .post(IMPORTS),
                400,
                "quarkword_import_invalid_option");
        refused(
                as(admin).contentType("application/json").body("{}").post(IMPORTS),
                400,
                "quarkword_import_invalid_option");
        refused(
                as(admin)
                        .multiPart("users_csv", "u.csv", "ID,user_login\n".getBytes(StandardCharsets.UTF_8), "text/csv")
                        .multiPart("path", ALLOWED.resolve("export.xml").toString())
                        .post(IMPORTS),
                400,
                "quarkword_import_invalid_option");
        assertThat(jobsOf(admin)).isEqualTo(before);
    }

    @Test
    void aBodyOverTheLimitIs413() {
        byte[] big = new byte[300 * 1024];
        Response answer =
                as(admin).multiPart("file", "big.xml", big, "application/xml").post(IMPORTS);
        assertThat(answer.statusCode()).isEqualTo(413);
    }

    @Test
    void noAnswerShowsTheUsersCsvOrItsHashes() throws Exception {
        String csv = "ID,user_login,user_email,user_pass\n2,alice,alice@example.test," + HASH + "\n";
        List<String> answers = new ArrayList<>();
        Response started = as(admin)
                .multiPart("file", "fixture-main.xml", fixture(), "application/xml")
                .multiPart("users_csv", "users-secret.csv", csv.getBytes(StandardCharsets.UTF_8), "text/csv")
                .multiPart("fetch_attachments", "false")
                .multiPart("author_mapping", "{\"bob\":\"create\"}")
                .post(IMPORTS);
        assertThat(started.statusCode()).as(started.asString()).isEqualTo(202);
        answers.add(started.asString());
        long id = json(started).get("id").longValue();
        long deadline = System.nanoTime() + WAIT.toNanos();
        JsonNode job;
        do {
            Response polled = ok(as(admin).get(IMPORTS + "/" + id));
            answers.add(polled.asString());
            job = json(polled);
            Thread.sleep(100);
        } while (System.nanoTime() < deadline && job.get("finished").isNull());
        answers.add(ok(as(admin).get(IMPORTS)).asString());
        assertThat(job.get("status").asText()).isEqualTo("done");
        // a DELETE on an ended import answers it unchanged
        Response deleted = ok(as(admin).delete(IMPORTS + "/" + id));
        answers.add(deleted.asString());
        JsonNode after = json(deleted);
        assertThat(after.get("status").asText()).isEqualTo("done");
        assertThat(after.get("cancel_requested").booleanValue()).isFalse();
        assertThat(after.get("finished").asText()).isEqualTo(job.get("finished").asText());
        for (String answer : answers) {
            assertThat(answer)
                    .doesNotContain(HASH)
                    .doesNotContain("$P$")
                    .doesNotContain("users-secret")
                    .doesNotContain(".csv")
                    .doesNotContain(ImportWxrApp.SPOOL)
                    .doesNotContain("import-spool");
        }
    }

    // ---- helpers

    private long jobsOf(UserId user) {
        return Jdbc.count(dataSource, "select count(*) from qw_import_job where user_id = ?", user.value());
    }

    private static Response serverPath(UserId user) {
        return as(user).contentType("application/json")
                .body("{\"path\":\"" + ALLOWED.resolve("export.xml").toString().replace("\\", "\\\\")
                        + "\",\"fetch_attachments\":false}")
                .post(IMPORTS);
    }

    private static JsonNode awaitEnd(UserId user, long id) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        JsonNode job = json(ok(as(user).get(IMPORTS + "/" + id)));
        while (System.nanoTime() < deadline && job.get("finished").isNull()) {
            Thread.sleep(200);
            job = json(ok(as(user).get(IMPORTS + "/" + id)));
        }
        return job;
    }

    private static RequestSpecification as(UserId user) {
        RequestSpecification spec = RestAssured.given().header("Host", "localhost");
        if (user != null) {
            spec.header("Authorization", "Bearer test-" + user.value());
        }
        return spec;
    }

    private static Response ok(Response response) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        return response;
    }

    private static JsonNode refused(Response response, int status, String code) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(status);
        JsonNode body = json(response);
        assertThat(body.get("code").asText()).as(response.asString()).isEqualTo(code);
        assertThat(body.at("/data/status").asInt()).isEqualTo(status);
        return body;
    }

    private static JsonNode json(Response response) {
        try {
            return MAPPER.readTree(response.asString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] fixture() {
        try {
            return Files.readAllBytes(Path.of("src/test/resources/wxr/fixture-main.xml"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
