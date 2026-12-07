package org.quarkword.it.importwxr;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Imports whose process is killed, and that another process of the same application, started afterwards on the same
 * database, spool and storage, takes up and finishes. The packaged application is launched as nodes of its own
 * ({@link ImportNode}: the runner jar locally, the native executable in CI); the application the test framework
 * started only answers the reads, and its worker never takes their jobs. The nodes take a running job over once its
 * heartbeat is three seconds old.
 *
 * <p>One node is killed while an attachment downloads; the other between storing an attachment's file and
 * committing the batch that holds its row, while the batch still sets an item's five hundred new tags. Either way the
 * job ends done, with every item once, the file under the name the first attempt chose and no other file.
 */
@QuarkusIntegrationTest
@WithTestResource(ExportServer.class)
@WithTestResource(ImportProvisionerClient.class)
class ImportRestartIT implements DevServicesContext.ContextAware {

    private static final String IMPORTS = ImportWxrDbTest.IMPORTS;

    private static final Duration WAIT = Duration.ofSeconds(180);

    private DevServicesContext context;

    private final KeycloakTestClient keycloak = new KeycloakTestClient();

    @Override
    public void setIntegrationTestContext(DevServicesContext context) {
        this.context = context;
        keycloak.setIntegrationTestContext(context);
    }

    @Test
    void killedWhileDownloadingAnAttachmentResumesAfterARestart() throws Exception {
        String token = Exports.token();
        long post = Exports.freeId();
        long attachment = post + 1;
        String held = "/held/blob-" + token + ".png";
        String url = ExportServer.url(held);
        String export = Exports.export(
                "",
                Exports.post(post, "admin", "Before " + token, "before", ""),
                Exports.attachment(attachment, "admin", "Blob " + token, url, "2021-06-06 06:06:06"),
                Exports.post(
                        post + 2,
                        "admin",
                        "After " + token,
                        "<img src=\"" + url + "\" class=\"wp-image-" + attachment + "\">",
                        ""));
        Path media = mediaFolder();
        long id;
        try (ImportNode first = ImportNode.start("restart-download-1", nodeSettings(media))) {
            id = start(first, export);
            // the node downloads the file, which never ends: it dies there
            ImportWxrDbTest.awaitRequest(held);
            first.kill();
        }
        assertThat(status(id)).isEqualTo("running");
        // the downloads of a batch come before its transaction: nothing was written
        assertThat(as("alice").get("/wp-json/wp/v2/posts/" + post).statusCode()).isEqualTo(404);
        assertThat(files(media)).isEmpty();

        try (ImportNode second = ImportNode.start("restart-download-2", nodeSettings(media))) {
            JsonPath job = awaitEnd(id);
            assertThat(job.getString("status")).as(job.prettify()).isEqualTo("done");
        }
        // the file was downloaded once more, whole this time, and stored under its name
        assertThat(ExportServer.requests(held)).isEqualTo(2);
        assertThat(files(media)).containsExactly("2021/06/blob-" + token + ".png");
        String uploads = "/wp-content/uploads/2021/06/blob-" + token + ".png";
        assertThat(ok(as("alice").get("/wp-json/wp/v2/media/" + attachment)).getString("source_url"))
                .endsWith(uploads);
        assertThat(ok(as("alice").queryParam("context", "edit").get("/wp-json/wp/v2/posts/" + (post + 2)))
                        .getString("content.raw"))
                .contains(uploads + "\" class=\"wp-image-" + attachment + "\"");
        assertThat(ok(as("alice").queryParam("search", token).get("/wp-json/wp/v2/posts"))
                        .getList("id", Long.class))
                .containsExactlyInAnyOrder(post, post + 2);
    }

    @Test
    void killedBetweenStoringAFileAndCommittingItResumesWithTheSameName() throws Exception {
        String token = Exports.token();
        long attachment = Exports.freeId();
        long post = attachment + 1;
        String path = "/files/slow-" + token + ".png";
        String url = ExportServer.url(path);
        // the attachment begins its batch and stores its file first; the post after it sets five hundred new tags
        // in the same transaction, which takes seconds: the node dies in that time
        StringBuilder tags = new StringBuilder();
        for (int i = 0; i < 500; i++) {
            tags.append(Exports.tag("t-" + token + "-" + i));
        }
        String export = Exports.export(
                "",
                Exports.attachment(attachment, "admin", "Slow " + token, url, "2021-07-07 07:07:07"),
                Exports.post(
                        post,
                        "admin",
                        "Tagged " + token,
                        "<img src=\"" + url + "\" class=\"wp-image-" + attachment + "\">",
                        Exports.meta("_thumbnail_id", Long.toString(attachment)) + tags));
        Path media = mediaFolder();
        Path stored = media.resolve("2021/07/slow-" + token + ".png");
        long id;
        try (ImportNode first = ImportNode.start("restart-store-1", nodeSettings(media))) {
            id = start(first, export);
            long deadline = System.nanoTime() + WAIT.toNanos();
            while (System.nanoTime() < deadline && !Files.exists(stored)) {
                Thread.sleep(5);
            }
            assertThat(stored).as("the stored file").exists();
            first.kill();
        }
        // the file is there and its row is not: the batch never committed
        if (as("alice").get("/wp-json/wp/v2/media/" + attachment).statusCode() != 404) {
            fail("the batch committed before the node was killed: the test's window was too short");
        }
        assertThat(files(media)).containsExactly("2021/07/slow-" + token + ".png");
        assertThat(as("alice").get("/wp-json/wp/v2/posts/" + post).statusCode()).isEqualTo(404);
        assertThat(status(id)).isEqualTo("running");

        try (ImportNode second = ImportNode.start("restart-store-2", nodeSettings(media))) {
            JsonPath job = awaitEnd(id);
            assertThat(job.getString("status")).as(job.prettify()).isEqualTo("done");
        }
        // the same name, one file, one attachment and one post
        assertThat(files(media)).containsExactly("2021/07/slow-" + token + ".png");
        String uploads = "/wp-content/uploads/2021/07/slow-" + token + ".png";
        assertThat(ok(as("alice").get("/wp-json/wp/v2/media/" + attachment)).getString("source_url"))
                .endsWith(uploads);
        JsonPath tagged = ok(as("alice").queryParam("context", "edit").get("/wp-json/wp/v2/posts/" + post));
        assertThat(tagged.getLong("featured_media")).isEqualTo(attachment);
        assertThat(tagged.getList("tags")).hasSize(500);
        assertThat(tagged.getString("content.raw")).contains(uploads);
        assertThat(ok(as("alice").queryParam("search", token).get("/wp-json/wp/v2/posts"))
                        .getList("id", Long.class))
                .containsExactly(post);
    }

    // ---- helpers

    /** What every node is started with: the Dev Services and the provisioner, and settings for quick takeovers. */
    private Map<String, String> nodeSettings(Path media) {
        Map<String, String> settings = new HashMap<>(context.devServicesProperties());
        settings.putAll(ImportProvisionerClient.setUp(keycloak));
        settings.put("quarkword.import.fetch.allowed-hosts", "127.0.0.1:" + System.getProperty(ExportServer.PORT));
        settings.put("quarkword.import.fetch.timeout", "60s");
        settings.put("quarkword.import.resume-after", "3s");
        settings.put("quarkword.import.poll-interval", "200ms");
        settings.put(
                "quarkword.import.spool-directory",
                Path.of("target", "restart-spool").toAbsolutePath().toString());
        settings.put("quarkword.media.fs.directory", media.toString());
        return settings;
    }

    /** A new, empty storage folder for one test's nodes, so that its file names are exact. */
    private static Path mediaFolder() throws IOException {
        return Files.createDirectories(
                Path.of("target", "restart-media", UUID.randomUUID().toString()).toAbsolutePath());
    }

    /**
     * The stored files under {@code folder}, as paths relative to it, sorted. The storage's own temporary folder is
     * left out: a write that a killed process left there unfinished is no stored file, and the storage's start-up
     * sweep removes it once it is an hour old.
     */
    private static List<String> files(Path folder) {
        try (Stream<Path> walk = Files.walk(folder)) {
            List<String> files = new ArrayList<>();
            walk.filter(Files::isRegularFile)
                    .filter(file -> !folder.relativize(file).startsWith(".tmp"))
                    .forEach(
                            file -> files.add(folder.relativize(file).toString().replace('\\', '/')));
            files.sort(null);
            return files;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private long start(ImportNode node, String export) {
        Response started = as("alice")
                .port(node.port())
                .multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "application/xml")
                .post(IMPORTS);
        assertThat(started.statusCode()).as(started.asString()).isEqualTo(202);
        return started.jsonPath().getLong("id");
    }

    private String status(long id) {
        return ok(as("alice").get(IMPORTS + "/" + id)).getString("status");
    }

    private JsonPath awaitEnd(long id) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        JsonPath job = ok(as("alice").get(IMPORTS + "/" + id));
        while (System.nanoTime() < deadline && job.get("finished") == null) {
            ImportWxrDbTest.sleep(250);
            job = ok(as("alice").get(IMPORTS + "/" + id));
        }
        assertThat((Object) job.get("finished"))
                .as("import %d ended within %s", id, WAIT)
                .isNotNull();
        return job;
    }

    private RequestSpecification as(String user) {
        return given().header("Host", "localhost").auth().oauth2(keycloak.getAccessToken(user));
    }

    private static JsonPath ok(Response response) {
        return ImportWxrDbTest.ok(response);
    }
}
