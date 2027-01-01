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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.core.theme.EditorThemeAssets.EditorStyleFile;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.ThemeEditorAssets;

/**
 * The editor style files the block editor gets from the site's active theme, on both databases: WordPress 7.1.3's
 * {@code get_block_editor_theme_styles} as its edit screen printed them for PHP twins of the test themes (the twins'
 * {@code functions.php} making the calls the declarations stand for): each declared file with its text and its theme
 * file URL, the theme's declarations before its parent's, each file looked up in the child first, and nothing without
 * the {@code editor-styles} support. The editor canvas's theme elements and the block style registrations, as the edit
 * screen printed them for the twins: the block library's inline CSS of the declared block styles, the block library's
 * theme sheet for a theme supporting {@code wp-block-styles}, the font faces of the merged settings and of the style
 * variations, each element whole even when a value would close it; the declared styles, then the style partials, with
 * their labels. The host is each test site's own.
 */
class EditorAssetsDbTest {

    /** {@code qwapiq}'s declaration with an editor style sheet, and still without the {@code editor-styles} support. */
    static final String APIQ_WITH_EDITOR_STYLE = "{\"version\":1,\"supports\":[[\"title-tag\"]],"
            + "\"editorStyles\":[\"style.css\"],\"styles\":[{\"handle\":\"qwapiq-style\",\"src\":\"style.css\"}]}\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    EditorAssetsDbTest::themes, EditorAssetsDbTest.class, PageSites.class, Jdbc.class, RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwedclassic");

    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwedclassic", Map.of());
        PageSites.theme(jar, "qwedkid", Map.of());
        PageSites.theme(jar, "qwedkiddir", Map.of());
        PageSites.theme(jar, "qwrest", Map.of());
        PageSites.theme(jar, "qwrestkid", Map.of());
        PageSites.theme(jar, "qwgsclassic", Map.of());
        PageSites.theme(jar, "qwapiq", Map.of("quarkword-theme.json", APIQ_WITH_EDITOR_STYLE));
        PageSites.theme(jar, "qwedhostile", Map.of());
    }

    static final String EDITOR_CSS = "body{color:#123456}\n";

    /** The classic theme's declared {@code editor.css}: its text and its URL. */
    @Test
    void hc38EditorStyleFileWithItsUrl() throws Exception {
        PageSites.Site site = sites().site("qwedclassic");
        assertThat(inRequest(site.id, () -> assets.editorStyles(site.home)))
                .containsExactly(
                        new EditorStyleFile(EDITOR_CSS, site.home + "/wp-content/themes/qwedclassic/editor.css"));
    }

    /**
     * Only a theme supporting {@code editor-styles} gives its files: a classic theme declaring an existing sheet
     * without the support gives none, nor does one declaring neither; a block theme has the support from WordPress.
     */
    @Test
    void hc38EditorStylesNeedTheSupport() throws Exception {
        PageSites.Site unsupported = sites().site("qwapiq");
        assertThat(inRequest(unsupported.id, () -> assets.editorStyles(unsupported.home)))
                .isEmpty();
        PageSites.Site plain = sites().site("qwgsclassic");
        assertThat(inRequest(plain.id, () -> assets.editorStyles(plain.home))).isEmpty();
        PageSites.Site block = sites().site("qwrest");
        assertThat(inRequest(block.id, () -> assets.editorStyles(block.home)))
                .containsExactly(new EditorStyleFile(
                        ".editor-styles-wrapper{color:#111111}\n",
                        block.home + "/wp-content/themes/qwrest/assets/editor.css"));
    }

    /**
     * A child's declarations come before its parent's, and each file is looked up in the child first: the parent's
     * {@code editor.css} is the child's own file, at the child's URL; a block child without the file gets the
     * parent's, at the parent's URL.
     */
    @Test
    void childAndParentFilesInOrder() throws Exception {
        PageSites.Site kid = sites().site("qwedclassic");
        kid.option("stylesheet", TextNode.valueOf("qwedkid"));
        assertThat(inRequest(kid.id, () -> assets.editorStyles(kid.home)))
                .containsExactly(
                        new EditorStyleFile(".kid{color:#00aa00}\n", kid.home + "/wp-content/themes/qwedkid/kid.css"),
                        new EditorStyleFile(
                                "body{color:#654321}\n", kid.home + "/wp-content/themes/qwedkid/editor.css"));
        PageSites.Site restKid = sites().site("qwrest");
        restKid.option("stylesheet", TextNode.valueOf("qwrestkid"));
        assertThat(inRequest(restKid.id, () -> assets.editorStyles(restKid.home)))
                .containsExactly(new EditorStyleFile(
                        ".editor-styles-wrapper{color:#111111}\n",
                        restKid.home + "/wp-content/themes/qwrest/assets/editor.css"));
    }

    /**
     * A parent's declared sheet whose name is a directory of the child: WordPress's path is the child's, which is no
     * file, so the sheet is left out rather than taken from the parent.
     */
    @Test
    void aChildDirectoryNamedLikeTheParentsSheetHidesIt() throws Exception {
        PageSites.Site kid = sites().site("qwedclassic");
        kid.option("stylesheet", TextNode.valueOf("qwedkiddir"));
        assertThat(inRequest(kid.id, () -> assets.editorStyles(kid.home))).isEmpty();
    }

    /** Each site reads its own active theme; outside a site the default theme answers; the bean is the module's. */
    @Test
    void eachSiteReadsItsOwnTheme() throws Exception {
        PageSites.Site classic = sites().site("qwedclassic");
        PageSites.Site plain = sites().site("qwgsclassic");
        assertThat(inRequest(plain.id, () -> assets.editorStyles(plain.home))).isEmpty();
        assertThat(inRequest(classic.id, () -> assets.editorStyles(classic.home)))
                .hasSize(1);
        assertThat(assets.editorStyles("http://example.org"))
                .containsExactly(
                        new EditorStyleFile(EDITOR_CSS, "http://example.org/wp-content/themes/qwedclassic/editor.css"));
        assertThat(Arc.container().instance(EditorThemeAssets.class).getBean().getBeanClass())
                .isEqualTo(ThemeEditorAssets.class);
    }

    /** {@code qwrest}'s inline block style CSS: the one element of its canvas (its variation family has no faces). */
    static final String REST_IFRAME = "<style id=\"wp-block-library-inline-css\">\n"
            + ".is-style-qwrest-check{list-style:square}\n/*# sourceURL=wp-block-library-inline-css */\n</style>\n";

    /**
     * The canvas's theme elements in WordPress's relative order: on {@code qwrest} and its child the inline CSS of the
     * declared block style; on {@code qwedclassic} (supporting {@code wp-block-styles}) the link to the block library's
     * theme sheet alone; on {@code qwapiq} (neither block styles nor the support) nothing; on {@code qwedhostile} the
     * inline element, the theme sheet's link, then the two font elements.
     */
    @Test
    void hc43ThemeElementsInOrder() throws Exception {
        PageSites.Site rest = sites().site("qwrest");
        assertThat(inRequest(rest.id, () -> assets.iframeStyles(rest.home))).isEqualTo(REST_IFRAME);
        PageSites.Site kid = sites().site("qwrest");
        kid.option("stylesheet", TextNode.valueOf("qwrestkid"));
        assertThat(inRequest(kid.id, () -> assets.iframeStyles(kid.home))).isEqualTo(REST_IFRAME);
        PageSites.Site classic = sites().site("qwedclassic");
        assertThat(inRequest(classic.id, () -> assets.iframeStyles(classic.home)))
                .isEqualTo("<link rel='stylesheet' id='wp-block-library-theme-css' href='" + classic.home
                        + "/wp-includes/css/dist/block-library/theme.min.css?ver=7.1.3' media='all' />\n");
        PageSites.Site plain = sites().site("qwapiq");
        assertThat(inRequest(plain.id, () -> assets.iframeStyles(plain.home))).isEmpty();
        PageSites.Site hostile = sites().site("qwedhostile");
        String html = inRequest(hostile.id, () -> assets.iframeStyles(hostile.home));
        assertThat(html)
                .startsWith("<style id=\"wp-block-library-inline-css\">")
                .contains("</style>\n<link rel='stylesheet' id='wp-block-library-theme-css' href='" + hostile.home
                        + "/wp-includes/css/dist/block-library/theme.min.css?ver=7.1.3' media='all' />\n"
                        + "<style class=\"wp-fonts-local\">\n@font-face{font-family:\"Qw Bold\";");
    }

    /**
     * The second font element holds the faces of the theme's style variations, after the merged settings' element:
     * {@code qwedhostile}'s "Night" family, its source's tags stripped.
     */
    @Test
    void hb24VariationFontsElement() throws Exception {
        PageSites.Site hostile = sites().site("qwedhostile");
        String html = inRequest(hostile.id, () -> assets.iframeStyles(hostile.home));
        assertThat(html)
                .endsWith("</style>\n<style class=\"wp-fonts-local\">\n@font-face{font-family:\"Qw Night\";"
                        + "font-style:normal;font-weight:400;font-display:fallback;src:url('" + hostile.home
                        + "/wp-content/themes/qwedhostile/assets/fonts/nx.woff2') format('woff2');}\n</style>\n");
    }

    /**
     * The registrations of {@code wp.blocks.registerBlockStyle} in the registry's order with their labels: the declared
     * style, then the two style partials (the card's and the band's, for {@code core/group}); the child has its
     * parent's; a classic theme without block styles none.
     */
    @Test
    void hb41RegistrationsWithLabels() throws Exception {
        String rest = "[core/list {\"name\":\"qwrest-check\",\"label\":\"Check\"},"
                + " core/group {\"name\":\"card\",\"label\":\"Card\"},"
                + " core/group {\"name\":\"band\",\"label\":\"Band\"}]";
        PageSites.Site parent = sites().site("qwrest");
        assertThat(inRequest(parent.id, () -> lines(assets.declaredBlockStyles())))
                .isEqualTo(rest);
        PageSites.Site kid = sites().site("qwrest");
        kid.option("stylesheet", TextNode.valueOf("qwrestkid"));
        assertThat(inRequest(kid.id, () -> lines(assets.declaredBlockStyles()))).isEqualTo(rest);
        PageSites.Site classic = sites().site("qwedclassic");
        assertThat(inRequest(classic.id, () -> assets.declaredBlockStyles())).isEmpty();
    }

    /**
     * Hostile values stay inside their elements, as the edit screen printed them: the declared block style's CSS
     * closing its element is written with CSS escapes ({@code </STYLE} as {@code \3c\2fSTYLE}, its case kept), the
     * font sources' tags are stripped, so three {@code <style} elements have three closing tags; the hostile label is a
     * JSON string of its registration, never markup. Within its bound.
     */
    @Test
    void hostileFontAndBlockStyleStayInsideTheirElements() throws Exception {
        PageSites.Site hostile = sites().site("qwedhostile");
        String home = hostile.home;
        String html = assertTimeoutPreemptively(
                Duration.ofSeconds(HOSTILE_BOUND_SECONDS),
                () -> inRequest(hostile.id, () -> assets.iframeStyles(home)));
        assertThat(html)
                .isEqualTo("<style id=\"wp-block-library-inline-css\">\n.is-style-qwedhostile-ok{list-style:circle}\n"
                        + ".is-style-qwedhostile-bad{x:1}\\3c\\2fSTYLE><script>alert(4)</script>\n"
                        + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n"
                        + "<link rel='stylesheet' id='wp-block-library-theme-css' href='" + home
                        + "/wp-includes/css/dist/block-library/theme.min.css?ver=7.1.3' media='all' />\n"
                        + "<style class=\"wp-fonts-local\">\n"
                        + "@font-face{font-family:\"Qw Bold\";font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('" + home
                        + "/wp-content/themes/qwedhostile/assets/fonts/b.woff2') format('woff2');}\n"
                        + "@font-face{font-family:\"Qw Bold\";font-style:normal;font-weight:700;font-display:fallback;"
                        + "src:url('" + home
                        + "/wp-content/themes/qwedhostile/assets/fonts/ok.woff2') format('woff2');}\n"
                        + "</style>\n"
                        + "<style class=\"wp-fonts-local\">\n"
                        + "@font-face{font-family:\"Qw Night\";font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('" + home
                        + "/wp-content/themes/qwedhostile/assets/fonts/nx.woff2') format('woff2');}\n"
                        + "</style>\n");
        assertThat(count(html, "<style")).isEqualTo(3);
        assertThat(count(html.toLowerCase(Locale.ROOT), "</style")).isEqualTo(3);
        assertThat(inRequest(hostile.id, () -> lines(assets.declaredBlockStyles())))
                .isEqualTo("[core/list {\"name\":\"qwedhostile-ok\",\"label\":\"Ok\"},"
                        + " core/quote {\"name\":\"qwedhostile-bad\",\"label\":\"Bad </script><b>\"}]");
        assertThat(inRequest(
                        hostile.id,
                        () -> assets.declaredBlockStyles()
                                .get(1)
                                .style()
                                .get("label")
                                .isTextual()))
                .isTrue();
    }

    /** The bound of the hostile reads: at least 8 times the time measured on the development host, whole seconds. */
    static final long HOSTILE_BOUND_SECONDS = 8;

    private static String lines(List<EditorThemeAssets.BlockStyleRegistration> registrations) {
        return registrations.stream()
                .map(registration -> registration.block() + " " + registration.style())
                .toList()
                .toString();
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            count++;
        }
        return count;
    }

    // ---- helpers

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
    EditorThemeAssets assets;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
