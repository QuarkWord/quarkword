package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.LibraryVariationCss;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.blocksrender.supports.BlockStyleVariationCss;

/**
 * The block style variation support: the names in a class string, the {@code ref} resolution, the
 * {@code render_block_data} filter that takes an instance number and asks the {@link BlockStyleVariationCss} bean for
 * the instance's stylesheet, and the {@code render_block} filter that copies the instance class. The verification
 * items as WordPress 7.1.3 recorded them (bt.jsonl, Twenty Twenty-Five): those whose CSS WordPress renders from
 * theme.json run with a recording bean that answers WordPress's recorded CSS and pins what the filter hands it, and
 * through the shared pipelines, whose bean writes the stylesheet with the theme.json library; with the shipped
 * {@link NoVariationCss} the same blocks get no class but still take their number (README D33). Other
 * inputs were settled with php through the parity driver.
 */
class VariationsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String THEME = "twentytwentyfive";
    private static final String HANDLE = "block-style-variation-styles";

    @BeforeEach
    void noExtras() {
        SupportTestBlocks.extra = JSON.createObjectNode();
    }

    /** A bean that answers fixed CSS by variation name and records every call. */
    static final class Recording implements BlockStyleVariationCss {
        final Map<String, String> answers = new LinkedHashMap<>();
        final List<List<Object>> calls = new ArrayList<>();

        Recording answer(String variation, String css) {
            answers.put(variation, css);
            return this;
        }

        @Override
        public String css(
                String blockName,
                String instance,
                JsonNode variation,
                JsonNode elements,
                JsonNode blocks,
                JsonNode viewport) {
            calls.add(List.of(blockName, instance, variation, elements, blocks, viewport));
            String name = instance.substring(0, instance.lastIndexOf("--"));
            return answers.getOrDefault(name, "");
        }
    }

    @ParameterizedTest(name = "BT-G{0}")
    @ValueSource(ints = {102, 103, 107})
    void itemsWithoutVariationStylesRenderAsWordPressRecordedThem(int g) {
        ElementsTest.assertRecorded(
                g,
                SupportsPipelines.page(
                        THEME, ReaderItems.readerD(g).path("markup").asText()));
    }

    /** Item {@code g} through a recording bean answering its recorded CSS for {@code variation}; the bean. */
    private static Recording recordedItem(int g, String variation, Supplier<ObjectNode> styles) {
        JsonNode item = ReaderItems.readerD(g);
        Recording bean = new Recording()
                .answer(variation, item.path("inline").path(HANDLE).asText());
        Pipeline pipeline = SupportsPipelines.pipeline(THEME, bean);
        SupportsPipelines.Page page = ScopeAccess.run(() -> {
            if (styles != null) {
                installStyles(ScopeAccess.current(), styles.get());
            }
            return SupportsPipelines.page(THEME, pipeline, item.path("markup").asText());
        });
        ElementsTest.assertRecorded(g, page);
        return bean;
    }

    /** Makes {@code styles} the scope's merged styles (WordPress merged a theme.json into the theme's for the item). */
    private static void installStyles(RenderScope scope, ObjectNode styles) {
        FixedGlobalSettings theme = ThemeFixture.load(THEME).globalSettings();
        SettingsSnapshot.of(scope, new FixedGlobalSettings(theme.settings(), styles, theme.themeHasThemeJson()));
    }

    private static JsonNode fixtureVariation(String block, String name) {
        return ThemeFixture.load(THEME)
                .globalSettings()
                .styles()
                .path("blocks")
                .path(block)
                .path("variations")
                .path(name);
    }

    /** The call the bean must get for a fixture variation: its styles without elements and blocks, and them. */
    private static List<Object> expectedCall(String block, String instance, JsonNode variation) {
        ObjectNode own = variation.deepCopy();
        JsonNode elements = own.remove("elements");
        JsonNode blocks = own.remove("blocks");
        return List.of(
                block,
                instance,
                own,
                elements == null ? JSON.createObjectNode() : elements,
                blocks == null ? JSON.createObjectNode() : blocks,
                NullNode.getInstance());
    }

    @Test
    void themeSectionStyleOnAGroup() {
        Recording bean = recordedItem(101, "section-1", null);
        assertThat(bean.calls)
                .containsExactly(
                        expectedCall("core/group", "section-1--1", fixtureVariation("core/group", "section-1")));
    }

    @Test
    void theFirstVariationWithStylesWins() {
        Recording bean = recordedItem(104, "section-2", null);
        assertThat(bean.calls)
                .containsExactly(
                        expectedCall("core/group", "section-2--1", fixtureVariation("core/group", "section-2")));
    }

    @Test
    void buttonOutlineAndParagraphAnnotation() {
        assertThat(recordedItem(105, "outline", null).calls)
                .containsExactly(expectedCall("core/button", "outline--1", fixtureVariation("core/button", "outline")));
        assertThat(recordedItem(106, "text-annotation", null).calls)
                .containsExactly(expectedCall(
                        "core/paragraph", "text-annotation--1", fixtureVariation("core/paragraph", "text-annotation")));
    }

    @Test
    void variationWithElementsAndInnerBlocks() throws JsonProcessingException {
        // the item merged this variation into the theme's styles (and registered the style qwv for core/group)
        String qwv = "{\"color\":{\"background\":\"#000000\",\"text\":\"#ffffff\"},"
                + "\"elements\":{\"link\":{\"color\":{\"text\":\"#ffff00\"}}},"
                + "\"blocks\":{\"core/paragraph\":{\"typography\":{\"fontSize\":\"20px\"}}}}";
        Recording bean = recordedItem(110, "qwv", () -> withVariations("core/group", "{\"qwv\":" + qwv + "}"));
        assertThat(bean.calls).containsExactly(expectedCall("core/group", "qwv--1", JSON.readTree(qwv)));
    }

    /** The fixture's styles with {@code variations} (a JSON object) merged into the block's variations. */
    private static ObjectNode withVariations(String block, String variations) {
        ObjectNode styles =
                (ObjectNode) ThemeFixture.load(THEME).globalSettings().styles();
        ObjectNode target = styles.with("blocks").with(block).with("variations");
        try {
            target.setAll((ObjectNode) JSON.readTree(variations));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return styles;
    }

    @Test
    void theShippedBeanGivesNoClassButTakesTheNumber() {
        // README D33: WordPress gives bt-101's group is-style-section-1--1 and its CSS; the number is still taken, so
        // the request's next unique id is the one WordPress gives
        String markup = ReaderItems.readerD(101).path("markup").asText();
        Pipeline shipped = SupportsPipelines.pipeline(THEME, new NoVariationCss());
        String[] out = ScopeAccess.run(() -> new String[] {
            SupportsPipelines.page(THEME, shipped, markup).html(),
            ScopeAccess.current().uniqueId("x-")
        });
        assertThat(out[0])
                .isEqualTo("<div class=\"wp-block-group is-style-section-1 is-layout-flow"
                        + " wp-block-group-is-layout-flow\"><p>a</p></div>");
        assertThat(out[1]).isEqualTo("x-2");
        assertThat(ScopeAccess.run(
                        () -> SupportsPipelines.page(THEME, shipped, markup).inline()))
                .isEmpty();
    }

    @ParameterizedTest(name = "BT-G{0}")
    @ValueSource(ints = {101, 104, 105, 106})
    void libraryInstanceStylesheetsMatchTheRecording(int g) {
        // the shared pipelines write the instance stylesheet as the global styles module does
        ElementsTest.assertRecorded(
                g,
                SupportsPipelines.page(
                        THEME, ReaderItems.readerD(g).path("markup").asText()));
    }

    @Test
    void libraryInstanceOfACaseVariationReadsTheSitesFluidTypography() {
        // bt-110 merges a variation into the theme's styles: its inner paragraph's 20px is fluid on the site's settings
        JsonNode item = ReaderItems.readerD(110);
        JsonNode setup = item.path("setup");
        ObjectNode styles = LibraryVariationCss.of(THEME)
                .stylesWithVariationsOf(setup.path("themeJson"), setup.path("blockStyles"))
                .orElseThrow();
        SupportsPipelines.Page page = ScopeAccess.run(() -> {
            installStyles(ScopeAccess.current(), styles);
            return SupportsPipelines.page(THEME, item.path("markup").asText());
        });
        ElementsTest.assertRecorded(110, page);
    }

    @Test
    void aCaseVariationOfAStyleNobodyRegisteredIsDropped() {
        // without bt-110's registered style the theme's variation is not kept, as WordPress drops it
        JsonNode setup = ReaderItems.readerD(110).path("setup");
        assertThat(LibraryVariationCss.of(THEME)
                        .stylesWithVariationsOf(setup.path("themeJson"), JSON.createObjectNode()))
                .isEmpty();
    }

    @Test
    void theNumberIsTakenWhateverTheCss() {
        // php (themeJson merge, styles registered): a variation with styles takes the next number even when its CSS
        // is empty; only qf renders CSS here, after one of the others
        Map<String, String> variations = new LinkedHashMap<>();
        variations.put("qa", "{\"color\":{\"text\":\"\"}}");
        variations.put("qb", "{\"css\":\"\"}");
        variations.put("qc", "{\"color\":{\"text\":null}}");
        variations.put("qe", "{\"blocks\":{\"core/paragraph\":{\"color\":{\"text\":\"\"}}}}");
        variations.put("qg", "{\"color\":{\"text\":{\"ref\":\"no.such\"}}}");
        StringBuilder all = new StringBuilder("{\"qf\":{\"color\":{\"text\":\"#ff0000\"}}");
        variations.forEach(
                (name, json) -> all.append(",\"").append(name).append("\":").append(json));
        all.append('}');
        String qf =
                "<!-- wp:group {\"className\":\"is-style-qf\"} --><div class=\"wp-block-group\"></div><!-- /wp:group -->";
        String qfCss = ":root :where(.wp-block-group.is-style-qf--2){color: #ff0000;}";
        for (String name : variations.keySet()) {
            Recording bean = new Recording().answer("qf", qfCss);
            Pipeline pipeline = SupportsPipelines.pipeline(THEME, bean);
            SupportsPipelines.Page page = ScopeAccess.run(() -> {
                installStyles(ScopeAccess.current(), withVariations("core/group", all.toString()));
                return SupportsPipelines.page(THEME, pipeline, qf.replace("qf", name) + qf);
            });
            assertThat(page.html())
                    .as(name)
                    .isEqualTo(
                            "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"></div>"
                                    + "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow is-style-qf--2\"></div>");
            assertThat(page.inline()).as(name).containsExactly(Map.entry(HANDLE, qfCss));
        }
        // php: an empty variation, an unknown name and is-style-default take no number
        for (String first : new String[] {"is-style-qempty", "is-style-unknown", "is-style-default"}) {
            Recording bean = new Recording().answer("qf", qfCss.replace("--2", "--1"));
            Pipeline pipeline = SupportsPipelines.pipeline(THEME, bean);
            SupportsPipelines.Page page = ScopeAccess.run(() -> {
                installStyles(
                        ScopeAccess.current(),
                        withVariations("core/group", "{\"qempty\":{},\"qf\":{\"color\":{\"text\":\"#ff0000\"}}}"));
                return SupportsPipelines.page(THEME, pipeline, qf.replace("is-style-qf", first) + qf);
            });
            assertThat(page.html()).as(first).endsWith("is-style-qf--1\"></div>");
        }
    }

    @Test
    void variationNamesFromAClassString() {
        assertThat(SupportsAccess.variationNames(
                        TextNode.valueOf("a is-style-x is-style-default is-style-y-z is-style-defaults b-is-style-q")))
                .isEqualTo(JSON.convertValue(ReaderItems.readerD(108).path("result"), List.class))
                .containsExactly("x", "y-z", "q");
        // php: wp_get_block_style_variation_name_from_class
        Map<String, List<String>> names = new LinkedHashMap<>();
        names.put("is-style-a", List.of("a"));
        names.put("is-style-a b", List.of("a"));
        names.put("is-style-", List.of());
        names.put("is-style--x", List.of("-x"));
        names.put("is-style-Default", List.of("Default"));
        names.put("is-style-defaultx", List.of());
        names.put("is-style-x-default", List.of("x-default"));
        names.put("xis-style-a", List.of());
        names.put("-is-style-a", List.of("a"));
        names.put("_is-style-a", List.of());
        names.put("is-style-a.b", List.of("a.b"));
        names.put("is-style-a.", List.of("a"));
        names.put("is-style-a-", List.of("a"));
        names.put("is-style-a_", List.of("a_"));
        names.put("is-style-é", List.of());
        names.put("is-style-aé", List.of("a"));
        names.put("éis-style-a", List.of("a"));
        names.put("is-style-a\tis-style-b", List.of("a", "b"));
        names.put("is-style-a\u000bb", List.of("a"));
        names.put("is-style-a\fb", List.of("a"));
        names.put("is-style-a b", List.of("a b"));
        names.put("is-style-a--1", List.of("a--1"));
        names.put("is-style-is-style-b", List.of("is-style-b"));
        names.put("is-style-a,is-style-b", List.of("a,is-style-b"));
        names.put("", List.of());
        names.put("IS-STYLE-a", List.of());
        names.put("is-style-a\nis-style-c", List.of("a", "c"));
        names.put("is-style-a\rz", List.of("a"));
        names.put("is-style-a\u0000b", List.of("a\u0000b"));
        names.put("is-style-a b", List.of("a b"));
        names.put("is-style-a!", List.of("a"));
        names.forEach((text, expected) -> assertThat(SupportsAccess.variationNames(TextNode.valueOf(text)))
                .as(text)
                .isEqualTo(expected));
        for (String value : new String[] {"5", "null", "true", "[\"is-style-a\"]", "{\"a\":\"is-style-x\"}"}) {
            try {
                assertThat(SupportsAccess.variationNames(JSON.readTree(value)))
                        .as(value)
                        .isNull();
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static String paragraph(String className) {
        try {
            return SupportsPipelines.page(
                            THEME,
                            "<!-- wp:paragraph {\"className\":" + JSON.writeValueAsString(className)
                                    + "} --><p>a</p><!-- /wp:paragraph -->")
                    .html();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void theInstanceClassIsCopiedFromAnyClassString() {
        // php: the first is-style-<shortest name>--<digits> at word boundaries
        Map<String, String> classes = new LinkedHashMap<>();
        classes.put("is-style-foo--12", "is-style-foo--12");
        classes.put("is-style-a--1--2", "is-style-a--1");
        classes.put("is-style-a--1x", null);
        classes.put("is-style-a--1x is-style-b--2", "is-style-b--2");
        classes.put("is-style-a---1", "is-style-a---1");
        classes.put("is-style---1", null);
        classes.put("is-style-a--", null);
        classes.put("is-style-a--1-", "is-style-a--1");
        classes.put("is-style-a--1.", "is-style-a--1");
        classes.put("xis-style-a--1", null);
        classes.put("-is-style-a--1", "is-style-a--1");
        classes.put("is-style-é--1", "is-style-é--1");
        classes.put("is-style-a b--1", null);
        classes.put("is-style-default--1", "is-style-default--1");
        classes.put("is-style-a--1é", "is-style-a--1");
        classes.put("is-style-a--1_", null);
        classes.put("is-style-a--1\u000bz", "is-style-a--1");
        classes.put("is-style-a--01", "is-style-a--01");
        classes.put("x is-style-q--3 is-style-r--4", "is-style-q--3");
        classes.put("is-style-a--1--x", "is-style-a--1");
        classes.put("is-style-a-b--1", "is-style-a-b--1");
        classes.put("is-style-a--b--3", "is-style-a--b--3");
        classes.put("is-style- --1", "is-style- --1");
        classes.forEach((className, added) -> {
            String start = added == null ? "<p class=\"" : "<p class=\"" + added + " ";
            assertThat(paragraph(className)).as(className).isEqualTo(start + "wp-block-paragraph\">a</p>");
        });
        // php: a className that is not text or is empty, and content that is empty or has no tag, are left alone
        for (String value : new String[] {"5", "true", "\"0\"", "[\"is-style-a--1\"]", "null", "1.5"}) {
            assertThat(SupportsPipelines.page(
                                    THEME,
                                    "<!-- wp:paragraph {\"className\":" + value + "} --><p>a</p><!-- /wp:paragraph -->")
                            .html())
                    .as(value)
                    .isEqualTo("<p class=\"wp-block-paragraph\">a</p>");
        }
        assertThat(SupportsPipelines.page(
                                THEME, "<!-- wp:paragraph {\"className\":\"is-style-a--1\"} --><!-- /wp:paragraph -->")
                        .html())
                .isEmpty();
        assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:paragraph {\"className\":\"is-style-a--1\"} -->text only<!-- /wp:paragraph -->")
                        .html())
                .isEqualTo("text only");
        assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:qw/nope {\"className\":\"is-style-a--1\"} --><div>a</div><!-- /wp:qw/nope -->")
                        .html())
                .isEqualTo("<div class=\"is-style-a--1\">a</div>");
    }

    @Test
    void refValuesResolveAgainstTheMergedData() throws JsonProcessingException {
        JsonNode result = SupportsAccess.resolveRefs(
                JSON.readTree(
                        "{\"color\":{\"text\":{\"ref\":\"styles.color.text\"},\"background\":{\"ref\":\"no.such\"},"
                                + "\"gradient\":{\"ref\":\"\"}}}"),
                JSON.readTree("{\"styles\":{\"color\":{\"text\":\"#123456\"}}}"));
        assertThat(result).isEqualTo(ReaderItems.readerD(109).path("result"));
        // php: wp_resolve_block_style_variation_ref_values (qw_supports_resolve_refs of the parity driver)
        JsonNode root =
                JSON.readTree("{\"styles\":{\"color\":{\"text\":\"#123456\",\"arr\":{\"a\":1},\"n\":null,\"z\":0,"
                        + "\"e\":\"\",\"r\":{\"ref\":\"styles.color.text\"}},\"list\":[\"x\",\"y\"]},"
                        + "\"settings\":{\"a\":{\"b\":\"deep\"}}}");
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("{\"a\":{\"ref\":\"styles.color.text\",\"other\":5}}", "{\"a\":\"#123456\"}");
        cases.put("{\"a\":{\"ref\":\"styles.color.arr\"}}", "{\"a\":{\"a\":1}}");
        cases.put("{\"a\":{\"ref\":\"styles.color.n\"}}", "{}");
        cases.put("{\"a\":{\"ref\":\"styles.color.z\"}}", "{\"a\":0}");
        cases.put("{\"a\":{\"ref\":\"styles.color.e\"}}", "{\"a\":\"\"}");
        cases.put("{\"a\":{\"ref\":\"styles.color.r\"}}", "{\"a\":{\"ref\":\"styles.color.text\"}}");
        cases.put("{\"a\":{\"ref\":5}}", "{}");
        cases.put("{\"a\":{\"ref\":null}}", "{}");
        cases.put("{\"a\":{\"ref\":false}}", "{}");
        cases.put("{\"a\":{\"ref\":true}}", "{}");
        cases.put("{\"a\":{\"ref\":\"styles.list.1\"}}", "{\"a\":\"y\"}");
        cases.put("{\"a\":{\"ref\":\"styles..color\"}}", "{}");
        cases.put("{\"a\":{\"ref\":\"0\"}}", "{}");
        cases.put("{\"a\":{\"b\":{\"c\":{\"ref\":\"settings.a.b\"}}}}", "{\"a\":{\"b\":{\"c\":\"deep\"}}}");
        cases.put("{\"a\":[{\"ref\":\"settings.a.b\"},\"x\"]}", "{\"a\":[\"deep\",\"x\"]}");
        cases.put("{\"ref\":\"settings.a.b\"}", "{\"ref\":\"settings.a.b\"}");
        cases.put("{\"a\":{\"ref\":\"styles.color.text.x\"}}", "{}");
        cases.put(
                "{\"a\":{\"ref\":\"styles.color.text\"},\"b\":{\"ref\":\"nope\"},\"c\":3}",
                "{\"a\":\"#123456\",\"c\":3}");
        cases.put("{\"a\":{\"ref\":\"settings.a\"}}", "{\"a\":{\"b\":\"deep\"}}");
        cases.put("{\"a\":{\"ref\":\"Styles.color.text\"}}", "{}");
        cases.put("{\"a\":[{\"ref\":\"no\"},\"x\"]}", "{\"a\":{\"1\":\"x\"}}");
        cases.put("{\"a\":[\"x\",{\"ref\":\"no\"}]}", "{\"a\":[\"x\"]}");
        cases.put("{\"a\":[[{\"ref\":\"styles.color.text\"}]]}", "{\"a\":[[\"#123456\"]]}");
        for (Map.Entry<String, String> c : cases.entrySet()) {
            assertThat(SupportsAccess.resolveRefs(JSON.readTree(c.getKey()), root))
                    .as(c.getKey())
                    .isEqualTo(JSON.readTree(c.getValue()));
        }
        // README D34: WordPress stops with a type error on an array ref; it is dropped here
        assertThat(SupportsAccess.resolveRefs(JSON.readTree("{\"a\":{\"ref\":[\"x\"]},\"b\":1}"), root))
                .isEqualTo(JSON.readTree("{\"b\":1}"));
    }

    @Test
    @Disabled("M3h: theme.json partial variations register block styles (bt-174) with the theme-styles module")
    void partialVariationsRegisterBlockStyles() {}
}
