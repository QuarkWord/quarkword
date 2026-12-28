package org.quarkword.it.theme;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import javax.imageio.ImageIO;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wporacle.StyleElementDigest;

/**
 * Whole front-end pages of a block theme ({@code qwcanvas}) and a classic Qute theme ({@code qwshellq}), on both
 * databases, compared byte for byte with the pages WordPress 7.1.3 printed for the same theme (its PHP twin for the
 * Qute theme), rows and requests. Each site is a site of the network at the root of a domain of its own, with
 * WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, ten posts per page, the site "Test"
 * and its tagline, the image {@code sunset.png} (1200 by 800, uploaded through the REST API) as the site icon and the
 * Qute theme's custom logo, and the posts and pages that {@code ItPageFixtureResource} writes.
 *
 * <p>Each expected page is WordPress's page with these changes only: the {@code global-styles} element, where
 * WordPress printed one, written as its digest line ({@link StyleElementDigest}: its length in bytes and its SHA-256,
 * from its start tag through its {@code </style>}; the line feed after it and every other byte kept, blank lines
 * included), so no WordPress CSS is kept here while every byte is still compared; WordPress's feed links not printed
 * (removed inside WordPress); the host {@code http://example.org} written {@code {H}}, the image's address without its
 * extension {@code {F}} and each fixture id {@code {name}}, replaced here by this site's address, its upload's address
 * and its ids. Each page this application prints has its {@code global-styles} element written the same way before
 * the comparison; that element must hold neither the site's address nor its upload's, whose tokens would make the
 * digests differ. WordPress ran with every file style printed as a link, as this application does at an inline size
 * limit of 0.
 */
@QuarkusTest
class ThemePagesDbTest {

    /** The compared requests: page name, path. */
    static final Map<String, String> REQUESTS = new LinkedHashMap<>();

    static {
        REQUESTS.put("front", "/");
        REQUESTS.put("single", "/2026/01/05/first-post/");
        REQUESTS.put("page", "/about/");
        REQUESTS.put("childpage", "/about/team/");
        REQUESTS.put("category", "/category/news/");
        REQUESTS.put("tag", "/tag/featured/");
        REQUESTS.put("author", "/author/jane/");
        REQUESTS.put("month", "/2026/01/");
        REQUESTS.put("year", "/2026/");
        REQUESTS.put("day", "/2026/01/05/");
        REQUESTS.put("search", "/?s=post");
        REQUESTS.put("search-none", "/?s=zzzz");
        REQUESTS.put("404", "/nope/");
        REQUESTS.put("paged", "/page/2/");
        REQUESTS.put("protected", "/2026/01/06/secret/");
    }

    static final List<String> THEMES = List.of("qwcanvas", "qwshellq");

    /** The id of WordPress's global styles element. */
    static final String GLOBAL_STYLES = "global-styles-inline-css";

    /** The page sites of this application run, by theme. */
    static final Map<String, PageSite> SITES = new ConcurrentHashMap<>();

    /** Obtains tokens from the Dev Services Keycloak. */
    KeycloakTestClient keycloak = new KeycloakTestClient();

    /** A request to {@code host} as {@code user}, or an anonymous one for null; redirects are not followed. */
    RequestSpecification as(String user, String host) {
        RequestSpecification request = given().header("Host", host).redirects().follow(false);
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void pagesAsWordPress() {
        pagesAsWordPress(this::as);
    }

    @Test
    void contentForAnotherSiteIsRefused() {
        // the fixture route writes only into the site the request is bound to: from one page site's host, a request
        // naming the other page site is refused, even for a network administrator, and changes nothing there
        PageSite canvas = site(this::as, "qwcanvas");
        PageSite shell = site(this::as, "qwshellq");
        Map<String, String> before = shell.totals(this::as);
        as("alice", canvas.domain)
                .contentType(ContentType.JSON)
                .body(Map.of("site", shell.id, "image", Long.parseLong(shell.tokens.get("{image}")), "large", "x"))
                .post("/it/page-sites/content")
                .then()
                .statusCode(403);
        assertThat(shell.totals(this::as)).isEqualTo(before);
        assertThat(canvas.get(this::as, "/", null)).isEqualTo(canvas.expected("front"));
    }

    @Test
    void eachSiteRendersItsOwnPage() throws Exception {
        // two sites, one per theme, requested at the same time: 200 requests on two threads, each thread alternating
        // between the sites; every answer is its own site's page, byte for byte
        List<PageSite> both =
                THEMES.stream().map(theme -> site(this::as, theme)).toList();
        List<String> paths = List.of("single", "front");
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<List<String>>> runs = new ArrayList<>();
            for (int thread = 0; thread < 2; thread++) {
                int offset = thread;
                runs.add(threads.submit(() -> {
                    List<String> wrong = new ArrayList<>();
                    for (int i = 0; i < 100; i++) {
                        PageSite site = both.get((i + offset) % 2);
                        String name = paths.get((i / 2) % 2);
                        String page = site.get(this::as, REQUESTS.get(name), null);
                        if (!page.equals(site.expected(name))) {
                            wrong.add(site.theme + " " + name + " (request " + i + ")");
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
     * Every page of both themes as WordPress printed it: the requests of {@link #REQUESTS}, then a protected post
     * unlocked by the password cookie WordPress's {@code postpass} action sets, a static front page and posts page
     * (the page Contact on the front, About for the posts), and a single post of a site that asks search engines not
     * to index it.
     */
    static void pagesAsWordPress(BiFunction<String, String, RequestSpecification> as) {
        SoftAssertions pages = new SoftAssertions();
        for (String theme : THEMES) {
            sitePages(pages, as, site(as, theme));
        }
        pages.assertAll();
    }

    /** The pages of {@link #pagesAsWordPress} for one page site, each checked into {@code pages}. */
    static void sitePages(SoftAssertions pages, BiFunction<String, String, RequestSpecification> as, PageSite site) {
        String theme = site.theme;
        for (Map.Entry<String, String> request : REQUESTS.entrySet()) {
            pages.assertThat(site.get(as, request.getValue(), null))
                    .as("%s %s", theme, request.getKey())
                    .isEqualTo(site.expected(request.getKey()));
        }
        // the password form's cookie unlocks the protected post
        Response unlock = as.apply(null, site.domain)
                .contentType(ContentType.URLENC)
                .body("post_password=pw1")
                .post("/wp-login.php?action=postpass");
        String cookie = unlock.header("Set-Cookie");
        pages.assertThat(cookie).as("%s password cookie", theme).isNotNull();
        if (cookie != null) {
            pages.assertThat(site.get(as, "/2026/01/06/secret/", cookie.substring(0, cookie.indexOf(';'))))
                    .as("%s protected-unlocked", theme)
                    .isEqualTo(site.expected("protected-unlocked"));
        }
        // a static front page and a page for the posts
        site.option(as, "show_on_front", "\"page\"");
        site.option(as, "page_on_front", site.tokens.get("{contact}"));
        site.option(as, "page_for_posts", site.tokens.get("{about}"));
        try {
            pages.assertThat(site.get(as, "/", null))
                    .as("%s staticfront", theme)
                    .isEqualTo(site.expected("staticfront"));
            pages.assertThat(site.get(as, "/about/", null))
                    .as("%s postspage", theme)
                    .isEqualTo(site.expected("postspage"));
        } finally {
            site.option(as, "show_on_front", "\"posts\"");
            site.option(as, "page_on_front", "0");
            site.option(as, "page_for_posts", "0");
        }
        // a site asking search engines not to index it
        site.setPublic(as, 0);
        try {
            pages.assertThat(site.get(as, "/2026/01/05/first-post/", null))
                    .as("%s private-single", theme)
                    .isEqualTo(site.expected("private-single"));
        } finally {
            site.setPublic(as, 1);
        }
    }

    /** The page site of {@code theme}, made on first use. */
    static PageSite site(BiFunction<String, String, RequestSpecification> as, String theme) {
        return SITES.computeIfAbsent(theme, key -> PageSite.create(as, key));
    }

    /** A site of the network with the fixture, at the root of its own domain, and its tokens' values. */
    record PageSite(String theme, long id, String domain, Map<String, String> tokens) {

        static PageSite create(BiFunction<String, String, RequestSpecification> as, String theme) {
            String domain = theme + "-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
            long id = as.apply("alice", "localhost")
                    .contentType(ContentType.JSON)
                    .body(Map.of("domain", domain, "title", "Test"))
                    .post("/it/page-sites")
                    .then()
                    .statusCode(200)
                    .extract()
                    .jsonPath()
                    .getLong("id");
            PageSite site = new PageSite(theme, id, domain, new LinkedHashMap<>());
            site.option(as, "permalink_structure", "\"/%year%/%monthnum%/%day%/%postname%/\"");
            site.option(as, "show_on_front", "\"posts\"");
            site.option(as, "blogname", "\"Test\"");
            site.option(as, "blogdescription", "\"Just another test site\"");
            site.option(as, "stylesheet", "\"" + theme + "\"");
            site.option(as, "template", "\"" + theme + "\"");
            // the image, through the REST API, with WordPress's title and alternative text
            Response upload = as.apply("alice", domain)
                    .contentType("image/png")
                    .header("Content-Disposition", "attachment; filename=\"sunset.png\"")
                    .body(png())
                    .post("/wp-json/wp/v2/media");
            upload.then().statusCode(201);
            JsonPath media = upload.jsonPath();
            long image = media.getLong("id");
            String file = media.getString("source_url");
            String large = media.getString("media_details.sizes.large.source_url");
            as.apply("alice", domain)
                    .contentType(ContentType.JSON)
                    .body(Map.of("title", "Sunset", "alt_text", "A sunset"))
                    .post("/wp-json/wp/v2/media/" + image)
                    .then()
                    .statusCode(200);
            Map<String, Object> ids = as.apply("alice", domain)
                    .contentType(ContentType.JSON)
                    .body(Map.of("site", id, "image", image, "large", large))
                    .post("/it/page-sites/content")
                    .then()
                    .statusCode(200)
                    .extract()
                    .jsonPath()
                    .getMap("");
            site.option(as, "site_icon", Long.toString(image));
            site.option(as, "theme_mods_qwshellq", "{\"custom_logo\":" + image + "}");
            site.tokens.put("{H}", "http://" + domain);
            site.tokens.put("{F}", file.substring(0, file.lastIndexOf('.')));
            site.tokens.put("{image}", Long.toString(image));
            ids.forEach((name, value) -> site.tokens.put("{" + name + "}", String.valueOf(value)));
            return site;
        }

        /**
         * The page at {@code path} for a visitor, with the cookie {@code cookie} (none for null), as text, its
         * {@code global-styles} element written as its digest line.
         */
        String get(BiFunction<String, String, RequestSpecification> as, String path, String cookie) {
            RequestSpecification request = as.apply(null, domain).urlEncodingEnabled(false);
            if (cookie != null) {
                request.header("Cookie", cookie);
            }
            return digested(new String(request.get(path).asByteArray(), StandardCharsets.UTF_8));
        }

        /**
         * {@code page} with its {@code global-styles} element written as its digest line; the element must hold no
         * value this site's tokens stand for (its address, its upload's address), which the expected digest could
         * not have.
         */
        String digested(String page) {
            String digested = StyleElementDigest.digest(page, GLOBAL_STYLES);
            if (!digested.equals(page)) {
                // the bytes before the line are the page's; the bytes after it are the page's after the element
                int start = digested.indexOf("<!-- " + GLOBAL_STYLES + " ");
                int lineEnd = digested.indexOf(" -->", start) + " -->".length();
                String element = page.substring(start, page.length() - (digested.length() - lineEnd));
                for (String token : List.of("{H}", "{F}")) {
                    String value = tokens.get(token);
                    assertThat(value == null || !element.contains(value))
                            .as("the global-styles element of %s holds the value of %s", domain, token)
                            .isTrue();
                }
            }
            return digested;
        }

        /** The expected page {@code name} of this site's theme, its tokens replaced by this site's values. */
        String expected(String name) {
            String page;
            try (InputStream in =
                    ThemePagesDbTest.class.getResourceAsStream("/pages/" + theme + "/" + name + ".html")) {
                assertThat(in).as("expected page %s/%s", theme, name).isNotNull();
                page = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            for (Map.Entry<String, String> token : tokens.entrySet()) {
                page = page.replace(token.getKey(), token.getValue());
            }
            return page;
        }

        /** The site's numbers of posts, pages, categories, tags and users, as the REST API counts them. */
        Map<String, String> totals(BiFunction<String, String, RequestSpecification> as) {
            Map<String, String> totals = new LinkedHashMap<>();
            for (String route :
                    List.of("posts?status=any", "pages?status=any", "categories?hide_empty=false", "tags", "users")) {
                Response answer = as.apply("alice", domain).get("/wp-json/wp/v2/" + route);
                answer.then().statusCode(200);
                totals.put(route, answer.header("X-WP-Total"));
            }
            return totals;
        }

        void option(BiFunction<String, String, RequestSpecification> as, String name, String json) {
            as.apply("alice", domain)
                    .contentType(ContentType.JSON)
                    .body(json)
                    .put("/it/options/" + name)
                    .then()
                    .statusCode(200);
        }

        void setPublic(BiFunction<String, String, RequestSpecification> as, int value) {
            as.apply("alice", "localhost")
                    .contentType(ContentType.JSON)
                    .body(Map.of("site", id, "value", value))
                    .put("/it/page-sites/public")
                    .then()
                    .statusCode(200);
        }
    }

    /** A PNG of 1200 by 800 pixels. */
    static byte[] png() {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB), "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
