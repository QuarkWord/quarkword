package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wporacle.StyleElementDigest;

/**
 * The block style variation instances' stylesheet ({@code block-style-variation-styles}) on each kind of page, on
 * both databases, where WordPress 7.1 prints it: on a block theme's canvas right after the {@code global-styles}
 * element, as WordPress queues it at {@code wp_enqueue_scripts} priority 1 once the blocks have rendered; on a block
 * theme's page printed by a Qute template among the footer's late styles, first queued when the content's first
 * instance registered it, after the head had printed; on a classic theme's page at the end of the head, after the
 * head's own lines, with the other late styles in the order they were first queued. The instances take the request's
 * unique ids in render order, parent before children; the custom CSS and the block-level settings classes are computed
 * from the block as the variation left it; a partial's custom CSS cannot close the element.
 *
 * <p>The themes are QuarkWord's own: {@code qwvarblock} (a block theme with the style partials {@code qw-card} for
 * groups and quotes, {@code qw-panel} for groups with a background that refers to a value the theme does not set, and
 * {@code quiet-note} for paragraphs; its header part is a {@code qw-panel} group; its Qute page template renders a
 * {@code qw-card} group and a {@code qw-panel} group), {@code qwvarclassic} (a classic Qute theme with the same
 * {@code theme.json} and partials, its index printing the main query's content) and {@code qwvarhostile} (a block
 * theme whose partial {@code bad} holds custom CSS that tries to close its element, its index a {@code bad} group).
 * Each expectation is WordPress 7.1.3's page for the PHP twins of these themes (PHP templates shaped as the Qute
 * files, rendering the same block markup at the same places), the same post content and the same request, with every
 * stylesheet linked (an inline budget of 0, as the application is configured here) and no site icon. The
 * {@code global-styles} element, and a variation element that also holds core's {@code outline} instance, are written
 * as their digest lines (the page printed here is digested the same way); the font faces' element is left out of both
 * sides. The host and the posts' ids are this test's own.
 */
class VariationStylesPagesDbTest {

    static final String VARIATIONS = "block-style-variation-styles-inline-css";

    /** Every partial instance the canvas test content renders. */
    static final String OWN = ""
            + "<!-- wp:group {\"className\":\"is-style-qw-card\",\"layout\":{\"type\":\"flex\"}} -->\n"
            + "<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
            + "<p>Card one <a href=\"#\">link</a></p>\n<!-- /wp:paragraph --></div>\n"
            + "<!-- /wp:group -->\n\n<!-- wp:group {\"className\":\"is-style-qw-card\",\"layout\":{\"type\":\"grid"
            + "\"}} -->\n<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
            + "<p>Card two grid</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->\n"
            + "\n<!-- wp:group {\"className\":\"is-style-qw-card\",\"settings\":{\"color\":{\"palette\":{\"custom\""
            + ":[{\"slug\":\"x\",\"color\":\"#123456\",\"name\":\"X\"}]}}}} -->\n"
            + "<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
            + "<p>Card with settings</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->\n"
            + "\n<!-- wp:group {\"className\":\"is-style-qw-card\",\"style\":{\"css\":\"color:red\"}} -->\n"
            + "<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
            + "<p>Card with custom CSS</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->\n"
            + "\n<!-- wp:group {\"className\":\"is-style-qw-card is-style-qw-panel\"} -->\n"
            + "<div class=\"wp-block-group is-style-qw-card is-style-qw-panel\"><!-- wp:paragraph -->\n"
            + "<p>Two variations</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->\n"
            + "\n<!-- wp:group {\"className\":\"is-style-qw-card\"} -->\n<div class=\"wp-block-group is-style-qw-ca"
            + "rd\"><!-- wp:group {\"className\":\"is-style-qw-panel\",\"layout\":{\"type\":\"flex\"}} -->\n"
            + "<div class=\"wp-block-group is-style-qw-panel\"><!-- wp:paragraph -->\n"
            + "<p>Nested panel</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group --></div>\n"
            + "<!-- /wp:group -->\n\n<!-- wp:group {\"className\":\"is-style-empty\",\"layout\":{\"type\":\"flex\"}"
            + "} -->\n<div class=\"wp-block-group is-style-empty\"><!-- wp:paragraph -->\n"
            + "<p>Empty partial</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->\n"
            + "\n<!-- wp:social-links {\"className\":\"is-style-pill-shape\",\"layout\":{\"type\":\"flex\"}} -->\n"
            + "<ul class=\"wp-block-social-links is-style-pill-shape\"><!-- wp:social-link {\"url\":\"https://examp"
            + "le.org\",\"service\":\"wordpress\"} /--></ul>\n<!-- /wp:social-links -->\n"
            + "\n<!-- wp:paragraph {\"className\":\"is-style-quiet-note\"} -->\n"
            + "<p class=\"is-style-quiet-note\">Quiet</p>\n<!-- /wp:paragraph -->";

    /** {@link #OWN} followed by buttons whose button takes core's {@code outline} style. */
    static final String OUTLINE = OWN + "\n\n" + ""
            + "<!-- wp:buttons -->\n<div class=\"wp-block-buttons\"><!-- wp:button {\"className\":\"is-style-outlin"
            + "e\"} -->\n<div class=\"wp-block-button is-style-outline\"><a class=\"wp-block-button__link wp-elemen"
            + "t-button\">Go</a></div>\n<!-- /wp:button --></div>\n<!-- /wp:buttons -->";

    /** A {@code qw-card} group with custom CSS: the page's first instance. */
    static final String FIRST =
            "<!-- wp:group {\"className\":\"is-style-qw-card\",\"style\":{\"css\":\"color:red\"}} -->\n"
                    + "<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
                    + "<p>Card with custom CSS</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->";

    /** One paragraph without a style. */
    static final String PLAIN = "<!-- wp:paragraph -->\n<p>Plain</p>\n<!-- /wp:paragraph -->";

    /** The user styles of the theme's style variation {@code 01-dark.json}, as selecting it writes them. */
    static final String DARK = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":[{\"slug\":\"base\",\"color\":\"#000000\",\"name\":\"Base\"},"
            + "{\"slug\":\"contrast\",\"color\":\"#eeeeee\",\"name\":\"Contrast\"}]},"
            + "\"typography\":{\"fontFamilies\":[{\"name\":\"Qw Serif\",\"slug\":\"qw-serif\","
            + "\"fontFamily\":\"\\\"Qw Serif\\\", serif\",\"fontFace\":[{\"fontFamily\":\"Qw Serif\","
            + "\"fontWeight\":\"400\",\"src\":[\"file:./assets/fonts/qw-serif.woff2\"]}]}]}},"
            + "\"styles\":{\"color\":{\"background\":\"var:preset|color|base\"},"
            + "\"typography\":{\"fontFamily\":\"var:preset|font-family|qw-serif\"}}}";

    /** WordPress's {@code global-styles} element on every {@code qwvarblock} and {@code qwvarclassic} page here. */
    static final String GLOBAL = "<!-- global-styles-inline-css 12631 "
            + "68f237a1f55488bea752d5076e23b30b1f95cb45e1aca45898390d7c6e74f0c3 -->\n";

    /** WordPress's {@code global-styles} element on {@code qwvarblock} with the dark style variation selected. */
    static final String DARK_GLOBAL = "<!-- global-styles-inline-css 12828 "
            + "071a7532e048d16ee34078a16e9d45dc232c551dfd1f5203d38807982ddca450 -->\n";

    /** WordPress's {@code global-styles} element on {@code qwvarhostile}'s front page. */
    static final String HOSTILE_GLOBAL = "<!-- global-styles-inline-css 10448 "
            + "f8346852722d0afcb6bcfe7a8873f7af618e264e822ebda0b85ebed23bc3fcf4 -->\n";

    /** WordPress's variation element on {@code qwvarblock}'s canvas of {@link #OWN}: ten instances, one per line. */
    static final String OWN_DIGEST = "<!-- block-style-variation-styles-inline-css 10792 "
            + "1b226a4b74896c0c5f95e92d8d6924b54b06be11de67809022809d712b56e363 -->\n";

    /** WordPress's variation element on {@code qwvarclassic}'s page of {@link #OWN}: nine instances. */
    static final String CLASSIC_DIGEST = "<!-- block-style-variation-styles-inline-css 9698 "
            + "aaa6f538d1936be7e1002984e5c25d284078de7715a705105b3785173a4eda21 -->\n";

    /** WordPress's variation element on {@code qwvarclassic}'s page of {@link #FIRST}: one instance. */
    static final String CLASSIC_FIRST_DIGEST = "<!-- block-style-variation-styles-inline-css 1345 "
            + "261e2f192149666fa766381180dc7fa117bb35f1e443f63964e1ea3b9753bc64 -->\n";

    /** WordPress's variation element on {@code qwvarclassic}'s page of {@link #OUTLINE}: core's outline instance. */
    static final String CLASSIC_OUTLINE_DIGEST = "<!-- block-style-variation-styles-inline-css 9977 "
            + "4a9760271a6454d7e5ee46950b94faee7405ef6225df442e7ce342c5244cc93f -->\n";

    /** WordPress's variation element on {@code qwvarblock}'s canvas of {@link #PLAIN}: the header's panel only. */
    static final String PANEL_ELEMENT = ""
            + "<style id=\"block-style-variation-styles-inline-css\">\n:root :where(.wp-block-group.is-style-qw-pan"
            + "el--1){color: #222222;padding-top: 11px;}:root :where(.wp-block-group.is-style-qw-panel--1.wp-block-"
            + "group-is-layout-flow) > :first-child{margin-block-start: 0;}:root :where(.wp-block-group.is-style-qw"
            + "-panel--1.wp-block-group-is-layout-flow) > :last-child{margin-block-end: 0;}:root :where(.wp-block-g"
            + "roup.is-style-qw-panel--1.wp-block-group-is-layout-flow) > *{margin-block-start: 2.5rem;margin-block"
            + "-end: 0;}:root :where(.wp-block-group.is-style-qw-panel--1.wp-block-group-is-layout-constrained) > :"
            + "first-child{margin-block-start: 0;}:root :where(.wp-block-group.is-style-qw-panel--1.wp-block-group-"
            + "is-layout-constrained) > :last-child{margin-block-end: 0;}:root :where(.wp-block-group.is-style-qw-p"
            + "anel--1.wp-block-group-is-layout-constrained) > *{margin-block-start: 2.5rem;margin-block-end: 0;}:r"
            + "oot :where(.wp-block-group.is-style-qw-panel--1.wp-block-group-is-layout-flex){gap: 2.5rem;}:root :w"
            + "here(.wp-block-group.is-style-qw-panel--1.wp-block-group-is-layout-grid){gap: 2.5rem;}:root :where(."
            + "wp-block-group.is-style-qw-panel--1 p){margin:0}\n/*# sourceURL=block-style-variation-styles-inline-"
            + "css */\n</style>\n";

    /** WordPress's variation element in the footer of {@code qwvarblock}'s Qute page. */
    static final String PAGE_ELEMENT = ""
            + "<style id=\"block-style-variation-styles-inline-css\">\n:root :where(.is-style-qw-card--1 a:where(:n"
            + "ot(.wp-element-button))){color: #0000ff;}:root :where(.is-style-qw-card--1 p){color: #00ff00;}:root "
            + ":where(.wp-block-group.is-style-qw-card--1){background-color: var(--wp--preset--color--accent);borde"
            + "r-radius: 9px;border-width: 1px;border-style: solid;}:root :where(.wp-block-group.is-style-qw-card--"
            + "1.wp-block-group-is-layout-flow) > :first-child{margin-block-start: 0;}:root :where(.wp-block-group."
            + "is-style-qw-card--1.wp-block-group-is-layout-flow) > :last-child{margin-block-end: 0;}:root :where(."
            + "wp-block-group.is-style-qw-card--1.wp-block-group-is-layout-flow) > *{margin-block-start: 4rem;margi"
            + "n-block-end: 0;}:root :where(.wp-block-group.is-style-qw-card--1.wp-block-group-is-layout-constraine"
            + "d) > :first-child{margin-block-start: 0;}:root :where(.wp-block-group.is-style-qw-card--1.wp-block-g"
            + "roup-is-layout-constrained) > :last-child{margin-block-end: 0;}:root :where(.wp-block-group.is-style"
            + "-qw-card--1.wp-block-group-is-layout-constrained) > *{margin-block-start: 4rem;margin-block-end: 0;}"
            + ":root :where(.wp-block-group.is-style-qw-card--1.wp-block-group-is-layout-flex){gap: 4rem;}:root :wh"
            + "ere(.wp-block-group.is-style-qw-card--1.wp-block-group-is-layout-grid){gap: 4rem;}\n:root :where(.wp"
            + "-block-group.is-style-qw-panel--2){color: #222222;padding-top: 11px;}:root :where(.wp-block-group.is"
            + "-style-qw-panel--2.wp-block-group-is-layout-flow) > :first-child{margin-block-start: 0;}:root :where"
            + "(.wp-block-group.is-style-qw-panel--2.wp-block-group-is-layout-flow) > :last-child{margin-block-end:"
            + " 0;}:root :where(.wp-block-group.is-style-qw-panel--2.wp-block-group-is-layout-flow) > *{margin-bloc"
            + "k-start: 2.5rem;margin-block-end: 0;}:root :where(.wp-block-group.is-style-qw-panel--2.wp-block-grou"
            + "p-is-layout-constrained) > :first-child{margin-block-start: 0;}:root :where(.wp-block-group.is-style"
            + "-qw-panel--2.wp-block-group-is-layout-constrained) > :last-child{margin-block-end: 0;}:root :where(."
            + "wp-block-group.is-style-qw-panel--2.wp-block-group-is-layout-constrained) > *{margin-block-start: 2."
            + "5rem;margin-block-end: 0;}:root :where(.wp-block-group.is-style-qw-panel--2.wp-block-group-is-layout"
            + "-flex){gap: 2.5rem;}:root :where(.wp-block-group.is-style-qw-panel--2.wp-block-group-is-layout-grid)"
            + "{gap: 2.5rem;}:root :where(.wp-block-group.is-style-qw-panel--2 p){margin:0}\n/*# sourceURL=block-st"
            + "yle-variation-styles-inline-css */\n</style>\n";

    /** WordPress's variation element on {@code qwvarhostile}'s front page. */
    static final String HOSTILE_ELEMENT = ""
            + "<style id=\"block-style-variation-styles-inline-css\">\n:root :where(.wp-block-group.is-style-bad--1"
            + "){color: #010101;}:root :where(.wp-block-group.is-style-bad--1){\\3c\\2fstyle><script>alert(4)</scri"
            + "pt>}:root :where(.wp-block-group.is-style-bad--1){color:red}\n/*# sourceURL=block-style-variation-st"
            + "yles-inline-css */\n</style>\n";

    /** The block-level settings' preset rules of the card with settings, under WordPress's hash of its settings. */
    static final String SETTINGS_STYLE = ""
            + "<style>.wp-settings-9bf27cd616101f284f7ec64ce1f80dc1 :root{--wp--preset--color--x: #123456;}:where(."
            + "wp-settings-9bf27cd616101f284f7ec64ce1f80dc1 :root).has-x-color{color: var(--wp--preset--color--x) !"
            + "important;}:where(.wp-settings-9bf27cd616101f284f7ec64ce1f80dc1 :root).has-x-background-color{backgr"
            + "ound-color: var(--wp--preset--color--x) !important;}:where(.wp-settings-9bf27cd616101f284f7ec64ce1f8"
            + "0dc1 :root).has-x-border-color{border-color: var(--wp--preset--color--x) !important;}</style>";
    /** The custom CSS of the card with custom CSS on {@code qwvarblock}'s canvas. */
    static final String CANVAS_CUSTOM_CSS = customCss("4bdd7e4c");

    /** The custom CSS of the card with custom CSS on {@code qwvarclassic}'s page. */
    static final String CLASSIC_CUSTOM_CSS = customCss("73562500");

    /** The grid card's stored container rule. */
    static final String GRID_SUPPORTS = "<style id=\"core-block-supports-inline-css\">\n"
            + ".wp-container-core-group-is-layout-9f7ce413{grid-template-columns:repeat(auto-fill, minmax(min(12rem,"
            + " 100%), 1fr));container-type:inline-size;}\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n";

    /** The class attribute of each instance on {@code qwvarblock}'s canvas of {@link #OWN}, in page order. */
    static final List<String> CANVAS_CLASSES = List.of(
            "wp-block-group is-style-qw-panel is-layout-flex wp-block-group-is-layout-flex is-style-qw-panel--1",
            "wp-block-group is-style-qw-card is-layout-flex wp-block-group-is-layout-flex is-style-qw-card--2",
            "wp-block-group is-style-qw-card is-layout-grid wp-container-core-group-is-layout-9f7ce413"
                    + " wp-block-group-is-layout-grid is-style-qw-card--3",
            "wp-block-group is-style-qw-card wp-settings-7c3ceebdc737ad28b55028072c2b3e05 is-layout-flow"
                    + " wp-block-group-is-layout-flow is-style-qw-card--4",
            "wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow is-style-qw-card--5"
                    + " has-custom-css wp-custom-css-4bdd7e4c",
            "wp-block-group is-style-qw-card is-style-qw-panel is-layout-flow wp-block-group-is-layout-flow"
                    + " is-style-qw-card--6",
            "wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow is-style-qw-card--7",
            "wp-block-group is-style-qw-panel is-layout-flex wp-block-group-is-layout-flex is-style-qw-panel--8",
            "wp-block-group is-style-empty is-layout-flex wp-block-group-is-layout-flex",
            "wp-block-social-links is-style-pill-shape is-layout-flex wp-block-social-links-is-layout-flex"
                    + " is-style-pill-shape--9",
            "is-style-quiet-note is-style-quiet-note--10 wp-block-paragraph");

    /** The class attribute of each instance on {@code qwvarclassic}'s page of {@link #OWN}, in page order. */
    static final List<String> CLASSIC_CLASSES = List.of(
            "wp-block-group is-style-qw-card is-layout-flex wp-block-group-is-layout-flex is-style-qw-card--1",
            "wp-block-group is-style-qw-card is-layout-grid wp-container-core-group-is-layout-9f7ce413"
                    + " wp-block-group-is-layout-grid is-style-qw-card--2",
            "wp-block-group is-style-qw-card wp-settings-a1d180dc1fcb899aca536bedb0417e7d is-layout-flow"
                    + " wp-block-group-is-layout-flow is-style-qw-card--3",
            "wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow is-style-qw-card--4"
                    + " has-custom-css wp-custom-css-73562500",
            "wp-block-group is-style-qw-card is-style-qw-panel is-layout-flow wp-block-group-is-layout-flow"
                    + " is-style-qw-card--5",
            "wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow is-style-qw-card--6",
            "wp-block-group is-style-qw-panel is-layout-flex wp-block-group-is-layout-flex is-style-qw-panel--7",
            "wp-block-group is-style-empty is-layout-flex wp-block-group-is-layout-flex",
            "wp-block-social-links is-style-pill-shape is-layout-flex wp-block-social-links-is-layout-flex"
                    + " is-style-pill-shape--8",
            "is-style-quiet-note is-style-quiet-note--9 wp-block-paragraph");

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    VariationStylesPagesDbTest::themes,
                    VariationStylesPagesDbTest.class,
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
        PageSites.theme(jar, "qwvarhostile", Map.of());
    }

    // ---- the tests

    @Test
    void hb29CanvasPrintsTheElementAfterGlobalStyles() throws Exception {
        PageSites.Site site = sites().site("qwvarblock");
        String page = single(site, "styled", OWN);
        // after the global styles it depends on, before the blocks' custom CSS, the stored styles and the skip link
        assertThat(digested(page))
                .contains(GLOBAL + OWN_DIGEST + CANVAS_CUSTOM_CSS + GRID_SUPPORTS + HeadLines.skipLink(site.home));
        assertThat(head(page)).contains(VARIATIONS);
        // the header part's instance alone on a page whose content has none
        String plain = single(site, "plain", PLAIN);
        assertThat(globalDigested(plain)).contains(GLOBAL + PANEL_ELEMENT + HeadLines.skipLink(site.home));
    }

    @Test
    void hb30QutePagePrintsItInTheFooter() throws Exception {
        PageSites.Site site = sites().site("qwvarblock");
        PostId contact = site.post("contact", "Contact", PLAIN);
        Jdbc.update(dataSource, "update qw_post set type = 'page' where id = ?", contact.value());
        RawHttp.Answer answer = site.get("/contact/", "");
        assertThat(answer.status()).isEqualTo(200);
        String page = answer.text();
        // the head printed before the content rendered: no instance stylesheet there
        assertThat(head(page)).doesNotContain(VARIATIONS);
        // the late styles after the speculation rules: the instances first, then the blocks' own styles
        assertThat(page)
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow"
                        + " is-style-qw-card--1\">")
                .contains("<div class=\"wp-block-group is-style-qw-panel is-layout-flow wp-block-group-is-layout-flow"
                        + " is-style-qw-panel--2\">")
                .contains("</script>\n" + PAGE_ELEMENT + HeadLines.block(site.home, "paragraph"));
        assertThat(page.indexOf(PAGE_ELEMENT)).isEqualTo(page.lastIndexOf(PAGE_ELEMENT));
    }

    @Test
    void hb31ClassicPrintsItBeforeTheHeadEnd() throws Exception {
        PageSites.Site site = sites().site("qwvarclassic");
        String h = site.home;
        Single styled = posted(site, "styled", OWN);
        String page = styled.text();
        // the global styles keep their place, as WordPress writes them with the instances already rendered
        assertThat(digested(page))
                .contains("\n\n" + GLOBAL + "\n<link rel='stylesheet' id='qwvarclassic-style-css' href='" + h
                        + "/wp-content/themes/qwvarclassic/style.css?ver=1.0' media='all' />\n");
        // the late styles at the end of the head, after its own lines, in the order they were first queued: the
        // variation styles (queued when the first instance registered them), the custom CSS, the stored styles
        assertThat(digested(page))
                .contains("<link rel='shortlink' href='" + h + "/?p=" + styled.id() + "' />\n" + CLASSIC_DIGEST
                        + CLASSIC_CUSTOM_CSS + GRID_SUPPORTS + "\n</head>\n");
        assertThat(classes(page)).isEqualTo(CLASSIC_CLASSES);
        // with core's outline instance last
        Single outline = posted(site, "outline", OUTLINE);
        assertThat(digested(outline.text()))
                .contains("<link rel='shortlink' href='" + h + "/?p=" + outline.id() + "' />\n" + CLASSIC_OUTLINE_DIGEST
                        + CLASSIC_CUSTOM_CSS + GRID_SUPPORTS + "\n</head>\n");
        assertThat(outline.text()).contains("<div class=\"wp-block-button is-style-outline is-style-outline--10\">");
        // no instance, no element
        assertThat(single(site, "plain", PLAIN)).doesNotContain(VARIATIONS);
    }

    @Test
    void classicVariationStylesComeBeforeTheCustomCssOfTheSameBlock() throws Exception {
        // the first instance's block has custom CSS too: the variation styles were registered, and queued, first
        PageSites.Site site = sites().site("qwvarclassic");
        Single first = posted(site, "first", FIRST);
        assertThat(first.text())
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow"
                        + " is-style-qw-card--1 has-custom-css wp-custom-css-2875f9e8\">");
        assertThat(digested(first.text()))
                .contains("<link rel='shortlink' href='" + site.home + "/?p=" + first.id() + "' />\n"
                        + CLASSIC_FIRST_DIGEST + customCss("2875f9e8") + "\n</head>\n");
    }

    @Test
    void hb15InstancesCountWithTheOtherUniqueIds() throws Exception {
        // the header part's panel first, then the content's instances in render order, a parent before its children
        PageSites.Site site = sites().site("qwvarblock");
        assertThat(classes(single(site, "styled", OWN))).isEqualTo(CANVAS_CLASSES);
        assertThat(single(site, "outline", OUTLINE))
                .contains("<div class=\"wp-block-button is-style-outline is-style-outline--11\">");
    }

    @Test
    void hb18CustomCssHashCoversTheInstance() throws Exception {
        PageSites.Site site = sites().site("qwvarblock");
        String page = single(site, "styled", OWN);
        assertThat(page)
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow"
                        + " is-style-qw-card--5 has-custom-css wp-custom-css-4bdd7e4c\">")
                .contains(CANVAS_CUSTOM_CSS);
    }

    @Test
    void hb18SettingsHashDiffersWithAnInstance() throws Exception {
        // the class hashes the settings with the instance class added, the rules hash them as the block holds them
        PageSites.Site site = sites().site("qwvarblock");
        String page = single(site, "styled", OWN);
        assertThat(page)
                .contains("<div class=\"wp-block-group is-style-qw-card wp-settings-7c3ceebdc737ad28b55028072c2b3e05"
                        + " is-layout-flow wp-block-group-is-layout-flow is-style-qw-card--4\">")
                .contains(SETTINGS_STYLE)
                .doesNotContain(".wp-settings-7c3ceebdc737ad28b55028072c2b3e05 ");
    }

    @Test
    void hb13FirstStyledNameWins() throws Exception {
        // two variation names: the first the theme styles gets the instance, the second none
        PageSites.Site site = sites().site("qwvarblock");
        String page = single(site, "styled", OWN);
        assertThat(page)
                .contains("<div class=\"wp-block-group is-style-qw-card is-style-qw-panel is-layout-flow"
                        + " wp-block-group-is-layout-flow is-style-qw-card--6\">\n<p class=\"wp-block-paragraph\">Two"
                        + " variations</p>");
    }

    @Test
    void hb14MissingRefPrintsNoBackground() throws Exception {
        // the panel's background refers to a group background the theme does not set: no background rule at all
        PageSites.Site site = sites().site("qwvarblock");
        String page = single(site, "plain", PLAIN);
        assertThat(page).contains(PANEL_ELEMENT);
        assertThat(PANEL_ELEMENT).doesNotContain("background");
    }

    @Test
    void hb6SelectedVariationRestylesInstances() throws Exception {
        // the selected style variation lives in the user's styles: the global styles change with it, the instances
        // keep their rules, which read the presets the global styles now define
        PageSites.Site site = sites().site("qwvarblock");
        int updated = Jdbc.update(
                dataSource,
                "update qw_post set content = ? where site_id = ? and type = 'wp_global_styles' and id in (select"
                        + " a.post_id from qw_term_assignment a join qw_term t on t.id = a.term_id where t.taxonomy"
                        + " = 'wp_theme' and t.name = ?)",
                DARK,
                site.id.value(),
                "qwvarblock");
        assertThat(updated).isEqualTo(1);
        resolver.drop(site.id);
        String page = single(site, "styled", OWN);
        assertThat(digested(page)).contains(DARK_GLOBAL + OWN_DIGEST + CANVAS_CUSTOM_CSS);
        assertThat(classes(page)).isEqualTo(CANVAS_CLASSES);
    }

    @Test
    void hostilePartialCannotCloseTheElement() throws Exception {
        PageSites.Site site = sites().site("qwvarhostile");
        RawHttp.Answer answer = site.get("/", "");
        assertThat(answer.status()).isEqualTo(200);
        String page = answer.text();
        // the partial's end tag is written as CSS escapes, its script stays text inside the element
        assertThat(globalDigested(page)).contains(HOSTILE_GLOBAL + HOSTILE_ELEMENT + HeadLines.skipLink(site.home));
        assertThat(page)
                .contains("<div class=\"wp-block-group is-style-bad is-layout-constrained"
                        + " wp-block-group-is-layout-constrained is-style-bad--1\">");
        // one end tag per style element, and no script element outside the style text
        assertThat(count(page, "</style")).isEqualTo(count(page, "<style"));
        String outside = page.replace(HOSTILE_ELEMENT, "");
        assertThat(outside).doesNotContain("alert(").doesNotContain("<script>");
    }

    @Test
    void isolatedRenderNeverQueuesTheVariationStyles() throws Exception {
        // a render with no page, so no wp_enqueue_scripts ran: the instance adds its stylesheet to the handle, and
        // nothing queues the handle
        SiteId site = sites().site("qwvarblock").id;
        List<Boolean> seen = inRequest(site, () -> {
            String html = renders.doBlocks(FIRST);
            AssetCollector assets = renders.scope().assets();
            String handle = "block-style-variation-styles";
            return List.of(
                    html.contains(" is-style-qw-card--1 "),
                    !assets.inlineStyles(handle).isEmpty(),
                    assets.styles().contains(handle));
        });
        assertThat(seen).containsExactly(true, true, false);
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

    /** A single post's id and page. */
    record Single(long id, String text) {}

    /** The single page of a new post of 2026-01-05 holding {@code content}. */
    private static String single(PageSites.Site site, String slug, String content) throws Exception {
        return posted(site, slug, content).text();
    }

    /** A new post of 2026-01-05 holding {@code content}, and its single page. */
    private static Single posted(PageSites.Site site, String slug, String content) throws Exception {
        PostId id = site.post(slug, "Styled", content);
        RawHttp.Answer answer = site.get("/2026/01/05/" + slug + "/", "");
        assertThat(answer.status()).isEqualTo(200);
        return new Single(id.value(), answer.text());
    }

    /** The page's head, through {@code </head>}. */
    private static String head(String page) {
        return page.substring(0, page.indexOf("</head>"));
    }

    /**
     * The page with its {@code global-styles} and variation elements written as their digest lines and the font
     * faces' element left out.
     */
    static String digested(String page) {
        return globalDigested(StyleElementDigest.digest(page, VARIATIONS));
    }

    /** The page with its {@code global-styles} element as its digest line and the font faces' element left out. */
    static String globalDigested(String page) {
        return withoutFonts(GlobalStylesDigests.digested(page));
    }

    /** {@code page} without the font faces' element and the line feed after it. */
    private static String withoutFonts(String page) {
        int start = page.indexOf("<style class=\"wp-fonts-local\">");
        if (start < 0) {
            return page;
        }
        int end = page.indexOf("</style>\n", start);
        return end < 0 ? page : page.substring(0, start) + page.substring(end + "</style>\n".length());
    }

    /** The class attributes holding {@code is-style-}, in page order. */
    private static List<String> classes(String page) {
        List<String> out = new ArrayList<>();
        Matcher matcher = Pattern.compile("class=\"([^\"]*is-style-[^\"]*)\"").matcher(page);
        while (matcher.find()) {
            out.add(matcher.group(1));
        }
        return out;
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    private static String customCss(String hash) {
        return "<style id=\"wp-block-custom-css-inline-css\">\n:root :where(.wp-custom-css-" + hash + "){color:red}\n"
                + "/*# sourceURL=wp-block-custom-css-inline-css */\n</style>\n";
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
    GlobalStylesResolver resolver;

    @Inject
    BlockRenders renders;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
