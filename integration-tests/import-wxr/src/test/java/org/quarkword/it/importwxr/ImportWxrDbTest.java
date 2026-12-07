package org.quarkword.it.importwxr;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The import end to end, with real Keycloak tokens, on a single site whose main site is {@code localhost} at
 * {@code /}: an export uploaded to {@code POST /quarkword/v1/imports} as alice, polled to its end, and its content
 * read back through WordPress's REST API, with the author created in Keycloak by the provisioner and the attachment
 * downloaded from the {@link ExportServer}, stored on the filesystem and served by its route. A file that is no export
 * fails; a cancel stops an import before it writes. JVM mode here; {@code ImportWxrIT} runs the same tests against the
 * packaged application, and against the native executable in CI.
 */
@QuarkusTest
@WithTestResource(ExportServer.class)
@WithTestResource(ImportProvisionerClient.class)
class ImportWxrDbTest {

    static final String IMPORTS = "/wp-json/quarkword/v1/imports";

    static final Duration WAIT = Duration.ofSeconds(120);

    /** WordPress's importer's words for a file it refuses. */
    static final String NOT_WXR = "This does not appear to be a WXR file, missing/invalid WXR version number";

    /** Obtains tokens from the Dev Services Keycloak (in the IT, Quarkus hands it the Dev Services context). */
    KeycloakTestClient keycloak = new KeycloakTestClient();

    RequestSpecification as(String user) {
        return given().header("Host", "localhost").auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void anExportIsImportedWithItsAuthorAndItsAttachment() {
        String token = Exports.token();
        long post = Exports.freeId();
        long attachment = post + 1;
        String login = "author-" + token;
        String file = ExportServer.url("/files/photo-" + token + ".png");
        String export = Exports.export(
                Exports.author(7, login),
                Exports.attachment(attachment, login, "Photo " + token, file, "2021-06-06 06:06:06"),
                Exports.post(
                        post,
                        login,
                        "Imported " + token,
                        "<!-- wp:paragraph -->\n<p>Hello <img src=\"" + file + "\" class=\"wp-image-" + attachment
                                + "\"></p>\n<!-- /wp:paragraph -->",
                        Exports.meta("_thumbnail_id", Long.toString(attachment))));

        Response started = as("alice")
                .multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "application/xml")
                .post(IMPORTS);
        assertThat(started.statusCode()).as(started.asString()).isEqualTo(202);
        assertThat(started.header("Location"))
                .endsWith(IMPORTS + "/" + started.jsonPath().getLong("id"));
        JsonPath job = awaitEnd(started.jsonPath().getLong("id"));
        assertThat(job.getString("status")).as(job.prettify()).isEqualTo("done");
        assertThat(job.getLong("counts.posts_created")).isEqualTo(1);
        assertThat(job.getLong("counts.attachments_created")).isEqualTo(1);
        assertThat(job.getLong("counts.authors_created")).isEqualTo(1);

        // the post keeps the export's id, its author is the user made for the export's author
        JsonPath stored = ok(as("alice").queryParam("context", "edit").get("/wp-json/wp/v2/posts/" + post));
        assertThat(stored.getLong("id")).isEqualTo(post);
        assertThat(stored.getString("title.raw")).isEqualTo("Imported " + token);
        assertThat(stored.getLong("featured_media")).isEqualTo(attachment);
        String uploads = "/wp-content/uploads/2021/06/photo-" + token + ".png";
        assertThat(stored.getString("content.raw"))
                .contains(uploads + "\" class=\"wp-image-" + attachment + "\"")
                .doesNotContain(file);
        JsonPath author =
                ok(as("alice").queryParam("context", "edit").get("/wp-json/wp/v2/users/" + stored.getLong("author")));
        assertThat(author.getString("username")).isEqualTo(login);

        // the attachment keeps its id too, and its file is stored and served under the export's month
        JsonPath media = ok(as("alice").get("/wp-json/wp/v2/media/" + attachment));
        assertThat(media.getString("source_url")).endsWith(uploads);
        assertThat(media.getString("mime_type")).isEqualTo("image/png");
        byte[] served = given().header("Host", "localhost")
                .get(URI.create(media.getString("source_url")).getRawPath())
                .then()
                .statusCode(200)
                .extract()
                .asByteArray();
        assertThat(served).isEqualTo(ExportServer.image());
    }

    @Test
    void aFeedThatIsNoExportFails() {
        String feed = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<rss version=\"2.0\"><channel><title>Feed</title>"
                + "<item><title>Feed item</title><description>Hello</description></item></channel></rss>\n";
        Response started = as("alice")
                .multiPart("file", "feed.xml", feed.getBytes(StandardCharsets.UTF_8), "application/xml")
                .post(IMPORTS);
        assertThat(started.statusCode()).as(started.asString()).isEqualTo(202);
        JsonPath job = awaitEnd(started.jsonPath().getLong("id"));
        assertThat(job.getString("status")).isEqualTo("failed");
        List<String> codes = job.getList("problems.code");
        assertThat(codes).containsExactly("wxr:version_missing");
        assertThat(job.getString("problems[0].message")).isEqualTo(NOT_WXR);
        assertThat(job.getInt("problems[0].line")).isEqualTo(2);
    }

    @Test
    void aCancelStopsAnImportBeforeItWrites() throws InterruptedException {
        // the attachment's download stalls; the import is cancelled while it waits for it
        String token = Exports.token();
        long post = Exports.freeId();
        String held = "/held/cancel-" + token + ".png";
        String export = Exports.export(
                "",
                Exports.post(post, "admin", "Before " + token, "before", ""),
                Exports.attachment(post + 1, "admin", "Held " + token, ExportServer.url(held), "2021-06-06 06:06:06"),
                Exports.post(post + 2, "admin", "After " + token, "after", ""));
        Response started = as("alice")
                .multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "application/xml")
                .post(IMPORTS);
        assertThat(started.statusCode()).as(started.asString()).isEqualTo(202);
        long id = started.jsonPath().getLong("id");
        awaitRequest(held);

        Response cancelled = as("alice").delete(IMPORTS + "/" + id);
        assertThat(cancelled.statusCode()).as(cancelled.asString()).isEqualTo(200);
        assertThat(cancelled.jsonPath().getString("status")).isIn("running", "cancelled");
        JsonPath job = awaitEnd(id);
        assertThat(job.getString("status")).isEqualTo("cancelled");
        for (long written : new long[] {post, post + 1, post + 2}) {
            assertThat(as("alice").get("/wp-json/wp/v2/posts/" + written).statusCode())
                    .isEqualTo(404);
        }
    }

    // ---- helpers

    JsonPath awaitEnd(long id) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        JsonPath job = ok(as("alice").get(IMPORTS + "/" + id));
        while (System.nanoTime() < deadline && job.get("finished") == null) {
            sleep(250);
            job = ok(as("alice").get(IMPORTS + "/" + id));
        }
        assertThat((Object) job.get("finished"))
                .as("import %d ended within %s", id, WAIT)
                .isNotNull();
        return job;
    }

    static void awaitRequest(String path) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && ExportServer.requests(path) == 0) {
            sleep(20);
        }
        assertThat(ExportServer.requests(path)).as("requests of %s", path).isPositive();
    }

    static JsonPath ok(Response response) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        return response.jsonPath();
    }

    static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
