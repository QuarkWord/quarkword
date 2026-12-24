package org.quarkword.it.theme;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.quarkword.it.theme.ThemePagesDbTest.PageSite;

/**
 * Whole front-end pages of a classic theme written with the Qute API ({@code qwapiq}: its shell prints the custom
 * logo, the site's name and address, the header image, the tagline and a theme file's address; its index runs the
 * loop with the post's id, classes, title, permalink, thumbnail, content and excerpt; its {@code image} template
 * stands for the attachment page of an image), on both databases, compared byte for byte with the pages WordPress
 * 7.1.3 printed for its PHP twin, on the fixture of {@link ThemePagesDbTest} with the image also as the theme's
 * custom logo and header image. The expected pages follow the rules of {@link ThemePagesDbTest}.
 */
@QuarkusTest
class ThemeApiPagesDbTest {

    static final String THEME = "qwapiq";

    /** The page sites of this class, by theme. */
    static final Map<String, PageSite> SITES = new ConcurrentHashMap<>();

    KeycloakTestClient keycloak = new KeycloakTestClient();

    RequestSpecification as(String user, String host) {
        RequestSpecification request = given().header("Host", host).redirects().follow(false);
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void pagesAsWordPress() {
        pagesAsWordPress(this::as);
    }

    @Test
    void attachmentTemplateFromRealMime() {
        // the image uploaded through the REST API is stored as image/png, so its page is the theme's image template
        // (the third of image-png, png, image and attachment)
        PageSite site = apiSite(this::as);
        JsonPath media = as("alice", site.domain())
                .get("/wp-json/wp/v2/media/" + site.tokens().get("{image}"))
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        assertThat(media.getString("mime_type")).isEqualTo("image/png");
        assertThat(media.getString("link")).isEqualTo(site.tokens().get("{H}") + "/sunset/");
        String page = attachmentPage(this::as, site);
        assertThat(page).contains("<main id=\"main\">\n<p>qwapiq image template</p>\n</main>");
        assertThat(page).isEqualTo(site.expected("attachment"));
    }

    @Test
    void eachSiteRendersItsOwnApiPage() throws Exception {
        // a site on the Qute API theme and a site on the block theme with patterns, requested at the same time: 200
        // requests on two threads, each alternating between the sites; every answer is its own site's page (its name,
        // logo, header image, posts and theme), byte for byte
        PageSite api = apiSite(this::as);
        PageSite patterns = SITES.computeIfAbsent("qwpatterns", key -> PageSite.create(this::as, key));
        List<String[]> pages =
                List.of(new String[] {"single", "/2026/01/05/first-post/"}, new String[] {"front", "/"}, new String[] {
                    "front", "/"
                });
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<List<String>>> runs = new ArrayList<>();
            for (int thread = 0; thread < 2; thread++) {
                int offset = thread;
                runs.add(threads.submit(() -> {
                    List<String> wrong = new ArrayList<>();
                    for (int i = 0; i < 100; i++) {
                        boolean onApi = (i + offset) % 2 == 0;
                        PageSite site = onApi ? api : patterns;
                        String[] page = onApi ? pages.get((i / 2) % 2) : pages.get(2);
                        if (!site.get(this::as, page[1], null).equals(site.expected(page[0]))) {
                            wrong.add(site.theme() + " " + page[0] + " (request " + i + ")");
                        }
                    }
                    return wrong;
                }));
            }
            List<String> wrong = new ArrayList<>();
            for (Future<List<String>> run : runs) {
                wrong.addAll(run.get(120, TimeUnit.SECONDS));
            }
            assertThat(wrong).isEmpty();
        } finally {
            threads.shutdownNow();
        }
    }

    /**
     * Every page of the Qute API theme as WordPress printed it: the pages of {@link ThemePagesDbTest#sitePages}, then
     * the image's attachment page with attachment pages turned on.
     */
    static void pagesAsWordPress(BiFunction<String, String, RequestSpecification> as) {
        PageSite site = apiSite(as);
        SoftAssertions pages = new SoftAssertions();
        ThemePagesDbTest.sitePages(pages, as, site);
        pages.assertThat(attachmentPage(as, site)).as("%s attachment", THEME).isEqualTo(site.expected("attachment"));
        pages.assertAll();
    }

    /** The image's attachment page, with attachment pages turned on for the request. */
    static String attachmentPage(BiFunction<String, String, RequestSpecification> as, PageSite site) {
        site.option(as, "wp_attachment_pages_enabled", "\"1\"");
        try {
            return site.get(as, "/sunset/", null);
        } finally {
            site.option(as, "wp_attachment_pages_enabled", "\"0\"");
        }
    }

    /**
     * The page site of the Qute API theme, made on first use: the fixture of {@link PageSite#create}, with the image
     * as the theme's custom logo and as its header image ({@code header_image_data} naming the attachment, at its full
     * size).
     */
    static PageSite apiSite(BiFunction<String, String, RequestSpecification> as) {
        return SITES.computeIfAbsent(THEME, key -> {
            PageSite site = PageSite.create(as, key);
            String image = site.tokens().get("{image}");
            String url = site.tokens().get("{F}") + ".png";
            site.option(
                    as,
                    "theme_mods_" + THEME,
                    "{\"custom_logo\":" + image + ",\"header_image\":\"" + url + "\",\"header_image_data\":"
                            + "{\"attachment_id\":" + image + ",\"url\":\"" + url + "\",\"thumbnail_url\":\"" + url
                            + "\",\"height\":800,\"width\":1200}}");
            return site;
        });
    }
}
