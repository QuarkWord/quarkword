package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.ThemeBlockStyles;

/**
 * A theme's declared block styles, on both databases: registered for the site whose active theme (or its parent)
 * declares them, and their inline CSS added to the block type's own style handle, printed in the head exactly when a
 * block of the type renders, whatever its style class, once. WordPress 7.1.3 printed these heads with PHP twins of the
 * test themes registering the same styles: {@code qwpatterns} (a block theme) and {@code qwapiq} (a classic theme;
 * here with the same styles added to its declaration), {@code qwcanvas} registering none.
 *
 * <p>Each expected head is WordPress's for the same theme files, rows and request with every stylesheet linked (an
 * inline budget of 0, as the application is configured here). On the block themes its {@code global-styles} element
 * is written as its digest line, in WordPress's head and in the head printed here alike; the classic theme's
 * comparisons end before that element, which is not printed there yet. The host and the post's date are this test's
 * own.
 */
class ThemeBlockStylesDbTest {

    static final String CSS = "ul.is-style-qwp-check { list-style-type: square; }\n"
            + "ul.is-style-qwp-check li { padding-inline-start: 2px; }";

    /** {@code qwapiq}'s declaration with the block styles of {@code qwpatterns}. */
    static final String APIQ_WITH_STYLES = "{\"version\":1,\"supports\":[[\"title-tag\"],[\"post-thumbnails\"],"
            + "[\"custom-logo\",{\"height\":60,\"width\":200,\"unlink-homepage-logo\":true}],[\"custom-header\","
            + "{\"default-image\":\"%s/assets/header.png\",\"width\":1200,\"height\":300}],[\"html5\",[\"search-form\","
            + "\"comment-form\",\"comment-list\",\"gallery\",\"caption\",\"style\",\"script\","
            + "\"navigation-widgets\"]]],"
            + "\"styles\":[{\"handle\":\"qwapiq-style\",\"src\":\"style.css\"}],"
            + "\"blockStyles\":[{\"block\":\"core/list\","
            + "\"name\":\"qwp-check\",\"label\":\"Check\",\"inlineStyle\":\"ul.is-style-qwp-check { list-style-type:"
            + " square; }\\nul.is-style-qwp-check li { padding-inline-start: 2px; }\"},{\"block\":\"core/list\","
            + "\"name\":\"qwp-plain\",\"label\":\"Plain\"}]}\n";

    /**
     * {@code qwpatternskid}'s declaration with block styles of its own: one its parent declares too, with other CSS,
     * and
     * one of its own.
     */
    static final String KID = "{\"version\":1,\"patternCategories\":[{\"name\":\"qwpk_extra\",\"label\":\"Kid"
            + " extras\"}],\"blockStyles\":[{\"block\":\"core/list\",\"name\":\"qwp-check\",\"label\":\"Kid Check\","
            + "\"inlineStyle\":\"ul.kid-check { color: red; }\"},{\"block\":\"core/list\",\"name\":\"qwpk-x\","
            + "\"label\":\"Kid X\",\"inlineStyle\":\"ul.qwpk-x { margin: 0; }\"}]}\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    ThemeBlockStylesDbTest::themes,
                    ThemeBlockStylesDbTest.class,
                    GlobalStylesDigests.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwpatterns")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwpatterns", Map.of());
        PageSites.theme(jar, "qwpatternskid", Map.of("quarkword-theme.json", KID));
        PageSites.theme(jar, "qwcanvas", Map.of());
        PageSites.theme(jar, "qwapiq", Map.of("quarkword-theme.json", APIQ_WITH_STYLES));
    }

    // ---- the printed lines, as WordPress printed them

    static final String BLOCK_THEME_START = "\t<meta charset=\"UTF-8\" />\n"
            + "\t<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n"
            + "<meta name='robots' content='max-image-preview:large' />\n"
            + "<title>Test &#8211; Just another test site</title>\n"
            + "<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
            + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
            + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n"
            + "</style>\n";

    static final String LIST_CSS = "<style id=\"wp-block-list-inline-css\">\n"
            + "ul.is-style-qwp-check { list-style-type: square; }\n"
            + "ul.is-style-qwp-check li { padding-inline-start: 2px; }\n"
            + "/*# sourceURL=wp-block-list-inline-css */\n"
            + "</style>\n";

    static String link(String h, String handle, String path) {
        return "<link rel='stylesheet' id='" + handle + "-css' href='" + h + path + "' media='all' />\n";
    }

    static String block(String h, String name) {
        return link(h, "wp-block-" + name, "/wp-includes/blocks/" + name + "/style.min.css?ver=7.1.3");
    }

    static String library(String h) {
        return link(h, "wp-block-library", "/wp-includes/css/dist/block-library/common.min.css?ver=7.1.3");
    }

    static String classicThemeStyles(String h) {
        return link(h, "classic-theme-styles", "/wp-includes/css/classic-themes.min.css?ver=7.1.3");
    }

    static String skipLink(String h) {
        return link(h, "wp-block-template-skip-link", "/wp-includes/css/wp-block-template-skip-link.min.css?ver=7.1.3");
    }

    static String api(String h) {
        return "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" />";
    }

    /**
     * The head of a {@code qwpatterns} page whose blocks queued {@code blocks}: a block theme without a
     * {@code theme.json}, so the classic theme styles follow the block library.
     */
    static String patternsHead(String h, String blocks) {
        return patternsHead(h, blocks, "");
    }

    /** As {@link #patternsHead(String, String)}, with the stored block-support styles {@code supports}. */
    static String patternsHead(String h, String blocks, String supports) {
        return BLOCK_THEME_START
                + blocks
                + library(h)
                + classicThemeStyles(h)
                + GlobalStylesDigests.CORE
                + supports
                + skipLink(h)
                + api(h);
    }

    static final String GROUP_SUPPORTS = "<style id=\"core-block-supports-inline-css\">\n"
            + ".wp-container-core-group-is-layout-c1359bfd > :where(:not(.alignleft):not(.alignright)"
            + ":not(.alignfull)){max-width:500px;margin-left:auto !important;margin-right:auto !important;}"
            + ".wp-container-core-group-is-layout-c1359bfd > .alignwide{max-width:500px;}"
            + ".wp-container-core-group-is-layout-c1359bfd .alignfull{max-width:none;}\n"
            + "/*# sourceURL=core-block-supports-inline-css */\n"
            + "</style>\n";

    static String list(String className) {
        return "<!-- wp:list {\"className\":\"" + className + "\"} --><ul class=\"wp-block-list " + className
                + "\"><!-- wp:list-item --><li>a</li><!-- /wp:list-item --></ul><!-- /wp:list -->";
    }

    static String listHtml(String className) {
        return "<ul class=\"wp-block-list " + className + "\"><li>a</li></ul>";
    }

    // ---- the tests

    @Test
    void registeredAndPrinted() throws Exception {
        // a block theme: the file index (a paragraph), then a saved index with lists
        PageSites.Site none = sites().site("qwpatterns");
        String h = none.home;
        assertThat(head(none.get("/", ""))).isEqualTo(patternsHead(h, block(h, "paragraph")));

        PageSites.Site checked = sites().site("qwpatterns");
        checked.template("qwpatterns", "index", list("is-style-qwp-check"));
        RawHttp.Answer page = checked.get("/", "");
        assertThat(head(page)).isEqualTo(patternsHead(checked.home, block(checked.home, "list") + LIST_CSS));
        assertThat(page.text()).contains("<div class=\"wp-site-blocks\">" + listHtml("is-style-qwp-check") + "</div>");

        // two lists of the style and one of the style without CSS: the CSS once
        PageSites.Site twice = sites().site("qwpatterns");
        twice.template(
                "qwpatterns",
                "index",
                list("is-style-qwp-check") + "\n" + list("is-style-qwp-plain") + "\n" + list("is-style-qwp-check"));
        assertThat(head(twice.get("/", ""))).isEqualTo(patternsHead(twice.home, block(twice.home, "list") + LIST_CSS));

        // with a constrained group: the classic theme styles before the stored block-support styles
        PageSites.Site grouped = sites().site("qwpatterns");
        grouped.template(
                "qwpatterns",
                "index",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"500px\"}} --><div"
                        + " class=\"wp-block-group\"><!-- wp:paragraph --><p>in</p><!-- /wp:paragraph --></div>"
                        + "<!-- /wp:group -->" + list("is-style-qwp-check"));
        String g = grouped.home;
        assertThat(head(grouped.get("/", "")))
                .isEqualTo(patternsHead(
                        g, block(g, "paragraph") + block(g, "group") + block(g, "list") + LIST_CSS, GROUP_SUPPORTS));

        // a list of a style nobody registered: its class as saved, and the CSS, since a list rendered
        PageSites.Site other = sites().site("qwpatterns");
        other.template("qwpatterns", "index", list("is-style-qwp-other"));
        RawHttp.Answer otherPage = other.get("/", "");
        assertThat(head(otherPage)).isEqualTo(patternsHead(other.home, block(other.home, "list") + LIST_CSS));
        assertThat(otherPage.text()).contains(listHtml("is-style-qwp-other"));

        // a classic theme: the CSS on the list's handle among the content's styles, after the block library
        PageSites.Site classic = sites().site("qwapiq");
        String c = classic.home;
        assertThat(classicStyles(classic.get("/2026/01/05/first-post/", "")))
                .isEqualTo(library(c) + "\n" + block(c, "heading") + block(c, "image") + block(c, "paragraph")
                        + block(c, "group") + "\n" + classicThemeStyles(c));
        for (String className : List.of("is-style-qwp-check", "is-style-qwp-other")) {
            PageSites.Site listed = sites().site("qwapiq");
            listed.post("listed", "Listed", list(className));
            RawHttp.Answer single = listed.get("/2026/01/05/listed/", "");
            String l = listed.home;
            assertThat(classicStyles(single))
                    .as(className)
                    .isEqualTo(library(l) + "\n" + block(l, "list") + LIST_CSS + "\n" + classicThemeStyles(l));
            assertThat(single.text()).contains("<h1>Listed</h1>\n\n" + listHtml(className) + "\n</article>");
        }
    }

    /** Another site's theme registers none: the class as saved, no CSS (the list's own stylesheet only). */
    @Test
    void anotherThemesSiteAddsNoCss() throws Exception {
        PageSites.Site canvas = sites().site("qwcanvas");
        canvas.template("qwcanvas", "index", list("is-style-qwp-check"));
        String h = canvas.home;
        RawHttp.Answer page = canvas.get("/", "");
        assertThat(head(page))
                .isEqualTo(BLOCK_THEME_START
                        + block(h, "list")
                        + library(h)
                        + GlobalStylesDigests.CORE
                        + skipLink(h)
                        + link(h, "qwcanvas-style", "/wp-content/themes/qwcanvas/style.css?ver=1.0")
                        + link(h, "qwcanvas-urls", "/wp-content/themes/qwcanvas/css/urls.css?ver=1.0")
                        + api(h));
        assertThat(page.text()).contains("<div class=\"wp-site-blocks\">" + listHtml("is-style-qwp-check") + "</div>");
    }

    /** What the registry answers for the theme, its child and another theme. */
    @Test
    void registryPerActiveTheme() throws Exception {
        SiteId parent = sites().site("qwpatterns").id;
        PageSites.Site kid = sites().site("qwpatterns");
        kid.option("stylesheet", TextNode.valueOf("qwpatternskid"));
        SiteId canvas = sites().site("qwcanvas").id;
        for (SiteId site : List.of(parent, kid.id)) {
            assertThat(inRequest(site, () -> blockStyles.has("core/list", "qwp-check")))
                    .isTrue();
            assertThat(inRequest(site, () -> blockStyles.has("core/list", "qwp-plain")))
                    .isTrue();
            assertThat(inRequest(site, () -> blockStyles.has("core/list", "qwp-other")))
                    .isFalse();
            assertThat(inRequest(site, () -> blockStyles.has("core/quote", "qwp-check")))
                    .isFalse();
            assertThat(inRequest(site, () -> blockStyles.inlineStyles("core/quote")))
                    .isEmpty();
        }
        assertThat(inRequest(parent, () -> blockStyles.inlineStyles("core/list")))
                .containsExactly(CSS);
        assertThat(inRequest(parent, () -> blockStyles.has("core/list", "qwpk-x")))
                .isFalse();
        // the child's declaration comes first; the parent's style of the same name replaces the child's in its place
        assertThat(inRequest(kid.id, () -> blockStyles.has("core/list", "qwpk-x")))
                .isTrue();
        assertThat(inRequest(kid.id, () -> blockStyles.inlineStyles("core/list")))
                .containsExactly(CSS, "ul.qwpk-x { margin: 0; }");
        assertThat(inRequest(canvas, () -> blockStyles.has("core/list", "qwp-check")))
                .isFalse();
        assertThat(inRequest(canvas, () -> blockStyles.inlineStyles("core/list")))
                .isEmpty();
        // every declared style's CSS by block type, as the block library additions read it
        assertThat(inRequest(kid.id, () -> themeBlockStyles.inlineStylesByBlock()))
                .isEqualTo(Map.of("core/list", List.of(CSS, "ul.qwpk-x { margin: 0; }")));
        assertThat(inRequest(canvas, () -> themeBlockStyles.inlineStylesByBlock()))
                .isEmpty();
        // a block type's own block.json styles are never in the registry
        for (SiteId site : List.of(parent, kid.id, canvas)) {
            assertThat(inRequest(site, () -> blockStyles.has("core/quote", "plain")))
                    .isFalse();
            assertThat(inRequest(site, () -> blockStyles.has("core/button", "outline")))
                    .isFalse();
            assertThat(inRequest(site, () -> blockStyles.has("core/image", "rounded")))
                    .isFalse();
        }
        // outside any site: the default theme's
        assertThat(blockStyles.has("core/list", "qwp-check")).isTrue();
        assertThat(blockStyles.has("core/button", "outline")).isFalse();
    }

    /** Two sites, one on the theme with block styles and one on a theme without, asked in turn from two threads. */
    @Test
    void eachSiteGetsItsThemesBlockStyles() throws Exception {
        PageSites.Site styled = sites().site("qwpatterns");
        styled.template("qwpatterns", "index", list("is-style-qwp-check"));
        PageSites.Site plain = sites().site("qwcanvas");
        plain.template("qwcanvas", "index", list("is-style-qwp-check"));
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(120), () -> {
                List<Future<?>> runs = new ArrayList<>();
                for (int thread = 0; thread < 2; thread++) {
                    int first = thread;
                    runs.add(threads.submit(() -> {
                        for (int i = 0; i < 100; i++) {
                            boolean mine = (i + first) % 2 == 0;
                            PageSites.Site site = mine ? styled : plain;
                            RawHttp.Answer page = site.get("/", "");
                            assertThat(page.status()).isEqualTo(200);
                            assertThat(head(page).contains(LIST_CSS)).isEqualTo(mine);
                            assertThat(page.text()).contains(listHtml("is-style-qwp-check"));
                        }
                        return null;
                    }));
                }
                for (Future<?> run : runs) {
                    run.get();
                }
            });
        } finally {
            threads.shutdownNow();
        }
    }

    // ---- helpers

    /**
     * The head: after {@code <head>} and its line feed, up to {@code </head>}, its {@code global-styles} element
     * written as its digest line.
     */
    static String head(RawHttp.Answer answer) {
        assertThat(answer.status()).isEqualTo(200);
        return GlobalStylesDigests.digested(PageSites.head(answer, "<head>\n"));
    }

    /** A classic page's styles from the block library's link through the classic theme styles' link. */
    static String classicStyles(RawHttp.Answer answer) {
        String head = head(answer);
        int start = head.indexOf("<link rel='stylesheet' id='wp-block-library-css'");
        String last = "id='classic-theme-styles-css'";
        int end = head.indexOf("\n", head.indexOf(last)) + 1;
        if (start < 0 || head.indexOf(last) < 0) {
            throw new AssertionError("no block library or classic theme styles in " + head);
        }
        return head.substring(start, end);
    }

    private <T> T inRequest(SiteId site, Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(scope.call(site, work));
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    RegisteredBlockStyles blockStyles;

    @Inject
    ThemeBlockStyles themeBlockStyles;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
