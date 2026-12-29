package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wporacle.StyleElementDigest;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.ThemeBlockStyles;
import org.quarkword.theme.runtime.styles.BlockLibraryStyles;

/**
 * The inline CSS of a theme's declared block styles on every kind of page, on both databases, where WordPress 7.1
 * adds it: to the block type's generated style handle when that handle is registered ({@code wp-block-paragraph} for
 * {@code core/paragraph}, printed with the paragraph's stylesheet only where a paragraph renders), else to
 * {@code wp-block-library}, printed on every page whatever renders: in its {@code wp-block-library-inline-css} element
 * on a block canvas and in the head of a block theme's Qute page, in the library's extra element on a classic theme's
 * page, with or without a {@code theme.json}. A block type's own style handle (here {@code qw-boxed-css}, registered)
 * is not its generated handle ({@code qw-boxed-style}, registered by nobody): its styles go to the block library.
 *
 * <p>The themes are QuarkWord's own: {@code qwvarblock} (a block theme declaring {@code qw-boxy} for {@code qw/box},
 * {@code qw-boxed-x} for {@code qw/boxed} and {@code qw-inline} for {@code core/paragraph}, each with inline CSS; its
 * Qute page template renders two groups), {@code qwvarclassic} (a classic Qute theme with a {@code theme.json} and the
 * same block styles), {@code qwvarclassicbare} ({@code qwvarclassic} without its {@code theme.json}) and
 * {@code qwvarother} ({@code qwvarblock} declaring only {@code qw-other} for {@code qw/box}). Each expectation is
 * WordPress 7.1.3's page for the PHP twins of these themes (registering the same block types, handles and block
 * styles), the same post content and the same request, with every stylesheet linked (an inline budget of 0, as the
 * application is configured here) and no site icon; the {@code global-styles} and variation elements are written as
 * their digest lines and the font faces' element is left out, on both sides. The host and the posts' ids are this
 * test's own.
 */
class BlockLibraryStylesDbTest {

    static final String SINGLE = "/2026/01/05/styled/";

    /** The post rendering a {@code qw/box}, a {@code qw/boxed} and a paragraph, each with its declared style. */
    static final String BOXES = "<!-- wp:qw/box {\"className\":\"is-style-qw-boxy\"} /-->\n\n"
            + "<!-- wp:qw/boxed {\"className\":\"is-style-qw-boxed-x\"} /-->\n\n"
            + "<!-- wp:paragraph {\"className\":\"is-style-qw-inline\"} -->\n"
            + "<p class=\"is-style-qw-inline\">Inline</p>\n<!-- /wp:paragraph -->";

    /** {@code qwvarblock}'s declared block styles whose generated handle nobody registers, in the block library. */
    static final String LIBRARY_CSS = "<style id=\"wp-block-library-inline-css\">\n"
            + ".is-style-qw-boxy{outline:1px solid red}\n"
            + ".is-style-qw-boxed-x{outline:2px solid blue}\n"
            + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n";

    /** The same styles in the classic hoist's extra element. */
    static final String EXTRA_CSS = "<style id=\"wp-block-library-inline-css-extra\">\n"
            + ".is-style-qw-boxy{outline:1px solid red}\n"
            + ".is-style-qw-boxed-x{outline:2px solid blue}\n"
            + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n";

    /** {@code qwvarother}'s one declared block style, in the block library. */
    static final String OTHER_CSS = "<style id=\"wp-block-library-inline-css\">\n"
            + ".is-style-qw-other{outline:3px dotted green}\n"
            + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n";

    /** The paragraph's declared style, on the paragraph's own handle. */
    static final String PARAGRAPH_CSS = "<style id=\"wp-block-paragraph-inline-css\">\n"
            + ".is-style-qw-inline{color:teal}\n"
            + "/*# sourceURL=wp-block-paragraph-inline-css */\n</style>\n";

    /** One paragraph without a style. */
    static final String PLAIN = "<!-- wp:paragraph -->\n<p>Plain</p>\n<!-- /wp:paragraph -->";

    /** WordPress's {@code global-styles} element on every page of the themes with {@code qwvarblock}'s theme.json. */
    static final String GLOBAL = "<!-- global-styles-inline-css 12631 "
            + "68f237a1f55488bea752d5076e23b30b1f95cb45e1aca45898390d7c6e74f0c3 -->\n";

    /** WordPress's {@code global-styles} element on {@code qwvarclassicbare}'s single post. */
    static final String BARE_GLOBAL = GlobalStylesDigests.CLASSIC;

    /** The header part's panel instance of {@code qwvarblock} and {@code qwvarother}, as its digest line. */
    static final String PANEL = "<!-- block-style-variation-styles-inline-css 1211 "
            + "22a5756d8d21bb2d72ab62e674714010b32b691094c30deccfac7604f0fb3784 -->\n";

    /** The Qute page's variation element among the footer's late styles, as its digest line. */
    static final String PAGE_VARIATIONS = "<!-- block-style-variation-styles-inline-css 2438 "
            + "e11440e1cb19c1fcb957205b643a4406468065467ed39cac56ee0b5299ca2b46 -->\n";

    /** {@code qwvarother}: {@code qwvarblock} declaring one other block style. */
    static final String OTHER_STYLE = "/*\nTheme Name: QW Var Other\nText Domain: qwvarother\nVersion: 1.0\n*/\n";

    static final String OTHER_DECLARATION = "{\"version\":1,\"blockStyles\":[{\"block\":\"qw/box\",\"name\":"
            + "\"qw-other\",\"label\":\"Other\",\"inlineStyle\":\".is-style-qw-other{outline:3px dotted green}\"}]}\n";

    /** {@code qwvarclassicbare}: {@code qwvarclassic} without its theme.json, its style under its own handle. */
    static final String BARE_STYLE =
            "/*\nTheme Name: QW Var Classic Bare\nText Domain: qwvarclassicbare\nVersion: 1.0\n*/\n"
                    + "body { margin: 0; }\n";

    static final String BARE_DECLARATION = "{\"version\":1,\"supports\":[[\"title-tag\"],[\"wp-block-styles\"]],"
            + "\"styles\":[{\"handle\":\"qwvarclassicbare-style\",\"src\":\"style.css\",\"path\":true}],"
            + "\"blockStyles\":[{\"block\":\"qw/box\",\"name\":\"qw-boxy\",\"label\":\"Boxy\",\"inlineStyle\":"
            + "\".is-style-qw-boxy{outline:1px solid red}\"},{\"block\":\"qw/boxed\",\"name\":\"qw-boxed-x\","
            + "\"label\":\"Boxed X\",\"inlineStyle\":\".is-style-qw-boxed-x{outline:2px solid blue}\"},{\"block\":"
            + "\"core/paragraph\",\"name\":\"qw-inline\",\"label\":\"Inline\",\"inlineStyle\":"
            + "\".is-style-qw-inline{color:teal}\"}]}\n";

    /** A declared style's inline CSS that tries to end its element and open a script. */
    static final String HOSTILE_CSS = ".is-style-qw-boxy{x:1}</style><script>alert(1)</script><STYLE>y";

    /** The same CSS as WordPress prints it: the element's end tag written as a CSS escape, the rest as given. */
    static final String HOSTILE_PRINTED = ".is-style-qw-boxy{x:1}\\3c\\2fstyle><script>alert(1)</script><STYLE>y\n";

    /** {@code qwvarblockbad}: {@code qwvarblock} whose {@code qw-boxy} holds {@link #HOSTILE_CSS}. */
    static final String BLOCK_BAD_STYLE =
            "/*\nTheme Name: QW Var Block Bad\nText Domain: qwvarblockbad\nVersion: 1.0\n*/\n";

    static final String BLOCK_BAD_DECLARATION = "{\"version\":1,\"blockStyles\":[" + hostileBox()
            + ",{\"block\":\"qw/boxed\",\"name\":\"qw-boxed-x\",\"label\":\"Boxed X\",\"inlineStyle\":"
            + "\".is-style-qw-boxed-x{outline:2px solid blue}\"},{\"block\":\"core/paragraph\",\"name\":\"qw-inline\","
            + "\"label\":\"Inline\",\"inlineStyle\":\".is-style-qw-inline{color:teal}\"}]}\n";

    /** {@code qwvarclassicbad}: {@code qwvarclassic} whose {@code qw-boxy} holds {@link #HOSTILE_CSS}. */
    static final String CLASSIC_BAD_STYLE =
            "/*\nTheme Name: QW Var Classic Bad\nText Domain: qwvarclassicbad\nVersion: 1.0\n*/\n"
                    + "body { margin: 0; }\n";

    static final String CLASSIC_BAD_DECLARATION = "{\"version\":1,\"supports\":[[\"title-tag\"],[\"wp-block-styles\"]],"
            + "\"styles\":[{\"handle\":\"qwvarclassicbad-style\",\"src\":\"style.css\",\"path\":true}],"
            + "\"blockStyles\":[" + hostileBox() + ",{\"block\":\"qw/boxed\",\"name\":\"qw-boxed-x\","
            + "\"label\":\"Boxed X\",\"inlineStyle\":\".is-style-qw-boxed-x{outline:2px solid blue}\"},{\"block\":"
            + "\"core/paragraph\",\"name\":\"qw-inline\",\"label\":\"Inline\",\"inlineStyle\":"
            + "\".is-style-qw-inline{color:teal}\"}]}\n";

    /** {@code qwvardup}: {@code qwvarblock} with a style partial named as its declared {@code qw-inline}. */
    static final String DUP_STYLE = "/*\nTheme Name: QW Var Dup\nText Domain: qwvardup\nVersion: 1.0\n*/\n";

    static final String DUP_PARTIAL = "{\n\t\"version\": 3,\n\t\"title\": \"Dup\",\n\t\"slug\": \"qw-inline\",\n"
            + "\t\"blockTypes\": [ \"core/paragraph\" ],\n"
            + "\t\"styles\": { \"color\": { \"background\": \"#abcdef\" } }\n}\n";

    /** {@code qwvargen}: {@code qwvarblock} declaring a style under {@code qw/box}'s generated style handle. */
    static final String GEN_STYLE = "/*\nTheme Name: QW Var Gen\nText Domain: qwvargen\nVersion: 1.0\n*/\n";

    static final String GEN_DECLARATION = "{\"version\":1,\"styles\":[{\"handle\":\"qw-box-style\",\"src\":"
            + "\"css/boxed.css\"}],\"blockStyles\":[{\"block\":\"qw/box\",\"name\":\"qw-boxy\","
            + "\"label\":\"Boxy\",\"inlineStyle\":\".is-style-qw-boxy{outline:1px solid red}\"},"
            + "{\"block\":\"qw/boxed\",\"name\":\"qw-boxed-x\",\"label\":\"Boxed X\",\"inlineStyle\":"
            + "\".is-style-qw-boxed-x{outline:2px solid blue}\"},"
            + "{\"block\":\"core/paragraph\",\"name\":\"qw-inline\",\"label\":\"Inline\",\"inlineStyle\":"
            + "\".is-style-qw-inline{color:teal}\"}]}\n";

    /** The block styles every variant below declares, as {@code qwvarblock} declares them. */
    static final String BLOCK_STYLES = "\"blockStyles\":[{\"block\":\"qw/box\",\"name\":\"qw-boxy\",\"label\":\"Boxy\","
            + "\"inlineStyle\":\".is-style-qw-boxy{outline:1px solid red}\"},{\"block\":\"qw/boxed\","
            + "\"name\":\"qw-boxed-x\",\"label\":\"Boxed X\","
            + "\"inlineStyle\":\".is-style-qw-boxed-x{outline:2px solid blue}\"},{\"block\":\"core/paragraph\","
            + "\"name\":\"qw-inline\",\"label\":\"Inline\",\"inlineStyle\":\".is-style-qw-inline{color:teal}\"}]}\n";

    /** The supports of {@code qwvarclassic}'s declaration. */
    static final String CLASSIC_SUPPORTS = "{\"version\":1,\"supports\":[[\"title-tag\"],[\"wp-block-styles\"]],";

    /** {@code qwvargenclassic}: {@code qwvarclassic} declaring a style under {@code qw/box}'s generated handle. */
    static final String GEN_CLASSIC_STYLE = "/*\nTheme Name: QW Var Gen Classic\nText Domain: qwvargenclassic\n"
            + "Version: 1.0\n*/\nbody { margin: 0; }\n";

    static final String GEN_CLASSIC_DECLARATION = CLASSIC_SUPPORTS
            + "\"styles\":[{\"handle\":\"qwvargenclassic-style\",\"src\":\"style.css\",\"path\":true},"
            + "{\"handle\":\"qw-box-style\",\"src\":\"css/boxed.css\"}]," + BLOCK_STYLES;

    /** {@code qwvarpara}: {@code qwvarblock} declaring a style under {@code core/paragraph}'s generated handle. */
    static final String PARA_STYLE = "/*\nTheme Name: QW Var Para\nText Domain: qwvarpara\nVersion: 1.0\n*/\n";

    static final String PARA_DECLARATION =
            "{\"version\":1,\"styles\":[{\"handle\":\"wp-block-paragraph\",\"src\":\"css/boxed.css\"}]," + BLOCK_STYLES;

    /** {@code qwvarparaclassic}: {@code qwvarclassic} declaring a style under {@code core/paragraph}'s handle. */
    static final String PARA_CLASSIC_STYLE = "/*\nTheme Name: QW Var Para Classic\nText Domain: qwvarparaclassic\n"
            + "Version: 1.0\n*/\nbody { margin: 0; }\n";

    static final String PARA_CLASSIC_DECLARATION = CLASSIC_SUPPORTS
            + "\"styles\":[{\"handle\":\"qwvarparaclassic-style\",\"src\":\"style.css\",\"path\":true},"
            + "{\"handle\":\"wp-block-paragraph\",\"src\":\"css/boxed.css\"}]," + BLOCK_STYLES;

    /** The style file the classic variants declare (it prints as a link only). */
    static final String BOXED_CSS = ".wp-block-qw-boxed{outline:0}\n";

    /** A post rendering one {@code qw/box} and no paragraph. */
    static final String BOX_ONLY = "<!-- wp:qw/box {\"className\":\"is-style-qw-boxy\"} /-->";

    static String hostileBox() {
        return "{\"block\":\"qw/box\",\"name\":\"qw-boxy\",\"label\":\"Boxy\",\"inlineStyle\":\"" + HOSTILE_CSS + "\"}";
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    BlockLibraryStylesDbTest::themes,
                    BlockLibraryStylesDbTest.class,
                    BlockLibraryStylesDbTest.BoxedStyle.class,
                    GlobalStylesDigests.class,
                    HeadLines.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    VarBlockTypes.class,
                    VarBlockTypes.Types.class,
                    VarBlockTypes.BoxRenderer.class,
                    VarBlockTypes.BoxedRenderer.class)
            .overrideConfigKey("quarkword.theme.default", "qwvarblock")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwvarblock", Map.of());
        PageSites.theme(jar, "qwvarclassic", Map.of());
        themeFrom(
                jar,
                "qwvarblock",
                "qwvarother",
                Map.of("style.css", OTHER_STYLE, "quarkword-theme.json", OTHER_DECLARATION),
                Set.of("qute/page.html"));
        themeFrom(
                jar,
                "qwvarclassic",
                "qwvarclassicbare",
                Map.of("style.css", BARE_STYLE, "quarkword-theme.json", BARE_DECLARATION),
                Set.of("theme.json"));
        themeFrom(
                jar,
                "qwvarblock",
                "qwvarblockbad",
                Map.of("style.css", BLOCK_BAD_STYLE, "quarkword-theme.json", BLOCK_BAD_DECLARATION),
                Set.of("qute/page.html"));
        themeFrom(
                jar,
                "qwvarclassic",
                "qwvarclassicbad",
                Map.of("style.css", CLASSIC_BAD_STYLE, "quarkword-theme.json", CLASSIC_BAD_DECLARATION),
                Set.of());
        themeFrom(
                jar,
                "qwvarblock",
                "qwvardup",
                Map.of("style.css", DUP_STYLE, "styles/blocks/dup.json", DUP_PARTIAL),
                Set.of("qute/page.html"));
        themeFrom(
                jar,
                "qwvarblock",
                "qwvargen",
                Map.of("style.css", GEN_STYLE, "quarkword-theme.json", GEN_DECLARATION),
                Set.of("qute/page.html"));
        themeFrom(
                jar,
                "qwvarclassic",
                "qwvargenclassic",
                Map.of(
                        "style.css",
                        GEN_CLASSIC_STYLE,
                        "quarkword-theme.json",
                        GEN_CLASSIC_DECLARATION,
                        "css/boxed.css",
                        BOXED_CSS),
                Set.of());
        themeFrom(
                jar,
                "qwvarblock",
                "qwvarpara",
                Map.of("style.css", PARA_STYLE, "quarkword-theme.json", PARA_DECLARATION),
                Set.of("qute/page.html"));
        themeFrom(
                jar,
                "qwvarclassic",
                "qwvarparaclassic",
                Map.of(
                        "style.css",
                        PARA_CLASSIC_STYLE,
                        "quarkword-theme.json",
                        PARA_CLASSIC_DECLARATION,
                        "css/boxed.css",
                        BOXED_CSS),
                Set.of());
    }

    /**
     * The registration of {@code qw-boxed-css}, the style of the {@code qw/boxed} test type, as the twins register it:
     * a handle that is registered, and is not the type's generated style handle.
     */
    @ApplicationScoped
    public static class BoxedStyle implements StyleSource {

        @Override
        public Optional<RegisteredStyle> style(String handle, String siteUrl) {
            if (!"qw-boxed-css".equals(handle)) {
                return Optional.empty();
            }
            return Optional.of(new RegisteredStyle(
                    handle,
                    Optional.of(siteUrl + "/wp-content/themes/qwvarblock/css/boxed.css"),
                    List.of(),
                    Optional.of("1.0"),
                    "all",
                    Optional.empty()));
        }
    }

    // ---- the tests

    @Test
    void hb19UnregisteredHandleGoesToTheBlockLibrary() throws Exception {
        // the front page renders neither qw/box nor qw/boxed: their styles still print, after the library's link
        PageSites.Site site = sites().site("qwvarblock");
        String h = site.home;
        String page = page(site, "/");
        assertThat(page).contains(HeadLines.library(h) + LIBRARY_CSS + GLOBAL + PANEL + HeadLines.skipLink(h));
        assertThat(page).doesNotContain("wp-block-paragraph-inline-css", "qw-inline");
        assertThat(count(page, "wp-block-library-inline-css\">")).isEqualTo(1);
    }

    @Test
    void hb19RegisteredHandleKeepsItsCss() throws Exception {
        // the paragraph's style on its registered generated handle, with the paragraph's stylesheet, as a paragraph
        // renders; qw/boxed's style in the block library although its own style handle qw-boxed-css is registered
        PageSites.Site site = sites().site("qwvarblock");
        String h = site.home;
        site.post("styled", "Styled", BOXES);
        String page = page(site, SINGLE);
        assertThat(page)
                .contains(HeadLines.block(h, "paragraph") + PARAGRAPH_CSS)
                .contains(HeadLines.library(h) + LIBRARY_CSS + GLOBAL + PANEL)
                .doesNotContain("qw-boxed-css-inline-css", "qw-boxed-style", "qw-box-style");
        assertThat(count(page, ".is-style-qw-inline{color:teal}")).isEqualTo(1);
        assertThat(page)
                .contains("<div class=\"wp-block-qw-box is-style-qw-boxy\">box</div>\n\n"
                        + "<div class=\"wp-block-qw-boxed is-style-qw-boxed-x\">boxed</div>\n\n\n"
                        + "<p class=\"is-style-qw-inline wp-block-paragraph\">Inline</p>");
    }

    @Test
    void hb19QutePagePrintsItInTheHead() throws Exception {
        // the Qute page's head prints the block library with its styles before the content renders; the paragraph's
        // style prints with the paragraph's stylesheet among the footer's late styles
        PageSites.Site site = sites().site("qwvarblock");
        String h = site.home;
        PostId contact = site.post("contact", "Contact", PLAIN);
        Jdbc.update(dataSource, "update qw_post set type = 'page' where id = ?", contact.value());
        String page = page(site, "/contact/");
        String head = page.substring(0, page.indexOf("</head>"));
        assertThat(head).contains(HeadLines.library(h) + LIBRARY_CSS + GLOBAL);
        assertThat(page.substring(page.indexOf("</head>")))
                .doesNotContain("wp-block-library")
                .contains(PAGE_VARIATIONS + HeadLines.block(h, "paragraph") + PARAGRAPH_CSS
                        + HeadLines.block(h, "group") + "</body>\n");
    }

    @Test
    void hb19ClassicHoistsItIntoTheExtraElement() throws Exception {
        PageSites.Site site = sites().site("qwvarclassic");
        String h = site.home;
        PostId post = site.post("styled", "Styled", PLAIN);
        assertThat(head(site, SINGLE))
                .isEqualTo("<title>Styled &#8211; Test</title>\n" + HeadLines.ROBOTS + HeadLines.AUTO
                        + HeadLines.library(h) + "\n" + HeadLines.block(h, "paragraph") + PARAGRAPH_CSS + EXTRA_CSS
                        + "\n\n" + GLOBAL + "\n" + themeStyle(h, "qwvarclassic", "qwvarclassic") + links(site, post));
    }

    @Test
    void hb19ClassicWithoutThemeJsonUsesTheExtraElementToo() throws Exception {
        PageSites.Site site = sites().site("qwvarclassicbare");
        String h = site.home;
        PostId post = site.post("styled", "Styled", PLAIN);
        assertThat(head(site, SINGLE))
                .isEqualTo("<title>Styled &#8211; Test</title>\n" + HeadLines.ROBOTS + HeadLines.AUTO
                        + HeadLines.library(h) + "\n" + HeadLines.block(h, "paragraph") + PARAGRAPH_CSS + EXTRA_CSS
                        + "\n" + HeadLines.classicThemeStyles(h) + "\n" + BARE_GLOBAL + "\n"
                        + themeStyle(h, "qwvarclassicbare", "qwvarclassicbare") + links(site, post));
    }

    @Test
    void additionsFollowEachSitesTheme() throws Exception {
        // two sites, each page with its own theme's styles only; a theme switch brings the new theme's on the next page
        PageSites.Site block = sites().site("qwvarblock");
        PageSites.Site other = sites().site("qwvarother");
        for (int round = 0; round < 2; round++) {
            String blockPage = page(block, "/");
            assertThat(blockPage).contains(HeadLines.library(block.home) + LIBRARY_CSS + GLOBAL);
            assertThat(blockPage).doesNotContain("qw-other");
            String otherPage = page(other, "/");
            assertThat(otherPage).contains(HeadLines.library(other.home) + OTHER_CSS + GLOBAL + PANEL);
            assertThat(otherPage).doesNotContain("qw-boxy", "qw-boxed-x");
        }
        block.option("stylesheet", TextNode.valueOf("qwvarother"));
        block.option("template", TextNode.valueOf("qwvarother"));
        assertThat(page(block, "/"))
                .contains(HeadLines.library(block.home) + OTHER_CSS)
                .doesNotContain("qw-boxy");
        assertThat(page(other, "/")).contains(OTHER_CSS).doesNotContain("qw-boxy");
    }

    @Test
    void declaredStyleCannotCloseTheLibraryElements() throws Exception {
        // a theme's declared inline CSS holding an end tag and a script stays inside the block library's element on a
        // block canvas and inside the extra element on a classic page: one end tag per element, as WordPress prints it
        PageSites.Site block = sites().site("qwvarblockbad");
        String canvas = page(block, "/");
        String library = "<style id=\"wp-block-library-inline-css\">\n" + HOSTILE_PRINTED
                + ".is-style-qw-boxed-x{outline:2px solid blue}\n"
                + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n";
        assertThat(canvas).contains(HeadLines.library(block.home) + library + GLOBAL);
        assertOnlyInside(canvas, library);

        PageSites.Site classic = sites().site("qwvarclassicbad");
        classic.post("styled", "Styled", PLAIN);
        String page = page(classic, SINGLE);
        String extra = "<style id=\"wp-block-library-inline-css-extra\">\n" + HOSTILE_PRINTED
                + ".is-style-qw-boxed-x{outline:2px solid blue}\n"
                + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n";
        assertThat(page).contains(PARAGRAPH_CSS + extra + "\n\n" + GLOBAL);
        assertOnlyInside(page, extra);
    }

    @Test
    void partialNamedAsADeclaredStyleKeepsTheDeclaredCss() throws Exception {
        // a style partial registering the name of a declared style: the declared inline CSS still prints with the
        // paragraph's stylesheet, and the paragraph gets the partial's variation instance
        PageSites.Site site = sites().site("qwvardup");
        site.post("styled", "Styled", BOXES);
        RawHttp.Answer answer = site.get(SINGLE, "");
        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.text())
                .contains(HeadLines.block(site.home, "paragraph") + PARAGRAPH_CSS)
                .contains("\n:root :where(p.is-style-qw-inline--2){background-color: #abcdef;}\n"
                        + "/*# sourceURL=block-style-variation-styles-inline-css */\n</style>\n")
                .contains("<p class=\"is-style-qw-inline is-style-qw-inline--2 wp-block-paragraph\">Inline</p>");
        assertThat(count(answer.text(), ".is-style-qw-inline{color:teal}")).isEqualTo(1);
    }

    @Test
    void themeStyleUnderTheGeneratedHandleLeavesTheCssInTheLibrary() throws Exception {
        // the theme's style is enqueued after the block styles' CSS was placed: qw/box's generated handle was not
        // registered then, so its style's CSS stays in the block library, on every page, rendered or not
        PageSites.Site site = sites().site("qwvargen");
        String h = site.home;
        String link = "<link rel='stylesheet' id='qw-box-style-css' href='" + h
                + "/wp-content/themes/qwvargen/css/boxed.css?ver=1.0' media='all' />\n";
        String front = page(site, "/");
        assertThat(front).contains(HeadLines.library(h) + LIBRARY_CSS + GLOBAL).contains(HeadLines.skipLink(h) + link);
        site.post("styled", "Styled", BOXES);
        String single = page(site, SINGLE);
        assertThat(single).contains(HeadLines.library(h) + LIBRARY_CSS + GLOBAL).contains(HeadLines.skipLink(h) + link);
        assertThat(single).doesNotContain("qw-box-style-inline-css");
        assertThat(count(single, ".is-style-qw-boxy{outline:1px solid red}")).isEqualTo(1);

        // on a classic page the CSS stays in the library's extra element; the theme's link follows its own style
        PageSites.Site classic = sites().site("qwvargenclassic");
        String c = classic.home;
        String classicPage = page(classic, "/");
        assertThat(classicPage)
                .contains(EXTRA_CSS)
                .contains(themeStyle(c, "qwvargenclassic", "qwvargenclassic") + "<link rel='stylesheet'"
                        + " id='qw-box-style-css' href='" + c + "/wp-content/themes/qwvargenclassic/css/boxed.css"
                        + "?ver=1.0' media='all' />\n")
                .doesNotContain("qw-box-style-inline-css");
        assertThat(count(classicPage, ".is-style-qw-boxy{outline:1px solid red}"))
                .isEqualTo(1);
    }

    @Test
    void themeStyleUnderACoreBlockHandleKeepsItsBlockStyleCss() throws Exception {
        // the theme enqueues core/paragraph's generated handle, which WordPress registers before the block styles are
        // placed: the paragraph's block style CSS prints with that handle on every page, a paragraph rendered or not
        PageSites.Site block = sites().site("qwvarpara");
        String h = block.home;
        String front = page(block, "/");
        assertThat(front)
                .contains(HeadLines.library(h) + LIBRARY_CSS + GLOBAL)
                .contains(HeadLines.skipLink(h) + HeadLines.block(h, "paragraph") + PARAGRAPH_CSS
                        + "<link rel=\"https://api.w.org/\"");
        assertThat(count(front, ".is-style-qw-inline{color:teal}")).isEqualTo(1);
        // where a paragraph renders, its stylesheet and CSS print where the block puts them, once
        block.post("styled", "Styled", BOXES);
        String single = page(block, SINGLE);
        assertThat(single).contains(HeadLines.block(h, "paragraph") + PARAGRAPH_CSS);
        assertThat(count(single, ".is-style-qw-inline{color:teal}")).isEqualTo(1);
        assertThat(count(single, "id='wp-block-paragraph-css'")).isEqualTo(1);

        // a classic page without a paragraph: after the theme's own style, the library's extra element unchanged
        PageSites.Site classic = sites().site("qwvarparaclassic");
        String c = classic.home;
        PostId post = classic.post("styled", "Styled", BOX_ONLY);
        String head = head(classic, SINGLE);
        assertThat(head)
                .contains(HeadLines.library(c) + "\n" + EXTRA_CSS + "\n\n" + GLOBAL)
                .endsWith(themeStyle(c, "qwvarparaclassic", "qwvarparaclassic")
                        + HeadLines.block(c, "paragraph")
                        + PARAGRAPH_CSS
                        + links(classic, post));
        assertThat(count(head, ".is-style-qw-inline{color:teal}")).isEqualTo(1);
    }

    @Test
    void outsideARequestNothingIsAdded() throws Exception {
        AtomicReference<Object> answer = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                answer.set(library.additions());
            } catch (Throwable t) {
                answer.set(t);
            }
        });
        thread.start();
        thread.join();
        assertThat(answer.get()).isEqualTo(List.of());
    }

    @Test
    void registryFallsBackToTheDeclarationsWhenGlobalStylesFail() throws Exception {
        // the site's global styles cannot be resolved: the declared styles still answer, the partials' cannot
        SiteId site = sites().site("qwvarblock").id;
        GlobalStyles failing = () -> {
            throw new IllegalStateException("no global styles");
        };
        ThemeBlockStyles declaredOnly = new ThemeBlockStyles(themes, failing);
        assertThat(inRequest(site, () -> declaredOnly.has("qw/box", "qw-boxy"))).isTrue();
        assertThat(inRequest(site, () -> declaredOnly.has("core/group", "qw-card")))
                .isFalse();
        assertThat(inRequest(site, () -> blockStyles.has("core/group", "qw-card")))
                .isTrue();
    }

    // ---- helpers

    /** The page at {@code path}, its {@code global-styles} and variation elements as digest lines, no font faces. */
    static String page(PageSites.Site site, String path) throws Exception {
        RawHttp.Answer answer = site.get(path, "");
        assertThat(answer.status()).isEqualTo(200);
        return withoutFonts(GlobalStylesDigests.digested(
                StyleElementDigest.digest(answer.text(), "block-style-variation-styles-inline-css")));
    }

    /** {@code page} without the font faces' element and the line feed after it. */
    static String withoutFonts(String page) {
        int start = page.indexOf("<style class=\"wp-fonts-local\">");
        if (start < 0) {
            return page;
        }
        int end = page.indexOf("</style>\n", start);
        return end < 0 ? page : page.substring(0, start) + page.substring(end + "</style>\n".length());
    }

    /** A classic page's head after the shell's charset line, digested as {@link #page}. */
    static String head(PageSites.Site site, String path) throws Exception {
        String page = page(site, path);
        int start = page.indexOf(HeadLines.CHARSET);
        assertThat(start).isPositive();
        return page.substring(start + HeadLines.CHARSET.length(), page.indexOf("</head>"));
    }

    static String themeStyle(String h, String handle, String folder) {
        return "<link rel='stylesheet' id='" + handle + "-style-css' href='" + h + "/wp-content/themes/" + folder
                + "/style.css?ver=1.0' media='all' />\n";
    }

    /** The single post's link run at priority 10. */
    static String links(PageSites.Site site, PostId post) {
        String h = site.home;
        long id = post.value();
        return "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" /><link rel=\"alternate\" title=\"JSON\""
                + " type=\"application/json\" href=\"" + h + "/wp-json/wp/v2/posts/" + id + "\" />"
                + "<link rel=\"canonical\" href=\"" + h + SINGLE + "\" />\n"
                + "<link rel='shortlink' href='" + h + "/?p=" + id + "' />\n";
    }

    /** The script text of {@link #HOSTILE_CSS} is in {@code page} once, inside {@code element}, which ends once. */
    private static void assertOnlyInside(String page, String element) {
        assertThat(count(element, "</style>")).isEqualTo(1);
        assertThat(count(page, "alert(1)")).isEqualTo(1);
        int at = page.indexOf(element);
        assertThat(page.indexOf("alert(1)")).isBetween(at, at + element.length() - "</style>\n".length());
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    /**
     * Adds the test theme {@code source} as the theme {@code target}, its files of {@code replaced} replaced and those
     * of {@code dropped} left out.
     */
    static void themeFrom(
            JavaArchive jar, String source, String target, Map<String, String> replaced, Set<String> dropped) {
        Path root = Path.of(PageSites.JAR_THEMES + source);
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .map(file -> root.relativize(file).toString())
                    .filter(file -> !replaced.containsKey(file) && !dropped.contains(file))
                    .forEach(file ->
                            jar.addAsResource(root.resolve(file).toFile(), PageSites.THEMES + target + "/" + file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replaced.forEach(
                (path, text) -> jar.addAsResource(new StringAsset(text), PageSites.THEMES + target + "/" + path));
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

    // ---- the fixture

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
    BlockLibraryStyles library;

    @Inject
    ThemeRegistry themes;

    @Inject
    ThemeBlockStyles blockStyles;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
