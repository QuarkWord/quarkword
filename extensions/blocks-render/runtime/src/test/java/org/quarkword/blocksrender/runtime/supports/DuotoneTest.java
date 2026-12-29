package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.DuotoneHarness;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.lib.wpthemejson.DuotoneRoot;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;

/**
 * The duotone support: the render filter's classes and the three collections it records (block rules,
 * used presets, SVG filters), the classic image fix-up, the editor settings and the output steps WordPress runs at
 * the end of a page. The verification items as WordPress 7.1.3 recorded them (bt.jsonl), then php answers settled
 * through the parity driver ({@code supports_render}, {@code supports_call}, {@code after: page_styles}) on the
 * 7.1.3 tree; the wider php comparison is {@code DuotoneCases} in the parity tier.
 */
class DuotoneTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String THEME = "twentytwentyfive";
    private static final String CLASSIC = "qwclassic";
    private static final String IMAGE = "<figure class=\"wp-block-image\"><img src=\"a.jpg\"/></figure>";

    @BeforeEach
    void noExtras() {
        SupportTestBlocks.extra = JSON.createObjectNode();
    }

    /** A render inside one scope: the HTML, the duotone collections as the driver reports them, the stored CSS. */
    record Rendered(String html, ObjectNode duotone, String css, RenderScope scope) {}

    static Rendered render(String theme, String markup, ObjectNode setup) {
        return ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            if (setup != null) {
                DuotoneHarness.installThemeJson(scope, theme, setup);
            }
            String html = SupportsPipelines.doBlocks(theme, markup);
            String css = StyleEngine.stylesheetFromContext(
                    scope.styleStores(),
                    "block-supports",
                    StylesheetOptions.defaults().withPrettify(false));
            return new Rendered(html, DuotoneHarness.collected(scope), css, scope);
        });
    }

    static String image(String duotoneJson) {
        return "<!-- wp:image {\"style\":{\"color\":{\"duotone\":" + duotoneJson + "}}} -->" + IMAGE
                + "<!-- /wp:image -->";
    }

    static Stream<Integer> items() {
        return Stream.concat(IntStream.rangeClosed(68, 82).boxed(), Stream.of(85));
    }

    /** The HTML, the duotone collections (SVG text exact) and no stored CSS while rendering. */
    @ParameterizedTest(name = "BT-G{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(int g) {
        JsonNode item = ReaderItems.readerD(g);
        assertThat(item.path("theme").asText()).isEqualTo(THEME);
        ObjectNode setup = item.get("setup") instanceof ObjectNode o ? o : null;
        Rendered out = render(THEME, item.path("markup").asText(), setup);
        assertThat(out.html())
                .as("BT-G" + g + ": " + item.path("title").asText())
                .isEqualTo(item.path("html").asText());
        assertThat(out.duotone()).as("BT-G" + g + " duotone").isEqualTo(item.get("duotone"));
        assertThat(out.css())
                .as("BT-G" + g + " stored CSS")
                .isEqualTo(item.path("css").asText());
    }

    /** The editor settings carry every preset's SVG filter and the custom properties of all of them. */
    @Test
    void editorSettingsCarryEveryPreset() {
        JsonNode recorded = ReaderItems.readerD(83).path("result");
        DuotonePresets presets = ScopeAccess.run(() -> DuotonePresets.of(SettingsSnapshot.of(
                ScopeAccess.current(), ThemeFixture.load(THEME).globalSettings())));
        ObjectNode settings = presets.editorSettings(JSON.createObjectNode(), false);
        JsonNode styles = settings.path("styles");
        assertThat(List.of(
                        styles.path(0).path("__unstableType").asText(),
                        styles.path(1).path("__unstableType").asText()))
                .containsExactly("svgs", "presets");
        assertThat(recorded.path("types").toString()).isEqualTo("[\"svgs\",\"presets\"]");
        assertThat(styles.path(1).path("css").asText())
                .isEqualTo(recorded.path("css").asText());
        assertThat(styles.path(0).path("isGlobalStyles").asBoolean(true)).isFalse();
        // php: the eight SVG filters in table order, 0 and 0.49803921568627 for dark grayscale's #7f7f7f
        String assets = styles.path(0).path("assets").asText();
        assertThat(count(assets, "<svg ")).isEqualTo(8);
        assertThat(assets)
                .startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\"")
                .contains("<filter id=\"wp-duotone-dark-grayscale\">")
                .contains("tableValues=\"0 0.49803921568627\"");
        // php: settings with styles keep them and gain two entries; other keys stay
        ObjectNode given = (ObjectNode) json("{\"styles\":[{\"css\":\"x\"}],\"other\":1}");
        ObjectNode changed = presets.editorSettings(given, false);
        assertThat(changed.path("styles")).hasSize(3);
        assertThat(changed.path("other").asInt()).isEqualTo(1);
        assertThat(given.path("styles")).hasSize(1);
    }

    /** bt-168 (classic) and bt-169 (block theme): the image fix-up moves a wp-duotone class to the wrapper div. */
    @Test
    void classicImageFixUpMovesTheClass() {
        JsonNode classic = ReaderItems.readerD(168);
        assertThat(classic.path("theme").asText()).isEqualTo(CLASSIC);
        assertThat(render(CLASSIC, classic.path("markup").asText(), null).html())
                .isEqualTo(classic.path("html").asText());
        JsonNode block = ReaderItems.readerD(169);
        assertThat(render(THEME, block.path("markup").asText(), null).html())
                .isEqualTo(block.path("html").asText());
        // php (qwclassic): the first div with the class, the next tag's first class starting with wp-duotone, closers
        // skipped, the class removed from the inner tag whole
        String[][] rows = {
            {
                "<p>x</p><div class=\"wp-block-image\"><figure class=\"a wp-duotone-1 wp-duotone-2\"><img src=\"a.jpg\"/></figure></div>",
                "<p>x</p><div class=\"wp-block-image wp-duotone-1\"><figure class=\"a wp-duotone-2\"><img src=\"a.jpg\"/></figure></div>"
            },
            {
                "<div class=\"wp-block-image\"></div><figure class=\"wp-duotone-q\"><img src=\"a.jpg\"/></figure>",
                "<div class=\"wp-block-image wp-duotone-q\"></div><figure ><img src=\"a.jpg\"/></figure>"
            },
            {
                "<div class=\"wp-block-image\">text<span class=\"wp-duotone wp-duotonez\">x</span><img src=\"a.jpg\"/></div>",
                "<div class=\"wp-block-image wp-duotone\">text<span class=\"wp-duotonez\">x</span><img src=\"a.jpg\"/></div>"
            },
            {
                "<div class=\"wp-block-image\"><figure class=\"xwp-duotone-a b\"><img src=\"a.jpg\"/></figure></div>",
                "<div class=\"wp-block-image\"><figure class=\"xwp-duotone-a b\"><img src=\"a.jpg\"/></figure></div>"
            },
            {
                "<DIV CLASS=\"wp-block-image\"><figure class=\"WP-DUOTONE-A wp-duotone-b\"><img src=\"a.jpg\"/></figure></DIV>",
                "<DIV class=\"wp-block-image wp-duotone-b\"><figure class=\"WP-DUOTONE-A\"><img src=\"a.jpg\"/></figure></DIV>"
            },
            {
                "<div class=\"wp-block-imagex\"><figure class=\"wp-duotone-a\"><img src=\"a.jpg\"/></figure></div><div class=\"wp-block-image\"><figure class=\"wp-duotone-c\"></figure></div>",
                "<div class=\"wp-block-imagex\"><figure class=\"wp-duotone-a\"><img src=\"a.jpg\"/></figure></div><div class=\"wp-block-image wp-duotone-c\"><figure ></figure></div>"
            },
            {
                "<div class=\"wp-block-image\"><figure class=\"wp-duotone-a\" class=\"wp-duotone-z\"><img src=\"a.jpg\"/></figure></div>",
                "<div class=\"wp-block-image wp-duotone-a\"><figure  ><img src=\"a.jpg\"/></figure></div>"
            },
            {
                "<div class=\"wp-block-image\"><figure class=\"&#x77;p-duotone-e\"><img src=\"a.jpg\"/></figure></div>",
                "<div class=\"wp-block-image wp-duotone-e\"><figure ><img src=\"a.jpg\"/></figure></div>"
            },
            {
                "<div class=\"wp-block-image\"><img src=\"a.jpg\"/></div>",
                "<div class=\"wp-block-image\"><img src=\"a.jpg\"/></div>"
            },
        };
        for (String[] row : rows) {
            String markup = "<!-- wp:image -->" + row[0] + "<!-- /wp:image -->";
            assertThat(render(CLASSIC, markup, null).html()).as(row[0]).isEqualTo(row[1]);
            assertThat(render(THEME, markup, null).html())
                    .as("block theme " + row[0])
                    .isEqualTo(row[0]);
        }
    }

    /**
     * php ({@code twentytwentyfive}): the preset slug is the leftmost {@code var:preset|duotone|} run of
     * non-white-space characters or {@code var(--wp--preset--duotone--} run up to its last {@code )}; anything else
     * is a CSS value with a unique id.
     */
    @Test
    void presetSlugForms() {
        String[][] rows = {
            {"xvar:preset|duotone|grayscale", "wp-duotone-grayscale"},
            {"var:preset|duotone|grayscale junk", "wp-duotone-grayscale"},
            {"var:preset|duotone|", "wp-duotone-varpresetduotone-1"},
            {"var:preset|duotone| grayscale", "wp-duotone-varpresetduotonegrayscale-1"},
            {"VAR:preset|duotone|grayscale", "wp-duotone-varpresetduotonegrayscale-1"},
            {"var(--wp--preset--duotone--grayscale) x", "wp-duotone-grayscale"},
            {"var(--wp--preset--duotone--gray scale)", "wp-duotone-var--wp--preset--duotone--grayscale-1"},
            {"var(--wp--preset--duotone--)", "wp-duotone-var--wp--preset--duotone---1"},
            {"var(--wp--preset--duotone--grayscale))", "wp-duotone-var--wp--preset--duotone--grayscale-1"},
            {"var(--wp--preset--duotone--grayscale)var:preset|duotone|midnight", "wp-duotone-grayscale"},
            {"var:preset|duotone|midnight var(--wp--preset--duotone--grayscale)", "wp-duotone-midnight"},
            {"var:preset|duotone|grayscale\u00a0x", "wp-duotone-varpresetduotonegrayscalex-1"},
            {"var:preset|duotone|grayscale\u000bx", "wp-duotone-grayscale"},
            {"var:preset|duotone|grayscale\u0085x", "wp-duotone-varpresetduotonegrayscalex-1"},
            {"0", "wp-duotone-0-1"},
        };
        for (String[] row : rows) {
            Rendered out = render(THEME, image(JSON.valueToTree(row[0]).toString()), null);
            assertThat(out.html()).as(row[0]).isEqualTo(IMAGE.replace("wp-block-image", "wp-block-image " + row[1]));
        }
    }

    /**
     * php ({@code twentytwentyfive}): arrays (lists and objects, empty ones too) are colours joined by dashes with
     * their values as PHP writes them; a number or boolean adds the empty class and records nothing; null is unset.
     */
    @Test
    void valueKinds() {
        String[][] rows = {
            {"[]", "<figure class=\"wp-block-image wp-duotone--1\">"},
            {"{}", "<figure class=\"wp-block-image wp-duotone--1\">"},
            {"{\"a\":\"#000\",\"b\":\"#fff\"}", "<figure class=\"wp-block-image wp-duotone-000-fff-1\">"},
            {"[1,2]", "<figure class=\"wp-block-image wp-duotone-1-2-1\">"},
            {"[\"#000\",null]", "<figure class=\"wp-block-image wp-duotone-000--1\">"},
            {
                "[1.5,true,false,null,-0.0,1e20,\"#FFF\"]",
                "<figure class=\"wp-block-image wp-duotone-15-1----0-10e20-fff-1\">"
            },
            {"true", "<figure class=\"wp-block-image \">"},
            {"false", "<figure class=\"wp-block-image \">"},
            {"0", "<figure class=\"wp-block-image \">"},
            {"1.5", "<figure class=\"wp-block-image \">"},
            {"null", "<figure class=\"wp-block-image\">"},
        };
        for (String[] row : rows) {
            Rendered out = render(THEME, image(row[0]), null);
            assertThat(out.html()).as(row[0]).startsWith(row[1]);
        }
        assertThat(render(THEME, image("true"), null).duotone()).isEmpty();
        // the empty class on other first tags (php): no class attribute stays without one, an empty one goes away,
        // a value ending in white space is kept as it is
        String[][] tags = {
            {"<figure><img src=\"a.jpg\"/></figure>", "<figure><img src=\"a.jpg\"/></figure>"},
            {"<figure class=\"\"><img src=\"a.jpg\"/></figure>", "<figure ><img src=\"a.jpg\"/></figure>"},
            {
                "<figure class=\"a  b \"><img src=\"a.jpg\"/></figure>",
                "<figure class=\"a  b \"><img src=\"a.jpg\"/></figure>"
            },
            {"<figure class><img src=\"a.jpg\"/></figure>", "<figure ><img src=\"a.jpg\"/></figure>"},
        };
        for (String[] tag : tags) {
            String markup = "<!-- wp:image {\"style\":{\"color\":{\"duotone\":5}}} -->" + tag[0] + "<!-- /wp:image -->";
            assertThat(render(THEME, markup, null).html()).as(tag[0]).isEqualTo(tag[1]);
        }
    }

    /**
     * A colour that is an array: PHP writes it as {@code Array} in the class (php, through {@code do_blocks}) and then
     * stops with a type error when it builds the SVG filter; here the colour is left out of the SVG (README D37).
     */
    @Test
    void anArrayColourIsWrittenAsArray() {
        assertThat(render(THEME, image("[[\"#000\"]]"), null).html())
                .isEqualTo(IMAGE.replace("wp-block-image", "wp-block-image wp-duotone-array-1"));
        Rendered out = render(THEME, image("[\"#000\",{\"a\":1}]"), null);
        assertThat(out.html()).isEqualTo(IMAGE.replace("wp-block-image", "wp-block-image wp-duotone-000-array-1"));
        assertThat(out.duotone().path("svg").asText()).contains("tableValues=\"0\"");
    }

    /**
     * In one scope: equal colour arrays on two renders of one request take ids 1 and 2, and the
     * collections hold both; a preset used twice is one SVG filter and one custom property.
     */
    @Test
    void idsAndCollectionsContinueInOneScope() {
        String markup = image("[\"#111111\",\"#eeeeee\"]") + image("\"var:preset|duotone|midnight\"");
        ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            assertThat(SupportsPipelines.doBlocks(THEME, markup)).contains("wp-duotone-111111-eeeeee-1");
            assertThat(SupportsPipelines.doBlocks(THEME, markup)).contains("wp-duotone-111111-eeeeee-2");
            DuotoneState state = DuotoneState.of(scope);
            assertThat(state.rules()).hasSize(4);
            assertThat(state.filters().keySet())
                    .containsExactly("wp-duotone-111111-eeeeee-1", "wp-duotone-midnight", "wp-duotone-111111-eeeeee-2");
            assertThat(state.presetsCss())
                    .isEqualTo(":root{--wp--preset--duotone--midnight:url(#wp-duotone-midnight);}");
            return null;
        });
    }

    /**
     * bt-166 (classic theme): at the end of the page the SVG filters go to the footer markup in first-use order and
     * {@code core-block-supports-duotone} is queued with the used presets' custom properties and the rules'
     * stylesheet, exactly as WordPress prints the handle (the recorded footer text of the item).
     */
    @Test
    void classicPageFooterAssets() {
        JsonNode item = ReaderItems.readerD(166);
        footer(CLASSIC, item.path("markup").asText(), false, (scope) -> {
            String printed = scope.assets().printStoredStyles();
            assertThat(printed)
                    .contains("<style id=\"core-block-supports-duotone-inline-css\">\n"
                            + recordedInline(item.path("after_out").asText(), "core-block-supports-duotone")
                            + "\n</style>\n");
            assertThat(scope.assets().footerMarkup()).hasSize(2);
            assertThat(scope.assets().footerMarkup().get(0)).contains("<filter id=\"wp-duotone-grayscale\">");
            assertThat(scope.assets().footerMarkup().get(1)).contains("<filter id=\"wp-duotone-000000-ff0000-1\">");
        });
        // php (qwclassic, page_styles): custom colours only queue the rules; nothing duotone queues nothing
        footer(
                CLASSIC,
                image("[\"#000\",\"#fff\"]"),
                false,
                (scope) -> assertThat(scope.assets().printStoredStyles())
                        .contains("<style id=\"core-block-supports-duotone-inline-css\">\n"
                                + ".wp-duotone-000-fff-1.wp-block-image img, .wp-duotone-000-fff-1.wp-block-image"
                                + " .components-placeholder{filter:url(#wp-duotone-000-fff-1);}\n"
                                + "/*# sourceURL=core-block-supports-duotone-inline-css */\n</style>\n"));
        footer(CLASSIC, image("5"), false, (scope) -> {
            assertThat(scope.assets().printStoredStyles()).doesNotContain("duotone");
            assertThat(scope.assets().footerMarkup()).isEmpty();
        });
        // php (qwclassic, QW_SCRIPT_DEBUG): the stylesheet is prettified, the SVG kept unminified
        footer(CLASSIC, image("\"var:preset|duotone|midnight\""), true, (scope) -> {
            assertThat(scope.assets().printStoredStyles())
                    .contains("<style id=\"core-block-supports-duotone-inline-css\">\n"
                            + ":root{--wp--preset--duotone--midnight:url(#wp-duotone-midnight);}\n"
                            + ".wp-duotone-midnight.wp-block-image img,\n"
                            + ".wp-duotone-midnight.wp-block-image .components-placeholder {\n"
                            + "\tfilter: var(--wp--preset--duotone--midnight);\n}\n\n"
                            + "/*# sourceURL=core-block-supports-duotone-inline-css */\n</style>\n");
            assertThat(scope.assets().footerMarkup().get(0)).startsWith("\n\t\t<svg\n\t\t\txmlns=");
        });
    }

    /**
     * bt-165 (block theme): no duotone handle; the rules join the {@code block-supports} store after the rules stored
     * while rendering (the recorded head text of the item); the SVG filters go to the footer.
     */
    @Test
    void blockThemePageAssets() {
        JsonNode item = ReaderItems.readerD(165);
        footer(THEME, item.path("markup").asText(), false, (scope) -> {
            DuotoneState.of(scope).storeBlockRules(scope.styleStores());
            String css = StyleEngine.stylesheetFromContext(
                    scope.styleStores(),
                    "block-supports",
                    StylesheetOptions.defaults().withPrettify(false));
            assertThat(css + "\n/*# sourceURL=core-block-supports-inline-css */")
                    .isEqualTo(recordedInline(item.path("after_out").asText(), "core-block-supports"));
            assertThat(scope.assets().printStoredStyles()).doesNotContain("core-block-supports-duotone");
            assertThat(scope.assets().footerMarkup()).hasSize(2);
            // the global-styles custom properties (WordPress appends them to global-styles; the theme module does)
            assertThat(DuotoneState.of(scope).presetsCss())
                    .isEqualTo(":root{--wp--preset--duotone--grayscale:url(#wp-duotone-grayscale);}");
        });
    }

    /** The SVG of WordPress's unminified template (php with {@code SCRIPT_DEBUG}), the id attribute-escaped. */
    @Test
    void unminifiedSvg() {
        assertThat(DuotoneSvg.markup("wp-duotone-x\"<", List.of("#000", "#fff"), true))
                .isEqualTo(
                        "\n\t\t<svg\n\t\t\txmlns=\"http://www.w3.org/2000/svg\"\n\t\t\tviewBox=\"0 0 0 0\"\n\t\t\twidth=\"0\""
                                + "\n\t\t\theight=\"0\"\n\t\t\tfocusable=\"false\"\n\t\t\trole=\"none\"\n\t\t\tstyle=\"visibility:"
                                + " hidden; position: absolute; left: -9999px; overflow: hidden;\"\n\t\t>\n\t\t\t<defs>\n\t\t\t\t"
                                + "<filter id=\"wp-duotone-x&quot;&lt;\">\n\t\t\t\t\t<feColorMatrix\n\t\t\t\t\t\tcolor-interpolation"
                                + "-filters=\"sRGB\"\n\t\t\t\t\t\ttype=\"matrix\"\n\t\t\t\t\t\tvalues=\"\n\t\t\t\t\t\t\t.299 .587 .114 0 0"
                                + "\n\t\t\t\t\t\t\t.299 .587 .114 0 0\n\t\t\t\t\t\t\t.299 .587 .114 0 0\n\t\t\t\t\t\t\t.299 .587 .114 0 0"
                                + "\n\t\t\t\t\t\t\"\n\t\t\t\t\t/>\n\t\t\t\t\t<feComponentTransfer color-interpolation-filters=\"sRGB\" >"
                                + "\n\t\t\t\t\t\t<feFuncR type=\"table\" tableValues=\"0 1\" />\n\t\t\t\t\t\t<feFuncG type=\"table\""
                                + " tableValues=\"0 1\" />\n\t\t\t\t\t\t<feFuncB type=\"table\" tableValues=\"0 1\" />\n\t\t\t\t\t\t"
                                + "<feFuncA type=\"table\" tableValues=\"1 1\" />\n\t\t\t\t\t</feComponentTransfer>\n\t\t\t\t\t"
                                + "<feComposite in2=\"SourceGraphic\" operator=\"in\" />\n\t\t\t\t</filter>\n\t\t\t</defs>\n\t\t</svg>"
                                + "\n\n\t\t");
        assertThat(DuotoneSvg.markup("wp-duotone-x\"<", List.of("#000", "#fff")))
                .contains("<filter id=\"wp-duotone-x&quot;&lt;\">")
                .startsWith("<svg xmlns=")
                .endsWith("</filter></defs></svg>");
    }

    /**
     * php ({@code twentytwentyfive}, a theme.json preset list, WordPress's merged {@code color.duotone} installed): a
     * preset's id is the kebab case of its slug, so {@code myPreset} is not found by its own slug; a later preset with
     * the same id takes the earlier one's place; text colours are the custom property's value.
     */
    @Test
    void themePresets() {
        ObjectNode setup = (ObjectNode) json("{\"qwDuotoneSettings\":{\"default\":[{\"name\":\"Grayscale\","
                + "\"colors\":[\"#000000\",\"#ffffff\"],\"slug\":\"grayscale\"}],\"theme\":[{\"slug\":\"myPreset\","
                + "\"colors\":[\"#000\",\"#fff\"]},{\"slug\":\"grayscale\",\"colors\":\"url(#x)\"},"
                + "{\"slug\":\"my-preset\",\"colors\":[\"#123456\"]}]}}");
        Rendered out = render(
                THEME,
                image("\"var:preset|duotone|myPreset\"")
                        + image("\"var:preset|duotone|my-preset\"")
                        + image("\"var:preset|duotone|grayscale\""),
                setup);
        assertThat(out.html())
                .contains("wp-duotone-varpresetduotonemypreset-1")
                .contains("class=\"wp-block-image wp-duotone-my-preset\"")
                .contains("class=\"wp-block-image wp-duotone-grayscale\"");
        assertThat(out.duotone().path("presets").asText())
                .isEqualTo(":root{--wp--preset--duotone--my-preset:url(#wp-duotone-my-preset);"
                        + "--wp--preset--duotone--grayscale:url(#x);}");
        // php: a preset with the empty slug makes every text that names no preset a preset reference
        ObjectNode empty =
                (ObjectNode) json("{\"qwDuotoneSettings\":{\"theme\":[{\"slug\":\"\",\"colors\":[\"#111\"]}]}}");
        Rendered unset = render(THEME, image("\"x\""), empty);
        assertThat(unset.html()).isEqualTo(IMAGE.replace("wp-block-image", "wp-block-image wp-duotone-"));
        assertThat(unset.duotone().path("css").asText())
                .isEqualTo(".wp-duotone-.wp-block-image img, .wp-duotone-.wp-block-image .components-placeholder"
                        + "{filter:var(--wp--preset--duotone--);}");
        assertThat(unset.duotone().path("presets").asText())
                .isEqualTo(":root{--wp--preset--duotone--:url(#wp-duotone-);}");
    }

    /** A block theme fixture with a theme.json; the classic {@link #CLASSIC} has none. */
    private static final String BLOCK = "block";

    /** The user's duotone presets of the probe: one with the empty slug, one whose slug is not in kebab case. */
    private static final String USER_PRESETS =
            "[{\"name\":\"Blank\",\"slug\":\"\",\"colors\":[\"#0a0a0a\",\"#fafafa\"]},"
                    + "{\"name\":\"Ink\",\"slug\":\"Qw_Ink\",\"colors\":[\"#101010\",\"#f0f0f0\"]}]";

    private static final String INK_ROOT = ":root{--wp--preset--duotone--Qw_Ink:url(#wp-duotone-qw-ink);}";
    private static final String BLANK_ROOT = ":root{--wp--preset--duotone--:url(#wp-duotone-);}";
    private static final String TYPE_STYLE = "var:preset|duotone|qw-ink";

    /** What one page marked: the HTML, the used presets' custom properties and the styles printed at its end. */
    record Marked(String html, String presetsCss, String printed, int rules) {}

    /**
     * Renders {@code markup} on {@code theme} with the fixture's default presets and the user's {@link #USER_PRESETS}
     * merged (as WordPress merged them: default, then custom), the image type's global-styles duotone when
     * {@code typeDuotone} is given, then runs the end-of-page duotone step.
     */
    static Marked marked(String theme, String markup, String typeDuotone) {
        ObjectNode duotone = ThemeFixture.load(theme)
                .globalSettings()
                .settings()
                .path("color")
                .path("duotone")
                .deepCopy();
        duotone.set("custom", json(USER_PRESETS));
        return marked(theme, markup, duotone, typeDuotone);
    }

    static Marked marked(String theme, String markup, JsonNode duotone, String typeDuotone) {
        ObjectNode setup = JSON.createObjectNode();
        setup.set("qwDuotoneSettings", duotone);
        if (typeDuotone != null) {
            setup.putObject("themeJson")
                    .putObject("styles")
                    .putObject("blocks")
                    .putObject("core/image")
                    .putObject("filter")
                    .put("duotone", typeDuotone);
        }
        return ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            DuotoneHarness.installThemeJson(scope, theme, setup);
            String html = SupportsPipelines.doBlocks(theme, markup);
            DuotoneState state = DuotoneState.of(scope);
            boolean hasThemeJson = ThemeFixture.load(theme).globalSettings().themeHasThemeJson();
            state.footerAssets(scope.assets(), hasThemeJson, false);
            return new Marked(
                    html,
                    state.presetsCss(),
                    scope.assets().printStoredStyles(),
                    state.rules().size());
        });
    }

    /**
     * The presets {@code markup} marks used, as WordPress printed them: on a block theme the {@code :root} rule it
     * appends to {@code global-styles} ({@code ""} for none) and no duotone handle; on a classic theme without a
     * theme.json the same rule as the first item of {@code core-block-supports-duotone}, or no {@code :root} at all.
     */
    private static void assertMarks(String markup, String typeDuotone, String root) {
        Marked block = marked(BLOCK, markup, typeDuotone);
        assertThat(block.presetsCss()).as("block theme: " + markup).isEqualTo(root);
        assertThat(block.printed()).as("block theme: " + markup).doesNotContain(DuotoneState.HANDLE);
        Marked classic = marked(CLASSIC, markup, typeDuotone);
        assertThat(classic.presetsCss()).as("classic: " + markup).isEqualTo(root);
        if (root.isEmpty()) {
            assertThat(classic.printed()).as("classic: " + markup).doesNotContain(":root{");
        } else {
            assertThat(classic.printed())
                    .as("classic: " + markup)
                    .contains("<style id=\"core-block-supports-duotone-inline-css\">\n" + root + "\n");
        }
    }

    /**
     * php (an own block theme and an own classic theme, the user's presets above): both preset forms find the preset
     * by the kebab case of its slug, and its custom property keeps the slug as the preset writes it; that slug as
     * written finds nothing and is a plain CSS value.
     */
    @Test
    void ha60PresetFromAttributeIsMarked() {
        assertMarks(image("\"var:preset|duotone|qw-ink\""), null, INK_ROOT);
        assertMarks(image("\"var(--wp--preset--duotone--qw-ink)\""), null, INK_ROOT);
        assertThat(marked(BLOCK, image("\"var(--wp--preset--duotone--qw-ink)\""), null)
                        .html())
                .isEqualTo(IMAGE.replace("wp-block-image", "wp-block-image wp-duotone-qw-ink"));
        assertMarks(image("\"var:preset|duotone|Qw_Ink\""), null, "");
        assertThat(marked(BLOCK, image("\"var:preset|duotone|Qw_Ink\""), null).html())
                .contains("wp-duotone-varpresetduotoneqw_ink-");
    }

    /** php: an image without the attribute takes the preset its type's global styles name, and marks it. */
    @Test
    void ha60PresetFromTheTypesGlobalStyleIsMarked() {
        String plain = "<!-- wp:image -->" + IMAGE + "<!-- /wp:image -->";
        assertMarks(plain, TYPE_STYLE, INK_ROOT);
        assertThat(marked(BLOCK, plain, TYPE_STYLE).html())
                .isEqualTo(IMAGE.replace("wp-block-image", "wp-block-image wp-duotone-qw-ink"));
        assertMarks(plain, null, "");
    }

    /**
     * php: {@code unset} names no preset, so it is the empty-slug preset's reference and marks it; a raw colour list
     * marks nothing, even when the empty-slug preset exists; marks keep first-use order.
     */
    @Test
    void ha60UnsetMarksTheSluglessKeyAndRawColoursNothing() {
        assertMarks(image("\"unset\""), null, BLANK_ROOT);
        assertThat(marked(BLOCK, image("\"unset\""), null).html())
                .isEqualTo(IMAGE.replace("wp-block-image", "wp-block-image wp-duotone-"));
        assertMarks(image("[\"#000000\",\"#ffffff\"]"), null, "");
        assertMarks(
                image("\"unset\"") + image("\"var:preset|duotone|qw-ink\"") + image("[\"#000000\",\"#ffffff\"]"),
                null,
                ":root{--wp--preset--duotone--:url(#wp-duotone-);"
                        + "--wp--preset--duotone--Qw_Ink:url(#wp-duotone-qw-ink);}");
        assertMarks(
                image("\"var:preset|duotone|qw-ink\"") + image("\"unset\""),
                null,
                ":root{--wp--preset--duotone--Qw_Ink:url(#wp-duotone-qw-ink);"
                        + "--wp--preset--duotone--:url(#wp-duotone-);}");
    }

    /** php: a block whose type has no duotone support (a paragraph) gets no class, no rule and marks nothing. */
    @Test
    void ha60UnsupportedBlocksMarkNothing() {
        String paragraph =
                "<!-- wp:paragraph {\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|qw-ink\"}}} -->\n<p>x</p>\n"
                        + "<!-- /wp:paragraph -->";
        assertMarks(paragraph, null, "");
        Marked out = marked(BLOCK, paragraph, null);
        assertThat(out.html()).doesNotContain("duotone");
        assertThat(out.rules()).isZero();
        assertThat(marked(CLASSIC, paragraph, null).printed()).doesNotContain(DuotoneState.HANDLE);
    }

    /**
     * The custom properties the renderer collects equal the library's rule for the slugs the blocks referenced, over
     * a merged document the library builds from a theme without presets and the user's presets above.
     */
    @Test
    void presetsCssMatchesTheLibrary() {
        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(List.of(), UnaryOperator.identity());
        ThemeJson merged = environment
                .create(json("{\"version\":3}"), Origin.THEME)
                .merge(environment.create(
                        json("{\"version\":3,\"settings\":{\"color\":{\"duotone\":" + USER_PRESETS + "}}}"),
                        Origin.CUSTOM));
        JsonNode duotone = merged.settings().path("color").path("duotone");
        assertThat(duotone.path("custom")).hasSize(2);
        Object[][] rows = {
            {image("\"var:preset|duotone|qw-ink\""), List.of("qw-ink")},
            {image("\"var(--wp--preset--duotone--qw-ink)\""), List.of("qw-ink")},
            {image("\"unset\""), List.of("")},
            {image("\"var:preset|duotone|Qw_Ink\""), List.of("Qw_Ink")},
            {image("[\"#000000\",\"#ffffff\"]"), List.of()},
            {image("\"unset\"") + image("\"var:preset|duotone|qw-ink\"") + image("\"unset\""), List.of("", "qw-ink", "")
            },
        };
        for (Object[] row : rows) {
            String markup = (String) row[0];
            @SuppressWarnings("unchecked")
            List<String> slugs = (List<String>) row[1];
            String library = DuotoneRoot.css(merged, slugs);
            assertThat(marked(BLOCK, markup, duotone, null).presetsCss())
                    .as(markup)
                    .isEqualTo(library);
            assertThat(marked(CLASSIC, markup, duotone, null).presetsCss())
                    .as(markup)
                    .isEqualTo(library);
        }
        assertThat(DuotoneRoot.css(merged, List.of("qw-ink"))).isEqualTo(INK_ROOT);
        assertThat(marked(BLOCK, "<!-- wp:image -->" + IMAGE + "<!-- /wp:image -->", duotone, TYPE_STYLE)
                        .presetsCss())
                .isEqualTo(DuotoneRoot.css(merged, List.of("qw-ink")));
    }

    private static void footer(String theme, String markup, boolean scriptDebug, Consumer<RenderScope> check) {
        ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            SupportsPipelines.doBlocks(theme, markup);
            boolean hasThemeJson = ThemeFixture.load(theme).globalSettings().themeHasThemeJson();
            DuotoneState.of(scope).footerAssets(scope.assets(), hasThemeJson, scriptDebug);
            check.accept(scope);
            return null;
        });
    }

    /** The inline CSS of {@code handle} in the recorded {@code page_styles} text, with its {@code sourceURL} line. */
    private static String recordedInline(String pageStyles, String handle) {
        String marker = " #" + handle + "-inline-css: ";
        int at = pageStyles.indexOf(marker);
        assertThat(at).as(handle + " in the recorded page styles").isGreaterThanOrEqualTo(0);
        String end = "/*# sourceURL=" + handle + "-inline-css */";
        int stop = pageStyles.indexOf(end, at);
        return pageStyles.substring(at + marker.length(), stop + end.length());
    }

    private static int count(String text, String part) {
        int n = 0;
        int at = text.indexOf(part);
        while (at >= 0) {
            n++;
            at = text.indexOf(part, at + 1);
        }
        return n;
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
