package org.quarkword.testing.wprenderparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wpscenario.ScenarioDatabase;

/**
 * The WordPress side of the render oracle on the base fixtures: recorded WordPress outputs reproduce, directives stay
 * unprocessed, each case starts from the dump with fresh per-request state, and the probe reports the request.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class WordPressRenderSiteDbTest {

    static final String CASES = "org/quarkword/testing/wprenderparity/site-cases.json";
    static final String RECORDED = "org/quarkword/testing/wprenderparity/site-recorded.json";

    /**
     * The post ids of the run that recorded the query output (a site built through the same WordPress calls, without
     * fixed ids), by fixture ref; the recorded html is compared after each id is mapped to the base fixture's.
     */
    static final Map<String, Long> RECORDED_POST_IDS = Map.ofEntries(
            Map.entry("alpha", 4L),
            Map.entry("bravo", 5L),
            Map.entry("charlie", 6L),
            Map.entry("delta", 7L),
            Map.entry("echo", 8L),
            Map.entry("foxtrot", 9L),
            Map.entry("golf", 10L),
            Map.entry("hotel", 11L),
            Map.entry("india", 12L),
            Map.entry("juliet", 13L),
            Map.entry("mike", 14L),
            Map.entry("classic", 15L),
            Map.entry("kilo", 16L),
            Map.entry("lima", 17L),
            Map.entry("parent", 18L),
            Map.entry("childa", 19L),
            Map.entry("childb", 20L),
            Map.entry("other", 21L));

    static RenderCases cases;
    static JsonNode recorded;
    static ScenarioDatabase database;
    static WordPressRenderSite site;
    static Map<String, RenderResult> results;

    @BeforeAll
    static void start() throws IOException {
        assumeTrue(ScenarioDatabase.runtimeAvailable(), "ASSUMPTION: no container runtime");
        assumeTrue(WordPressRenderSite.phpAvailable(), "ASSUMPTION: no php with mysqli");
        cases = RenderCases.load(CASES);
        try (InputStream in = WordPressRenderSiteDbTest.class.getClassLoader().getResourceAsStream(RECORDED)) {
            recorded = new ObjectMapper().readTree(in);
        }
        database = ScenarioDatabase.start();
        site = WordPressRenderSite.start(cases.fixtures(), cases.theme(), database);
        results = site.renderAll(cases.cases());
    }

    @AfterAll
    static void stop() {
        try {
            if (site != null) {
                site.close();
            }
        } finally {
            if (database != null) {
                database.close();
            }
        }
    }

    static RenderCase find(String id) {
        return cases.cases().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    static String normalized(String id) {
        return session(id).html(results.get(id).html());
    }

    /** The probe's fields: the text of its paragraph split at each pipe. */
    static List<String> probe(String html) {
        String start = "<p class=\"qw-probe\">";
        int at = html.indexOf(start);
        assertThat(at).as("a probe in %s", html).isGreaterThanOrEqualTo(0);
        String text = html.substring(at + start.length(), html.indexOf("</p>", at));
        List<String> fields = new ArrayList<>();
        int from = 0;
        for (int bar = text.indexOf('|'); bar >= 0; bar = text.indexOf('|', from)) {
            fields.add(text.substring(from, bar));
            from = bar + 1;
        }
        fields.add(text.substring(from));
        return fields;
    }

    /**
     * {@code html} with every {@code post-<recorded id>} class token replaced by the base fixture's id of that post.
     */
    static String withBaseIds(String html, RenderFixtures fixtures) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (int at = html.indexOf("post-", from); at >= 0; at = html.indexOf("post-", from)) {
            int end = at + "post-".length();
            while (end < html.length() && Character.isDigit(html.charAt(end))) {
                end++;
            }
            out.append(html, from, at);
            String digits = html.substring(at + "post-".length(), end);
            String ref = digits.isEmpty()
                    ? null
                    : RECORDED_POST_IDS.entrySet().stream()
                            .filter(e -> e.getValue() == Long.parseLong(digits))
                            .map(Map.Entry::getKey)
                            .findFirst()
                            .orElse(null);
            out.append(
                    ref == null
                            ? html.substring(at, end)
                            : "post-" + fixtures.post(ref).id());
            from = end;
        }
        return out.append(html.substring(from)).toString();
    }

    @Test
    void recordedQueryLoopReproduces() {
        JsonNode expected = recorded.get("query-page-one");
        RenderResult r = results.get("query-page-one");
        assertThat(r.mainQuery()).isEqualTo(expected.get("mainQuery").asText());
        assertThat(normalized("query-page-one"))
                .isEqualTo(withBaseIds(expected.get("html").asText(), cases.fixtures()))
                .contains("post-1003 ", "post-1013 ", "post-1012 ", "post-1011 ");
        assertThat(r.styles()).containsExactlyElementsOf(texts(expected.get("styles")));
        assertThat(r.scriptModules()).isEmpty();
        assertThat(r.notices()).isEmpty();
    }

    @Test
    void directivesAreNotProcessed() {
        JsonNode expected = recorded.get("search-button-only");
        RenderResult r = results.get("search-button-only");
        assertThat(r.html())
                .isEqualTo(expected.get("html").asText())
                .contains("aria-expanded=\"false\"", "aria-label=\"Expand search field\"")
                .contains("data-wp-bind--aria-expanded=\"context.isSearchInputVisible\"");
        assertThat(r.styles()).containsExactlyElementsOf(texts(expected.get("styles")));
        assertThat(r.scriptModules()).containsExactlyElementsOf(texts(expected.get("scriptModules")));
        assertThat(r.interactivityState().isObject()).isTrue();
        assertThat(r.interactivityConfig().isObject()).isTrue();
    }

    @Test
    void statePerCase() {
        for (String id : List.of("unique-ids-home", "unique-ids-search")) {
            String html = results.get(id).html();
            assertThat(html)
                    .as(id)
                    .contains("id=\"wp-block-search__input-1\"", "id=\"wp-block-search__input-2\"")
                    .doesNotContain("wp-block-search__input-3");
        }
        assertThat(results.get("unique-ids-search").mainQuery()).isEqualTo("1 1 0");

        // the batch's writes, the navigation fallback and every boot write of every case were rolled back
        assertThat(site.checksums()).isEqualTo(site.dumpChecksums()).hasSizeGreaterThanOrEqualTo(12);

        // a case that writes a post moves the post id counter, which MySQL never rolls back; the next case starts
        // from the dump's counter again
        long dumpPosts = site.dumpCounters().get("wp_posts");
        site.render(find("writes"));
        assertThat(site.counters().get("wp_posts")).isGreaterThan(dumpPosts);
        // the next request reads what the writes case wrote, and finds none of it
        RenderResult after = site.render(find("after-writes"));
        assertThat(site.counters().get("wp_posts")).isEqualTo(dumpPosts);
        assertThat(after.mainQuery()).isEqualTo("0 0 0");
        assertThat(probe(after.html()).subList(0, 3)).containsExactly("0", "", "");
        assertThat(after.html())
                .contains(">" + WordPressRenderSite.SITE_TITLE + "</a>")
                .doesNotContain("Written");
        RenderResult again = site.render(find("unique-ids-home"));
        assertThat(again.html()).isEqualTo(results.get("unique-ids-home").html());
        assertThat(site.checksums()).isEqualTo(site.dumpChecksums());
    }

    /**
     * A case whose request runs DDL (which MySQL commits at once, with the writes before it) fails, and the next case
     * starts from the dump again: a created table is dropped, a dropped or altered table is made again from the dump.
     * The DDL comes from a must-use plugin written into the run's wp-content for this test only.
     */
    @Test
    void aCaseThatRunsDdlIsUndone() throws IOException {
        Path plugin = site.runDir().resolve("wp-content/mu-plugins/qw-test-ddl.php");
        Files.writeString(plugin, """
                <?php
                add_action( 'init', static function () {
                \tglobal $wpdb;
                \t$mode = get_option( 'qw_test_ddl' );
                \tif ( 'create' === $mode ) {
                \t\tupdate_option( 'blogname', 'Before DDL' );
                \t\t$wpdb->query( "CREATE TABLE {$wpdb->prefix}qwtest ( id INT )" );
                \t} elseif ( 'drop' === $mode ) {
                \t\t$wpdb->query( "DROP TABLE {$wpdb->links}" );
                \t} elseif ( 'fatal' === $mode ) {
                \t\t$wpdb->query( "CREATE TABLE {$wpdb->prefix}qwfatal ( id INT )" );
                \t\tthrow new RuntimeException( 'the test case fails here' );
                \t} elseif ( 'alter' === $mode ) {
                \t\t$wpdb->query( "ALTER TABLE {$wpdb->termmeta} ADD COLUMN qw INT" );
                \t}
                }, 99 );
                """);
        try {
            for (String mode : List.of("create", "drop", "alter")) {
                assertThatThrownBy(() -> site.render(ddlCase(mode)))
                        .as(mode)
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("outside its transaction; the dump is restored");
                assertThat(site.checksums()).as(mode).isEqualTo(site.dumpChecksums());
                RenderResult next = site.render(find("after-writes"));
                assertThat(next.html()).as(mode).contains(">" + WordPressRenderSite.SITE_TITLE + "</a>");
            }
            // a php failure stays the error, with its log; the table it left is reported beside it, and removed
            assertThatThrownBy(() -> site.render(ddlCase("fatal")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("render-case.php exited with")
                    .hasMessageContaining("the test case fails here")
                    .satisfies(e -> assertThat(e.getSuppressed())
                            .singleElement()
                            .extracting(Throwable::getMessage)
                            .asString()
                            .contains("[wp_qwfatal]", "the dump is restored"));
            assertThat(site.checksums()).isEqualTo(site.dumpChecksums());
        } finally {
            Files.delete(plugin);
        }
        assertThat(site.render(find("unique-ids-home")).html())
                .isEqualTo(results.get("unique-ids-home").html());
    }

    static RenderCase ddlCase(String mode) {
        return new RenderCase(
                "ddl-" + mode,
                "a request that runs DDL",
                "/",
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Map.<String, JsonNode>of("qw_test_ddl", TextNode.valueOf(mode)),
                "<!-- wp:site-title /-->",
                RenderCase.DO_BLOCKS,
                RenderCase.Writes.NONE);
    }

    @Test
    void probeReportsTheMainQuery() {
        List<String> p = probe(results.get("probe-paged").html());
        // global post, title, context post id, found, max pages, paged, conditionals, query-1-page, date, diff,
        // uniqid, password required
        assertThat(p).hasSize(12);
        assertThat(p.subList(3, 8)).containsExactly("11", "2", "2", "is_home is_paged", "(unset)");
        assertThat(results.get("probe-paged").mainQuery()).isEqualTo("11 2 2");
        assertThat(p.get(10)).hasSize(13);
        assertThat(normalized("probe-paged")).contains("|{uniqid:1}|");
    }

    @Test
    void probeInsideTheLoopSeesEachPost() {
        String html = results.get("probe-loop").html();
        assertThat(html).startsWith("<ul class=\"qw-loop\"><li><p class=\"qw-probe\">");
        List<String> first = probe(html);
        assertThat(first.get(0)).as("global post").isEqualTo(first.get(2));
        // the first page of the home query: ten posts, the sticky one first
        int items = html.split("<li>", -1).length - 1;
        assertThat(items).isEqualTo(10);
        assertThat(first.subList(0, 2)).containsExactly("1003", "Charlie");
    }

    @Test
    void theCaseSettingsReachWordPress() {
        assertThat(probe(results.get("probe-pretty").html()).subList(0, 7))
                .containsExactly("1001", "Alpha", "1001", "1", "0", "0", "is_singular");
        assertThat(probe(results.get("probe-password").html()).get(11)).isEqualTo("0");
        assertThat(probe(results.get("probe-no-password").html()).get(11)).isEqualTo("1");
        assertThat(probe(results.get("probe-private-admin").html()).subList(0, 2))
                .containsExactly("1006", "Private: Foxtrot");
        assertThat(probe(results.get("probe-private-visitor").html()).get(0)).isEqualTo("0");
        assertThat(probe(results.get("probe-query-page").html()).get(7)).isEqualTo("abc");
        RenderResult written = results.get("writes");
        assertThat(probe(written.html()).subList(0, 2)).containsExactly("1500", "Written");
        assertThat(written.html())
                .contains("Written site")
                .contains("Written body links " + site.ids().get("news") + ".");
        assertThat(written.ids()).containsEntry("written", 1500L);
    }

    @Test
    void mailLinksAreCountedForTheComparison() {
        // a bare address is encoded at random, and the at sign always as a reference
        RenderNormalizer.Session bare = session("mail-link-bare");
        assertThat(bare.html(results.get("mail-link-bare").html())).contains("href=\"mailto:ann@example.org\"");
        assertThat(bare.mailtoLinks()).isEqualTo(1);
        assertThat(bare.encodedAtSigns()).isEqualTo(1);
        // a mailto: URL is printed as given
        RenderNormalizer.Session given = session("mail-link-mailto");
        assertThat(given.html(results.get("mail-link-mailto").html())).contains("href=\"mailto:ann@example.org\"");
        assertThat(given.mailtoLinks()).isEqualTo(1);
        assertThat(given.encodedAtSigns()).isEqualTo(0);
    }

    static RenderNormalizer.Session session(String id) {
        RenderResult r = results.get(id);
        return RenderNormalizer.session(cases.fixtures(), find(id), r.ids(), r.renderedAtEpochSecond());
    }

    @Test
    void supportCssAndFooterAreRecorded() {
        RenderResult r = results.get("support-css-flex-group");
        assertThat(r.html()).contains("wp-container-core-group-is-layout-");
        assertThat(r.supportCss())
                .startsWith(".wp-container-core-group-is-layout-")
                .contains("{flex-wrap:nowrap;}");
        assertThat(r.footer()).isEmpty();
        assertThat(r.notices()).isEmpty();
        // a render that stores nothing records empty aspects
        assertThat(results.get("search-button-only").supportCss()).isEmpty();
        assertThat(results.get("search-button-only").footer()).isEmpty();
    }

    @Test
    void fixturePatternsAreRegistered() {
        RenderResult r = results.get("fixture-pattern");
        // php: the pattern's markup rendered as it is registered, its line breaks kept
        assertThat(r.html()).isEqualTo("\n<p class=\"wp-block-paragraph\">\"Hi\" -- :)</p>\n");
        assertThat(r.notices()).isEmpty();
    }

    @Test
    void fixtureMetaKeysAndTheEchoSourceAreRegistered() {
        RenderResult r = results.get("fixture-bindings");
        // php: the echo source writes its v and keeps the saved text without one; the meta source reads a key
        // registered for the post's type and shown in REST (its stored value, an empty one, or the declared default)
        // and keeps the saved text of a key hidden from REST, registered for pages only, not registered, or protected;
        // a key that is not single reads its first value
        assertThat(r.html())
                .isEqualTo("<p class=\"wp-block-paragraph\">New</p>"
                        + "<p class=\"wp-block-paragraph\">Kept</p>"
                        + "<p class=\"wp-block-paragraph\">Pub value</p>"
                        + "<p class=\"wp-block-paragraph\">Saved hidden</p>"
                        + "<p class=\"wp-block-paragraph\">Saved pageonly</p>"
                        + "<p class=\"wp-block-paragraph\"></p>"
                        + "<p class=\"wp-block-paragraph\">Def</p>"
                        + "<p class=\"wp-block-paragraph\">Saved nokey</p>"
                        + "<p class=\"wp-block-paragraph\">Saved prot</p>"
                        + "<p class=\"wp-block-paragraph\">Multi value</p>"
                        + "<p class=\"wp-block-paragraph\">https://e.com/u</p>");
        assertThat(r.notices()).isEmpty();
    }

    @Test
    void idsFollowTheHarnessRanges() {
        Map<String, Long> ids = site.ids();
        assertThat(ids).containsEntry("alice", 501L).containsEntry("uncategorized", 2001L);
        assertThat(ids.get("bob")).isBetween(501L, 600L);
        assertThat(ids.get("news")).isBetween(2001L, 2999L);
        assertThat(ids).containsEntry("alpha", 1001L).containsEntry("photo", 1019L);
        assertThat(ids).containsKey("post-format-aside");
        assertThat(Collections.max(cases.fixtures().fixedIds().values())).isLessThan(2000L);
    }

    @Test
    void aBatchIsBounded() {
        List<RenderCase> tooMany = Collections.nCopies(WordPressRenderSite.MAX_BATCH + 1, find("probe-paged"));
        assertThatThrownBy(() -> site.renderAll(tooMany))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at most " + WordPressRenderSite.MAX_BATCH);
        // a page case counts four: 51 of them are refused before any runs, as are 50 with one other case
        List<RenderCase> pages = pageCopies(51);
        assertThatThrownBy(() -> site.renderAll(pages))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at most " + WordPressRenderSite.MAX_BATCH)
                .hasMessageContaining("not 204");
        List<RenderCase> mixed = new ArrayList<>(pageCopies(50));
        mixed.add(find("probe-paged"));
        assertThatThrownBy(() -> site.renderAll(mixed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not 201");
    }

    /**
     * 50 page cases fill a batch; they take 10 to 18 seconds here, so the batch limit (4 minutes) holds them with more
     * than three times the room on runners 2.5 times slower.
     */
    @Test
    void fiftyPagesFitOneBatch() {
        List<RenderCase> pages = pageCopies(50);
        long started = System.nanoTime();
        Map<String, RenderResult> out = site.renderAll(pages);
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        System.out.println("fifty page cases took " + took.toMillis() + " ms");
        assertThat(out).hasSize(50);
        assertThat(out.values()).allSatisfy(r -> assertThat(r.status()).isEqualTo(200));
        assertThat(took).isLessThan(WordPressRenderSite.BATCH_TIMEOUT);
        assertThat(site.checksums()).isEqualTo(site.dumpChecksums());
    }

    static List<RenderCase> pageCopies(int n) {
        RenderCase front = find("page-front");
        List<RenderCase> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new RenderCase(
                    front.id() + "-" + i,
                    front.title(),
                    front.url(),
                    front.get(),
                    front.cookies(),
                    front.postPassword(),
                    front.asUser(),
                    front.permalinkStructure(),
                    front.options(),
                    front.markup(),
                    front.mode(),
                    front.writes()));
        }
        return out;
    }

    /**
     * A page case runs WordPress's template loader after the main query, with the design non-goals and the feed links
     * removed and every file style printed as a link; the status is the one the request ended with. Expected lines
     * from a recorded run of the default theme through WordPress's own front-end path.
     */
    @Test
    void pageModeRendersTheTemplate() {
        RenderResult notFound = results.get("page-not-found");
        assertThat(notFound.status()).isEqualTo(404);
        assertThat(notFound.html())
                .startsWith("<!DOCTYPE html>\n<html lang=\"en-US\">\n<head>\n")
                .contains("</head>\n\n<body class=\"error404 wp-embed-responsive wp-theme-twentytwentyfive\">\n")
                .contains("\n<a class=\"skip-link screen-reader-text\" id=\"wp-skip-link\""
                        + " href=\"#wp--skip-link--target\">Skip to content</a><div class=\"wp-site-blocks\">"
                        + "<header class=\"wp-block-template-part\">\n")
                .contains("\n<link rel='stylesheet' id='twentytwentyfive-style-css'"
                        + " href='http://example.org/wp-content/themes/twentytwentyfive/style.min.css?ver=1.5'"
                        + " media='all' />\n")
                .doesNotContain("wp-emoji", "EditURI", "name=\"generator\"", "application/rss+xml")
                .doesNotContain("wp-block-template-skip-link-inline-css")
                .endsWith("</body>\n</html>\n");
        assertThat(notFound.mainQuery()).isEqualTo("0 0 0");
        assertThat(notFound.footer()).isEmpty();
        assertThat(notFound.notices()).isEmpty();

        RenderResult front = results.get("page-front");
        assertThat(front.status()).isEqualTo(200);
        assertThat(front.html())
                .startsWith("<!DOCTYPE html>\n")
                .contains("</head>\n\n<body class=\"home blog wp-embed-responsive wp-theme-twentytwentyfive\">\n")
                .contains("\n<a class=\"skip-link screen-reader-text\" id=\"wp-skip-link\""
                        + " href=\"#wp--skip-link--target\">Skip to content</a><div class=\"wp-site-blocks\">"
                        + "<header class=\"wp-block-template-part\">\n")
                .doesNotContain("wp-emoji", "EditURI", "name=\"generator\"", "application/rss+xml");
        // an archive prints the extra feed links in WordPress; the page case removes them with the main ones
        RenderResult category = results.get("page-category");
        assertThat(category.status()).isEqualTo(200);
        assertThat(category.html())
                .contains("</head>\n\n<body class=\"archive category category-news category-"
                        + site.ids().get("news") + " wp-embed-responsive wp-theme-twentytwentyfive\">\n")
                .doesNotContain("wp-emoji", "EditURI", "name=\"generator\"", "application/rss+xml");
        // the modes that render markup answer 200
        assertThat(results.get("search-button-only").status()).isEqualTo(200);

        WordPressRenderSite.GlobalSettingsDump settings = site.globalSettings();
        assertThat(settings.themeHasThemeJson()).isTrue();
        assertThat(settings.settings().get("useRootPaddingAwareAlignments").isBoolean())
                .isTrue();
        assertThat(settings.settings().get("useRootPaddingAwareAlignments").booleanValue())
                .isTrue();
        assertThat(settings.styles().isObject()).isTrue();
        assertThat(site.runDir().resolve("global-settings.json")).isRegularFile();

        try (WordPressRenderSite classic =
                WordPressRenderSite.start(cases.fixtures(), WordPressRenderSite.CLASSIC_THEME, database)) {
            RenderResult page = classic.render(pageCase("classic-front", "/", Optional.empty()));
            assertThat(page.status()).isEqualTo(200);
            assertThat(page.html()).isEmpty();
            WordPressRenderSite.GlobalSettingsDump classicSettings = classic.globalSettings();
            assertThat(classicSettings.themeHasThemeJson()).isFalse();
            assertThat(classicSettings
                            .settings()
                            .get("useRootPaddingAwareAlignments")
                            .isBoolean())
                    .isTrue();
            assertThat(classicSettings
                            .settings()
                            .get("useRootPaddingAwareAlignments")
                            .booleanValue())
                    .isFalse();
        }
    }

    /**
     * The second harness classic theme is accepted, its files are installed as the module ships them, and its page is
     * WordPress's whole classic document: the late styles hoisted into the head (no placeholder left), the font faces,
     * the variation instance of the theme's partial and the block's custom CSS at the end of the head, the fixed
     * markup in the body. Expected lines from the run's recorded classic front page.
     */
    @Test
    void classicHeadThemePrintsItsWholeDocument() throws IOException {
        assertThatThrownBy(() -> WordPressRenderSite.start(cases.fixtures(), "qwclassicother", database))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(WordPressRenderSite.CLASSIC_HEAD_THEME);
        try (WordPressRenderSite classic =
                WordPressRenderSite.start(cases.fixtures(), WordPressRenderSite.CLASSIC_HEAD_THEME, database)) {
            Path folder = classic.runDir().resolve("wp-content/themes/" + WordPressRenderSite.CLASSIC_HEAD_THEME);
            for (String file : WordPressRenderSite.CLASSIC_HEAD_FILES) {
                try (InputStream in = WordPressRenderSite.class.getResourceAsStream(
                        "php/" + WordPressRenderSite.CLASSIC_HEAD_THEME + "/" + file)) {
                    assertThat(in).as(file).isNotNull();
                    assertThat(Files.readAllBytes(folder.resolve(file)))
                            .as(file)
                            .isEqualTo(in.readAllBytes());
                }
            }
            assertThat(classic.globalSettings().themeHasThemeJson()).isTrue();
            RenderResult page = classic.render(pageCase("classic-head-front", "/", Optional.empty()));
            assertThat(page.status()).isEqualTo(200);
            assertThat(page.notices()).isEmpty();
            String h = WordPressRenderSite.HOME;
            assertThat(page.html())
                    .startsWith("<!DOCTYPE html>\n<html lang=\"en-US\">\n<head>\n<meta charset=\"UTF-8\">\n")
                    .contains("<style id=\"global-styles-inline-css\">\n")
                    .contains(
                            "<style class=\"wp-fonts-local\">\n@font-face{font-family:\"Qwch Sans\";font-style:normal;"
                                    + "font-weight:400;font-display:fallback;src:url('" + h
                                    + "/wp-content/themes/qwclassichead/assets/fonts/qwch-sans.woff2')"
                                    + " format('woff2');}\n"
                                    + "</style>\n<style id=\"block-style-variation-styles-inline-css\">\n"
                                    + ":root :where(p.is-style-qwch-note--1){background-color: #fafaf0;}\n")
                    .contains("<style id=\"wp-block-custom-css-inline-css\">\n:root :where(.wp-custom-css-0db28ed7)"
                            + "{color:red}\n/*# sourceURL=wp-block-custom-css-inline-css */\n</style>\n\n</head>\n"
                            + "<body class=\"home blog wp-theme-qwclassichead\">\n\n"
                            + "<p class=\"is-style-qwch-note is-style-qwch-note--1 wp-block-paragraph\">Note</p>\n")
                    .doesNotContain("placeholder", "wp-emoji", "application/rss+xml")
                    .endsWith("</body>\n</html>\n");
        }
    }

    /** A request WordPress answers with a redirect exits before the page: the case fails, naming the status. */
    @Test
    void aRedirectingPageCaseFails() {
        RenderCase redirect =
                pageCase("page-redirect", "/?p=1001", Optional.of("/%year%/%monthnum%/%day%/%postname%/"));
        assertThatThrownBy(() -> site.render(redirect))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("render-case.php exited with")
                .hasMessageContaining("the request exited before its page was rendered, with status 301");
        assertThat(site.checksums()).isEqualTo(site.dumpChecksums());
    }

    static RenderCase pageCase(String id, String url, Optional<String> permalinkStructure) {
        return new RenderCase(
                id,
                "a page",
                url,
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                Optional.empty(),
                permalinkStructure,
                Map.of(),
                "",
                RenderCase.PAGE,
                RenderCase.Writes.NONE);
    }

    static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(v -> out.add(v.asText()));
        return out;
    }
}
