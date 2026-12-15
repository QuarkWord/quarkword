package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpVersion;
import io.vertx.core.http.RequestOptions;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.security.SystemIdentity;

/**
 * The fallback page with the blocks-render module over HTTP: a singular post renders through WordPress's title and
 * content chains as the main loop's post (lazy loading from the fourth image), with the requested content page and
 * the single view's more span (WordPress's strings, recorded with php on a classic theme), {@code ]]>} escaped as
 * {@code the_content()} escapes it, the collected styles where WordPress's classic-theme template buffer prints them
 * (the stored styles right before {@code </head>}, the bare support tags at the end of the body), the post-password
 * cookie unlocking another post's gallery, the smilies under the site URL and a protected post's content never
 * shown, its form passed through the chain. A single site with plain permalinks whose {@code home} and
 * {@code siteurl} carry the test port; on both databases. The other front tests run without blocks-render and keep
 * their pages as they were.
 */
class FallbackRenderDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            FrontApp.withBlocksRender(FallbackRenderDbTest.class, StoringOutputFilter.class, RequestHostProbe.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Media media;

    @Inject
    SystemIdentity system;

    @Inject
    Vertx vertx;

    /** The inline style WordPress prints at the start of every page's head. */
    static final String AUTO_SIZES = "<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
            + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
            + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n</style>\n";

    static String host;
    static String home;

    @BeforeEach
    void cast() {
        if (host != null) {
            return;
        }
        host = "localhost:" + RestAssured.port;
        home = "http://" + host;
        TestData.textOption(dataSource, TestData.MAIN, "home", home);
        TestData.textOption(dataSource, TestData.MAIN, "siteurl", home);
        TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "");
        TestData.textOption(dataSource, TestData.MAIN, "blogname", "Render test");
    }

    private PostId post(String slug, String title, String content) {
        return post(slug, title, content, "");
    }

    private PostId post(String slug, String title, String content, String password) {
        PostId id = TestData.post(
                dataSource, TestData.MAIN, "post", "publish", slug, null, null, "2026-06-01T10:00:00Z", false);
        Jdbc.update(
                dataSource,
                "update qw_post set title = ?, content = ?, excerpt = ?, password = ? where id = ?",
                title,
                content,
                "EXCERPT OF " + slug,
                password,
                id.value());
        return id;
    }

    private static RequestSpecification http() {
        return Http.at(host, null);
    }

    private static String page(String query) {
        return http().get("/?" + query).then().statusCode(200).extract().asString();
    }

    /** The page's {@code entry-content} block. */
    private static String content(String page) {
        int start = page.indexOf("<div class=\"entry-content\">") + "<div class=\"entry-content\">".length();
        return page.substring(start, page.indexOf("</div>\n</article>", start));
    }

    /** The {@code name=value} pair of the post-password cookie the postpass action sets for {@code password}. */
    private static String cookie(String password) {
        Response response = http().contentType("application/x-www-form-urlencoded")
                .body("post_password=" + password)
                .post("/wp-login.php?action=postpass");
        List<String> lines = response.headers().getValues("Set-Cookie");
        assertThat(lines).hasSize(1);
        return lines.get(0).substring(0, lines.get(0).indexOf(';'));
    }

    @Test
    void singularPostRendersThroughTheChain() {
        PostId id = post(
                "chained",
                "\"Quoted\" -- title",
                "<!-- wp:paragraph -->\n<p>Hello -- world</p>\n<!-- /wp:paragraph -->");
        String page = page("p=" + id.value());
        assertThat(page)
                .contains("<title>&#8220;Quoted&#8221; &#8212; title &#8211; Render test</title>\n" + AUTO_SIZES
                        + "</head>")
                .contains("<h1 class=\"entry-title\">&#8220;Quoted&#8221; &#8212; title</h1>");
        assertThat(content(page)).isEqualTo("\n<p class=\"wp-block-paragraph\">Hello &#8212; world</p>\n");
    }

    @Test
    void storedStylesAreHoistedBeforeHeadEnd() {
        PostId id = post("stored", "Stored", "<!-- wp:paragraph -->\n<p>store-me</p>\n<!-- /wp:paragraph -->");
        String page = page("p=" + id.value());
        assertThat(page)
                .contains("<title>Stored &#8211; Render test</title>\n"
                        + AUTO_SIZES
                        + "<style id=\"core-block-supports-inline-css\">\n"
                        + ".wp-elements-1 a{color:#f00;}\n"
                        + "/*# sourceURL=core-block-supports-inline-css */\n</style>\n"
                        + "<style id=\"wp-style-engine-my-store-inline-css\">\n"
                        + ".my-x{color:blue;}\n"
                        + "/*# sourceURL=wp-style-engine-my-store-inline-css */\n</style>\n"
                        + "</head>\n")
                .endsWith("</article>\n</main>\n<style>.direct{color:green}</style>\n</body>\n</html>\n");
    }

    @Test
    void mainLoopLazyLoadsFromTheFourthImage() {
        StringBuilder text = new StringBuilder();
        for (int i = 1; i <= 5; i++) {
            text.append("<p>p")
                    .append(i)
                    .append(" <img src=\"https://example.org/i")
                    .append(i)
                    .append(".jpg\" width=\"800\" height=\"600\" alt=\"\"></p>\n\n");
        }
        PostId id = post("images", "Images", text.toString());
        // WordPress's answer for this content on its own page (the parity case t15-page-main-loop-images)
        assertThat(content(page("p=" + id.value())))
                .isEqualTo("<p>p1 <img fetchpriority=\"high\" decoding=\"async\" src=\"https://example.org/i1.jpg\""
                        + " width=\"800\" height=\"600\" alt=\"\"></p>\n"
                        + "<p>p2 <img decoding=\"async\" src=\"https://example.org/i2.jpg\" width=\"800\" height=\"600\""
                        + " alt=\"\"></p>\n"
                        + "<p>p3 <img decoding=\"async\" src=\"https://example.org/i3.jpg\" width=\"800\" height=\"600\""
                        + " alt=\"\"></p>\n"
                        + "<p>p4 <img loading=\"lazy\" decoding=\"async\" src=\"https://example.org/i4.jpg\" width=\"800\""
                        + " height=\"600\" alt=\"\"></p>\n"
                        + "<p>p5 <img loading=\"lazy\" decoding=\"async\" src=\"https://example.org/i5.jpg\" width=\"800\""
                        + " height=\"600\" alt=\"\"></p>\n");
    }

    @Test
    void cdataEndIsEscaped() {
        PostId id = post("cdata", "Cdata", "a ]]> b");
        assertThat(content(page("p=" + id.value()))).isEqualTo("<p>a ]]&gt; b</p>\n");
    }

    @Test
    void paginatedPostShowsPageTwo() {
        PostId mixed = post("mixed", "Mixed", "x<!--more-->x2<!--nextpage-->y<!--more-->y2");
        assertThat(content(page("p=" + mixed.value() + "&page=2")))
                .isEqualTo("<p>y<span id=\"more-" + mixed.value() + "\"></span>y2</p>\n");
        PostId classic = post("classic-pages", "Classic pages", "x<!--nextpage-->y");
        assertThat(content(page("p=" + classic.value()))).isEqualTo("<p>x</p>\n");
        assertThat(content(page("p=" + classic.value() + "&page=2"))).isEqualTo("<p>y</p>\n");
        PostId blocks = post(
                "block-pages",
                "Block pages",
                "<!-- wp:paragraph -->\n<p>x</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:nextpage -->\n<!--nextpage-->\n"
                        + "<!-- /wp:nextpage -->\n\n<!-- wp:paragraph -->\n<p>y</p>\n<!-- /wp:paragraph -->");
        assertThat(content(page("p=" + blocks.value()))).isEqualTo("\n<p class=\"wp-block-paragraph\">x</p>\n\n\n");
        assertThat(content(page("p=" + blocks.value() + "&page=2")))
                .isEqualTo("\n\n\n<p class=\"wp-block-paragraph\">y</p>\n");
        // a line feed run on both sides of a break loses one line feed on each side first (WordPress's answer)
        PostId runs = post(
                "line-feed-runs",
                "Line feed runs",
                "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->\n\n\n<!--nextpage-->\n\n\n\n"
                        + "<!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->");
        assertThat(content(page("p=" + runs.value()))).isEqualTo("<p class=\"wp-block-paragraph\">a</p>\n");
        assertThat(content(page("p=" + runs.value() + "&page=2")))
                .isEqualTo("\n\n<p class=\"wp-block-paragraph\">b</p>");
    }

    @Test
    void singularMoreBecomesASpan() {
        PostId plain = post("more-plain", "More", "a<!--more-->b");
        assertThat(content(page("p=" + plain.value())))
                .isEqualTo("<p>a<span id=\"more-" + plain.value() + "\"></span>b</p>\n");
        PostId text = post("more-text", "More text", "a<!--more Read on-->b");
        assertThat(content(page("p=" + text.value())))
                .isEqualTo("<p>a<span id=\"more-" + text.value() + "\"></span>b</p>\n");
        PostId noTeaser = post("no-teaser", "No teaser", "<!--noteaser-->a<!--more-->b");
        assertThat(content(page("p=" + noTeaser.value())))
                .isEqualTo("<p><span id=\"more-" + noTeaser.value() + "\"></span>b</p>\n");
        PostId block = post(
                "more-block",
                "More block",
                "<!-- wp:paragraph -->\n<p>a</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:more -->\n<!--more-->\n"
                        + "<!-- /wp:more -->\n\n<!-- wp:paragraph -->\n<p>b</p>\n<!-- /wp:paragraph -->");
        assertThat(content(page("p=" + block.value())))
                .isEqualTo("\n<p class=\"wp-block-paragraph\">a</p>\n\n\n\n<span id=\"more-" + block.value()
                        + "\"></span>\n\n\n\n<p class=\"wp-block-paragraph\">b</p>\n");
    }

    @Test
    void theCookieUnlocksAnotherPostsGallery() throws Exception {
        PostId locked = post("gallery-parent", "Gallery parent", "x", "pw");
        MediaSnapshot image = system.call(() -> media.upload(Upload.builder("unlocked.jpg", jpeg(640, 480))
                .declaredType("image/jpeg")
                .parent(locked)
                .title("Unlocked")
                .build()));
        PostId shown = post("gallery-post", "Gallery post", "[gallery id=\"" + locked.value() + "\"]");
        String without = content(page("p=" + shown.value()));
        assertThat(without).doesNotContain("gallery");
        String with = content(http().header("Cookie", cookie("pw"))
                .get("/?p=" + shown.value())
                .then()
                .statusCode(200)
                .extract()
                .asString());
        assertThat(with)
                .contains("<div id='gallery-1' class='gallery galleryid-" + locked.value())
                .contains("attachment_id=" + image.post().id().value());
        // the wrong password unlocks nothing
        String wrong = content(http().header("Cookie", cookie("nope"))
                .get("/?p=" + shown.value())
                .then()
                .statusCode(200)
                .extract()
                .asString());
        assertThat(wrong).doesNotContain("gallery");
    }

    @Test
    void theRenderKnowsTheRequestsHost() {
        // the Host header as sent, as WordPress's blocks read HTTP_HOST
        PostId id = post("host", "Host", "<p>at {request-host}</p>");
        assertThat(content(page("p=" + id.value()))).contains("<p>at " + host + "</p>");
    }

    @Test
    void anHttp2RequestNamesItsHostInItsAuthority() throws Exception {
        // HTTP/2 names the host in :authority and sends no Host header; WordPress's server fills HTTP_HOST from it
        PostId id = post("authority", "Authority", "<p>at {request-host}</p>");
        HttpClient client = vertx.createHttpClient(
                new HttpClientOptions().setProtocolVersion(HttpVersion.HTTP_2).setHttp2ClearTextUpgrade(false));
        try {
            // the body is asked for in the same step that receives the response, so no data arrives before it is read
            HttpClientResponse[] response = new HttpClientResponse[1];
            String page = client.request(new RequestOptions()
                            .setMethod(HttpMethod.GET)
                            .setHost("localhost")
                            .setPort(RestAssured.port)
                            .setURI("/?p=" + id.value()))
                    .compose(request -> request.send())
                    .compose(received -> {
                        response[0] = received;
                        return received.body();
                    })
                    .toCompletionStage()
                    .toCompletableFuture()
                    .get(10, TimeUnit.SECONDS)
                    .toString();
            assertThat(response[0].version()).isEqualTo(HttpVersion.HTTP_2);
            assertThat(response[0].statusCode()).isEqualTo(200);
            assertThat(content(page)).contains("<p>at " + host + "</p>");
        } finally {
            client.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void smiliesUseTheSiteUrlOverHttp() {
        PostId id = post("smiley", "Smiley", "a :mrgreen: b");
        assertThat(content(page("p=" + id.value())))
                .contains("src=\"http://" + host + "/wp-includes/images/smilies/mrgreen.png\"");
    }

    @Test
    void aProtectedPostNeverShowsItsContentOrExcerpt() {
        PostId id = post(
                "protected",
                "Secret \"recipe\"",
                "<!-- wp:paragraph -->\n<p>SECRET CONTENT</p>\n<!-- /wp:paragraph -->",
                "s3");
        String locked = page("p=" + id.value());
        assertThat(locked)
                .contains("<h1 class=\"entry-title\">Protected: Secret &#8220;recipe&#8221;</h1>")
                .contains("class=\"post-password-form\"")
                .doesNotContain("SECRET CONTENT", "EXCERPT OF protected", "s3");
        // the form goes through the content filters as WordPress's the_content() passes it (WordPress's answer on a
        // classic theme)
        assertThat(content(locked))
                .isEqualTo("<form action=\"" + home + "/wp-login.php?action=postpass\" class=\"post-password-form\""
                        + " method=\"post\"><input type=\"hidden\" name=\"redirect_to\" value=\"" + home + "/?p="
                        + id.value() + "\" /></p>\n<p>This content is password-protected. To view it, please enter the"
                        + " password below.</p>\n<p><label for=\"pwbox-" + id.value() + "\">Password: <input"
                        + " name=\"post_password\" id=\"pwbox-" + id.value()
                        + "\" type=\"password\" spellcheck=\"false\""
                        + " required size=\"20\" /></label> <input type=\"submit\" name=\"Submit\" value=\"Enter\""
                        + " /></p>\n</form>\n");
        assertThat(http().get("/").then().statusCode(200).extract().asString())
                .doesNotContain("SECRET CONTENT", "EXCERPT OF protected");
        String unlocked = http().header("Cookie", cookie("s3"))
                .get("/?p=" + id.value())
                .then()
                .statusCode(200)
                .extract()
                .asString();
        assertThat(content(unlocked)).isEqualTo("\n<p class=\"wp-block-paragraph\">SECRET CONTENT</p>\n");
    }

    private static Path jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "render", ".jpg");
        ImageIO.write(image, "jpg", file.toFile());
        return file;
    }
}
