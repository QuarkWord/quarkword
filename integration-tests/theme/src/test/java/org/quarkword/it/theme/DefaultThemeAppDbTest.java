package org.quarkword.it.theme;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import org.quarkword.it.theme.ThemePagesDbTest.PageSite;

/**
 * WordPress's default theme, Twenty Twenty-Five, installed in the application from the test jar that converts it from
 * the pinned WordPress release, on both databases: what WordPress 7.1.3 registers for it, the structure its pages
 * share with WordPress's, the files it serves, its registrations seen by its own sites only, and its front page within
 * a time bound. The theme's text is never written here: each expected value is a fixed string or count WordPress
 * printed for the same theme (names, slugs, classes, the template's address), or the bytes of the converted theme
 * itself. Each site is a page site of {@link ThemePagesDbTest} (WordPress's fixture) switched to the theme.
 */
@QuarkusTest
class DefaultThemeAppDbTest {

    static final String THEME = "twentytwentyfive";

    /** Where the converted theme's files are on the class path. */
    static final String FILES = "META-INF/quarkword/themes/" + THEME + "/";

    /** The core patterns WordPress registers before the theme's, in its order. */
    static final List<String> CORE_PATTERNS = List.of(
            "core/query-standard-posts",
            "core/query-medium-posts",
            "core/query-small-posts",
            "core/query-grid-posts",
            "core/query-large-title-posts",
            "core/query-offset-posts",
            "core/navigation-overlay",
            "core/navigation-overlay-black-bg",
            "core/navigation-overlay-accent-bg",
            "core/navigation-overlay-centered",
            "core/navigation-overlay-centered-with-extras");

    /** A paragraph bound to the post format source, then a list, as a post's content. */
    static final String FORMAT_AND_LIST = "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":"
            + "\"twentytwentyfive/format\"}}}} --><p>Saved</p><!-- /wp:paragraph -->\n\n<!-- wp:list --><ul"
            + " class=\"wp-block-list\"><!-- wp:list-item --><li>One</li><!-- /wp:list-item --></ul><!-- /wp:list -->";

    /** The skip link WordPress prints before the site's blocks, which open with the header part's wrapper. */
    static final String SKIP_LINK = "<a class=\"skip-link screen-reader-text\" id=\"wp-skip-link\""
            + " href=\"#wp--skip-link--target\">Skip to content</a><div class=\"wp-site-blocks\">"
            + "<header class=\"wp-block-template-part\">";

    /** The page sites of this class, by theme. */
    static final Map<String, PageSite> SITES = new ConcurrentHashMap<>();

    KeycloakTestClient keycloak = new KeycloakTestClient();

    RequestSpecification as(String user, String host) {
        RequestSpecification request = given().header("Host", host).redirects().follow(false);
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void registersAsWordPress() {
        PageSite site = site(this::as);
        // the core patterns, then the theme's 98 in WordPress's order
        List<String> patterns = names(as("alice", site.domain()).get("/wp-json/wp/v2/block-patterns/patterns"));
        assertThat(patterns).hasSize(109);
        assertThat(patterns.subList(0, 11)).containsExactlyElementsOf(CORE_PATTERNS);
        assertThat(patterns.subList(11, 109))
                .allSatisfy(name -> assertThat(name).startsWith(THEME + "/"));
        assertThat(patterns.subList(11, 16))
                .containsExactly(
                        "twentytwentyfive/banner-about-book",
                        "twentytwentyfive/banner-cover-big-heading",
                        "twentytwentyfive/banner-intro-image",
                        "twentytwentyfive/banner-intro",
                        "twentytwentyfive/banner-poster");
        // the core categories, then the theme's two
        List<String> categories = names(as("alice", site.domain()).get("/wp-json/wp/v2/block-patterns/categories"));
        assertThat(categories).hasSize(23);
        assertThat(categories.subList(21, 23)).containsExactly("twentytwentyfive_page", "twentytwentyfive_post-format");
        // the active theme's record: a block theme of version 1.5 with its nine post formats
        Response record = as("alice", site.domain()).get("/wp-json/wp/v2/themes/" + THEME);
        record.then().statusCode(200);
        JsonNode theme = ThemeAppDbTest.json(record.asString());
        assertThat(theme.get("status").asText()).isEqualTo("active");
        assertThat(theme.get("is_block_theme").asBoolean()).isTrue();
        assertThat(theme.get("version").asText()).isEqualTo("1.5");
        assertThat(theme.at("/theme_supports/formats").toString())
                .isEqualTo("[\"standard\",\"aside\",\"audio\",\"chat\",\"gallery\",\"image\",\"link\",\"quote\","
                        + "\"status\",\"video\"]");
        // its one page template, for pages only
        assertThat(availableTemplates(site, "page"))
                .isEqualTo("{\"\":\"Default template\",\"page-no-title\":\"Page No Title\"}");
        assertThat(availableTemplates(site, "post")).isEqualTo("[]");
    }

    @Test
    void pagesCarryTheThemesStructure() {
        pagesCarryTheThemesStructure(this::as);
    }

    @Test
    void servesTheThemesFiles() {
        servesTheThemesFiles(this::as);
    }

    @Test
    void eachSiteSeesOnlyItsThemesRegistrations() throws Exception {
        // a site on the default theme and a site on the block theme with patterns, requested at the same time: 200
        // requests on two threads, each alternating between the sites and going through the pattern list, the
        // category list and the front page; every answer holds its own site's theme's registrations only
        PageSite tt5 = site(this::as);
        assertThat(formatAndListPost(tt5)).isEqualTo("link");
        PageSite other = SITES.computeIfAbsent("qwpatterns", key -> PageSite.create(this::as, key));
        String token = keycloak.getAccessToken("alice");
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<List<String>>> runs = new ArrayList<>();
            for (int thread = 0; thread < 2; thread++) {
                int offset = thread;
                runs.add(threads.submit(() -> {
                    List<String> wrong = new ArrayList<>();
                    for (int i = 0; i < 100; i++) {
                        boolean onDefault = (i + offset) % 2 == 0;
                        PageSite site = onDefault ? tt5 : other;
                        String what = List.of("patterns", "categories", "front").get((i / 2) % 3);
                        String problem = registrations(site, onDefault, what, token);
                        if (problem != null) {
                            wrong.add(site.theme() + " " + what + " (request " + i + "): " + problem);
                        }
                    }
                    return wrong;
                }));
            }
            List<String> wrong = new ArrayList<>();
            for (Future<List<String>> run : runs) {
                wrong.addAll(run.get(180, TimeUnit.SECONDS));
            }
            assertThat(wrong).isEmpty();
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    void frontPagesWithinBudget() {
        // 50 front pages one after the other, after a first one: the theme's Qute patterns are parsed once per
        // installed theme, never per page
        PageSite site = site(this::as);
        assertThat(site.get(this::as, "/", null)).contains(SKIP_LINK);
        long start = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            assertThat(site.get(this::as, "/", null)).as("front page %d", i).contains(SKIP_LINK);
        }
        Duration took = Duration.ofNanos(System.nanoTime() - start);
        assertThat(took).isLessThan(FRONT_PAGES_BOUND);
    }

    /** The bound on 50 front pages: they take about 2.3 seconds here, and the bound is more than eight times that. */
    static final Duration FRONT_PAGES_BOUND = Duration.ofSeconds(20);

    /**
     * The front page and a missing page of a site on the default theme: their status, the body class WordPress prints
     * for them, the skip link with the header part's wrapper, and on the missing page the address of the theme's
     * images, which a pattern of its 404 template prints for the site it renders on.
     */
    static void pagesCarryTheThemesStructure(BiFunction<String, String, RequestSpecification> as) {
        PageSite site = site(as);
        Response front = as.apply(null, site.domain()).get("/");
        front.then().statusCode(200);
        String page = new String(front.asByteArray(), StandardCharsets.UTF_8);
        assertThat(page).contains("<body class=\"home blog wp-embed-responsive wp-theme-twentytwentyfive\">\n");
        assertThat(page).contains(SKIP_LINK);
        Response missing = as.apply(null, site.domain()).get("/nope/");
        missing.then().statusCode(404);
        String notFound = new String(missing.asByteArray(), StandardCharsets.UTF_8);
        assertThat(notFound).contains("<body class=\"error404 wp-embed-responsive wp-theme-twentytwentyfive\">\n");
        assertThat(notFound).contains(SKIP_LINK);
        String images = "http://" + site.domain() + "/wp-content/themes/twentytwentyfive/assets/images/";
        assertThat(count(notFound, images)).isEqualTo(1);
    }

    /**
     * The theme's files as the converted theme holds them: its minified stylesheet at the address WordPress prints
     * (with its version), one of its fonts, which sit one folder deeper; never its PHP files or its readme, which the
     * conversion leaves out.
     */
    static void servesTheThemesFiles(BiFunction<String, String, RequestSpecification> as) {
        Map<String, String> files = Map.of(
                "style.min.css?ver=1.5", "text/css",
                "assets/fonts/beiruti/Beiruti-VariableFont_wght.woff2", "font/woff2");
        for (Map.Entry<String, String> file : files.entrySet()) {
            String path = "/wp-content/themes/" + THEME + "/" + file.getKey();
            Response served = as.apply(null, "localhost").get(path);
            assertThat(served.statusCode()).as(path).isEqualTo(200);
            assertThat(served.header("Content-Type")).as(path).isEqualTo(file.getValue());
            String name = file.getKey().replace("?ver=1.5", "");
            assertThat(served.asByteArray()).as(path).isEqualTo(converted(name));
        }
        for (String path : List.of("functions.php", "readme.txt", "patterns/banner-poster.php")) {
            Response refused = as.apply(null, "localhost").get("/wp-content/themes/" + THEME + "/" + path);
            assertThat(refused.statusCode()).as(path).isEqualTo(404);
        }
    }

    /** The page site on the default theme, made on first use. */
    static PageSite site(BiFunction<String, String, RequestSpecification> as) {
        return SITES.computeIfAbsent(THEME, key -> PageSite.create(as, key));
    }

    /**
     * Whether one answer of {@code site} holds its own theme's registrations only: null when it does, else what is
     * wrong.
     */
    static String registrations(PageSite site, boolean onDefault, String what, String token) {
        if (what.equals("front")) {
            String page =
                    new String(given().header("Host", site.domain()).get("/").asByteArray(), StandardCharsets.UTF_8);
            boolean defaults = page.contains("wp-theme-twentytwentyfive")
                    && page.contains("ul.is-style-checkmark-list")
                    && page.contains("<p class=\"wp-block-paragraph\">Link</p>");
            boolean others = page.contains("wp-theme-qwpatterns") && page.contains("qwpatterns index");
            if (onDefault ? !defaults || others : defaults || !others || page.contains("checkmark")) {
                return "front page";
            }
            return null;
        }
        Response answer =
                given().header("Host", site.domain()).auth().oauth2(token).get("/wp-json/wp/v2/block-patterns/" + what);
        if (answer.statusCode() != 200) {
            return "status " + answer.statusCode();
        }
        List<String> names = names(answer);
        long theirs = names.stream().filter(name -> name.startsWith(THEME)).count();
        long expected = what.equals("patterns") ? 98 : 2;
        if (onDefault ? theirs != expected : theirs != 0) {
            return theirs + " of the default theme's " + what;
        }
        if (!onDefault && names.stream().noneMatch(name -> name.startsWith("qwp"))) {
            return "none of its own " + what;
        }
        return null;
    }

    /** A published link post on the site whose content is a paragraph bound to the format source and a list. */
    static String formatAndListPost(PageSite site) {
        return given().header("Host", site.domain())
                .auth()
                .oauth2(new KeycloakTestClient().getAccessToken("alice"))
                .contentType(ContentType.JSON)
                .body(Map.of("title", "Formatted", "status", "publish", "format", "link", "content", FORMAT_AND_LIST))
                .post("/wp-json/wp/v2/posts")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getString("format");
    }

    /** The editor's {@code availableTemplates} for a new draft of {@code type} on the site, as alice. */
    String availableTemplates(PageSite site, String type) {
        long draft = as("alice", site.domain())
                .contentType(ContentType.JSON)
                .body(Map.of("title", "Draft", "status", "draft"))
                .post("/wp-json/wp/v2/" + type + "s")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
        Response editor = as("alice", site.domain()).get("/wp-json/quarkword/v1/editor/" + type + "/" + draft);
        editor.then().statusCode(200);
        return ThemeAppDbTest.json(editor.asString())
                .get("settings")
                .get("availableTemplates")
                .toString();
    }

    /** The {@code name} of each record of a list answer, in order. */
    static List<String> names(Response answer) {
        answer.then().statusCode(200);
        List<String> names = new ArrayList<>();
        for (JsonNode item : ThemeAppDbTest.json(answer.asString())) {
            names.add(item.get("name").asText());
        }
        return names;
    }

    /** How many times {@code part} occurs in {@code text}. */
    static int count(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            count++;
        }
        return count;
    }

    /** The bytes of the converted theme's file {@code path}. */
    static byte[] converted(String path) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(FILES + path)) {
            assertThat(in).as("converted file %s", path).isNotNull();
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
