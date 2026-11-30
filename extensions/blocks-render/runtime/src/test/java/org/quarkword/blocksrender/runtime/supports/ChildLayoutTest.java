package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;
import org.quarkword.lib.phpserialize.PhpSerialize;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * The child layout (BS28, BS31–BS33) and the parent layout data filter (BS45): the verification items' HTML and
 * stored CSS as WordPress 7.1.3 recorded them, {@code wp_get_child_layout_style_rules} on odd values, and the renders
 * settled with php through the parity driver ({@code supports_render}, {@code supports_call}) on theme {@code block}.
 */
class ChildLayoutTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static Stream<Arguments> items() {
        return LayoutItems.of(new int[] {28}, new int[] {102, 118}, new int[] {182});
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(String g, ReaderItems.Item item) {
        SupportsPipelines.Rendered out = SupportsPipelines.render(item.theme(), item.in());
        assertThat(out.html()).as(g + " html: " + item.desc()).isEqualTo(item.html());
        assertThat(out.css()).as(g + " stored CSS: " + item.desc()).isEqualTo(item.css());
    }

    @Test
    void childHashInputEncoding() {
        // BS-G191: an empty parent layout encodes as PHP's empty array
        JsonNode recorded = ReaderItems.callResult("block", 156);
        ObjectNode input = json("{\"layout\":{\"selfStretch\":\"fill\"},\"parentLayout\":{}}");
        assertThat(WpIds.fromValues(input, "wp-container-content-"))
                .isEqualTo(recorded.get(0).asText());
        assertThat(PhpJsonEncode.encode(input)).isEqualTo(recorded.get(1).asText());
    }

    @Test
    void containerQueryUnitIsSplitOnPhpsNumberText() {
        // BS-G234: "10.50rem" splits on "10.5" into "" and "0rem", which is no unit: rem
        assertThat(rules(".c", "{\"columnSpan\":2}", "{\"minimumColumnWidth\":\"10.50rem\"}", null))
                .isEqualTo(ReaderItems.callResult("block", 199));
    }

    static Stream<Arguments> directCalls() {
        // wp_get_child_layout_style_rules(".c", child, parent[, overrides]) as php answers it on theme block
        String q = "{\"grid-column\":\"1/-1\",\"grid-row\":\"auto\"}";
        String auto = "{\"grid-column\":\"auto\",\"grid-row\":\"auto\"}";
        return Stream.of(
                call("{\"selfStretch\":\"fill\",\"flexSize\":\"10px\"}", "{}", null, rule("{\"flex-grow\":\"1\"}")),
                call(
                        "{\"selfStretch\":\"fixed\",\"flexSize\":\"0\"}",
                        "{}",
                        null,
                        rule("{\"flex-basis\":\"0\",\"box-sizing\":\"border-box\"}")),
                call(
                        "{\"selfStretch\":\"fixed\",\"flexSize\":5}",
                        "{}",
                        null,
                        rule("{\"flex-basis\":5,\"box-sizing\":\"border-box\"}")),
                call(
                        "{\"selfStretch\":\"fixed\",\"flexSize\":[\"a\"]}",
                        "{}",
                        null,
                        rule("{\"flex-basis\":[\"a\"],\"box-sizing\":\"border-box\"}")),
                call("{\"selfStretch\":\"fixedNoShrink\",\"flexSize\":null}", "{}", null, "[]"),
                call("{\"selfStretch\":true,\"flexSize\":\"1px\"}", "{}", null, "[]"),
                call("{\"columnStart\":0,\"columnSpan\":\"0\"}", "{}", null, "[]"),
                // a non-numeric span compares with 1 as text: greater, so the query resets to 1/-1
                call(
                        "{\"columnStart\":\"a\",\"columnSpan\":\"b\"}",
                        "{}",
                        null,
                        rule("{\"grid-column\":\"a / span b\"}", "@container (max-width: 24.5rem )", q)),
                call(
                        "{\"columnSpan\":2.5}",
                        "{\"minimumColumnWidth\":\"5rem\"}",
                        null,
                        rule("{\"grid-column\":\"span 2.5\"}", "@container (max-width: 14.75rem )", q)),
                call(
                        "{\"columnSpan\":true}",
                        "{\"minimumColumnWidth\":\"5rem\"}",
                        null,
                        rule("{\"grid-column\":\"span 1\"}", "@container (max-width: 10.5rem )", auto)),
                call(
                        "{\"columnSpan\":2}",
                        "{\"minimumColumnWidth\":\"5em\"}",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 11.5em )", q)),
                call(
                        "{\"columnSpan\":2}",
                        "{\"minimumColumnWidth\":\"5px5px\"}",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 34px )", q)),
                call(
                        "{\"columnSpan\":2}",
                        "{\"minimumColumnWidth\":\"1e3px\"}",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 25.5rem )", q)),
                call(
                        "{\"columnSpan\":2}",
                        "{\"minimumColumnWidth\":\"1.0px\"}",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 3.5rem )", q)),
                call(
                        "{\"columnSpan\":2}",
                        "{\"minimumColumnWidth\":\" 7px\"}",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 38px )", q)),
                call(
                        "{\"columnSpan\":2}",
                        "{\"minimumColumnWidth\":\"0.30000000000000004rem\"}",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 2.1rem )", q)),
                call("{\"columnSpan\":2}", "{\"columnCount\":3}", null, rule("{\"grid-column\":\"span 2\"}")),
                call(
                        "{\"columnSpan\":2}",
                        "{\"columnCount\":\"0\"}",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 25.5rem )", q)),
                call(
                        "{\"columnStart\":3,\"columnSpan\":-2}",
                        "{}",
                        null,
                        rule("{\"grid-column\":\"3 / span -2\"}", "@container (max-width: 24.5rem )", auto)),
                call(
                        "{\"columnSpan\":\"100000000000000000000\"}",
                        "{}",
                        null,
                        rule(
                                "{\"grid-column\":\"span 100000000000000000000\"}",
                                "@container (max-width: 1.35E+21rem )",
                                q)),
                call("{\"rowStart\":\"x\"}", "{}", null, rule("{\"grid-row\":\"x\"}")),
                // the reset compares a truthy span with 1: an empty list is no span
                call(
                        "{\"columnStart\":\"a\",\"columnSpan\":[]}",
                        "{}",
                        null,
                        rule("{\"grid-column\":\"a\"}", "@container (max-width: 24.5rem )", auto)),
                call(
                        "{\"columnSpan\":\" b\"}",
                        "{}",
                        null,
                        rule("{\"grid-column\":\"span  b\"}", "@container (max-width: 24.5rem )", auto)),
                call("{\"selfStretch\":\"fill\"}", "{}", "{\"selfStretch\":\"fit\"}", "[]"),
                call(
                        "{\"selfStretch\":\"fixed\",\"flexSize\":\"5px\"}",
                        "{}",
                        "{\"selfStretch\":\"fit\"}",
                        rule("{\"flex-basis\":\"unset\"}")),
                call(
                        "{\"selfStretch\":\"fixedNoShrink\",\"flexSize\":\"5px\"}",
                        "{}",
                        "{\"selfStretch\":\"fixed\"}",
                        rule("{\"flex-basis\":\"5px\",\"flex-shrink\":\"unset\",\"box-sizing\":\"border-box\"}")),
                call(
                        "{\"columnSpan\":2}",
                        "{\"minimumColumnWidth\":\"5rem\"}",
                        "{\"rowSpan\":3}",
                        rule("{\"grid-row\":\"span 3\"}")),
                call("{\"columnSpan\":2}", "{\"minimumColumnWidth\":\"5rem\"}", "{}", "[]"),
                call("\"x\"", "{}", null, "[]"),
                call(
                        "{\"columnSpan\":2}",
                        "\"x\"",
                        null,
                        rule("{\"grid-column\":\"span 2\"}", "@container (max-width: 25.5rem )", q)),
                call(
                        "{\"selfStretch\":\"fill\",\"columnSpan\":2,\"rowSpan\":2}",
                        "{}",
                        null,
                        rule(
                                "{\"flex-grow\":\"1\",\"grid-column\":\"span 2\",\"grid-row\":\"span 2\"}",
                                "@container (max-width: 25.5rem )",
                                q)));
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @MethodSource("directCalls")
    void rulesAsPhpAnswersThem(String child, String parent, String overrides, String expected) {
        assertThat(rules(".c", child, parent, overrides).toString())
                .isEqualTo(node(expected).toString());
    }

    /**
     * The layout support reads the first tag's class with the child class already added: an inner wrapper class
     * that is a substring of the child class keeps the layout classes on the first tag, as in WordPress.
     */
    @Test
    void placementScanSeesTheChildClass() {
        String inner = "<div class=\"a\"><div class=\"content\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"
                + "</div></div>";
        assertThat(SupportsPipelines.render(
                        "block",
                        "<!-- wp:acme/box {\"style\":{\"layout\":{\"selfStretch\":\"fill\"}}} -->" + inner
                                + "<!-- /wp:acme/box -->"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<div class=\"wp-block-acme-box wp-container-content-ceb7f5b3 is-layout-flow wp-block-acme-box-is-layout-flow\"><div class=\"a\"><div class=\"content\"><p class=\"wp-block-paragraph\">x</p></div></div></div>",
                        ".wp-container-content-ceb7f5b3{flex-grow:1;}"));
        assertThat(SupportsPipelines.doBlocks("block", "<!-- wp:acme/box -->" + inner + "<!-- /wp:acme/box -->"))
                .isEqualTo(
                        "<div class=\"wp-block-acme-box\"><div class=\"a\"><div class=\"content is-layout-flow wp-block-acme-box-is-layout-flow\"><p class=\"wp-block-paragraph\">x</p></div></div></div>");
    }

    @Test
    void columnsWithoutALayoutAttributeGiveNoParentLayout() {
        // BS45: the type's default layout never counts; php
        assertThat(
                        SupportsPipelines.render(
                                "block",
                                "<!-- wp:columns --><div class=\"wp-block-columns\"><!-- wp:column {\"style\":{\"layout\":{\"columnSpan\":2}}} --><div class=\"wp-block-column\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:column --></div><!-- /wp:columns -->"))
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "<div class=\"wp-block-columns is-layout-flex wp-container-core-columns-is-layout-7387b849 wp-block-columns-is-layout-flex\"><div class=\"wp-block-column wp-container-content-d8344436 is-layout-flow wp-block-column-is-layout-flow\"><p class=\"wp-block-paragraph\">x</p></div></div>",
                                ".wp-container-content-d8344436{grid-column:span 2;}@container (max-width: 25.5rem ){.wp-container-content-d8344436{grid-column:1/-1;grid-row:auto;}}.wp-container-core-columns-is-layout-7387b849{flex-wrap:nowrap;}"));
    }

    @Test
    void nestedGridsUseTheirOwnParentsWidth() {
        // php: the inner group's child takes the inner grid's 3px; the inner group the outer grid's 8rem
        assertThat(
                        SupportsPipelines.render(
                                "block",
                                "<!-- wp:group {\"layout\":{\"type\":\"grid\",\"columnCount\":2,\"minimumColumnWidth\":\"8rem\"}} --><div class=\"wp-block-group\"><!-- wp:group {\"style\":{\"layout\":{\"columnSpan\":2}},\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"3px\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":3,\"columnStart\":2}}} --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group --></div><!-- /wp:group -->"))
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-08debf1e wp-block-group-is-layout-grid\"><div class=\"wp-block-group wp-container-content-eebd690c is-layout-grid wp-container-core-group-is-layout-cbb4ef9c wp-block-group-is-layout-grid\"><p class=\"wp-container-content-919c6169 wp-block-paragraph\">x</p></div></div>",
                                ".wp-container-content-919c6169{grid-column:2 / span 3;}@container (max-width: 84px ){.wp-container-content-919c6169{grid-column:1/-1;grid-row:auto;}}.wp-container-content-eebd690c{grid-column:span 2;}@container (max-width: 17.5rem ){.wp-container-content-eebd690c{grid-column:1/-1;grid-row:auto;}}.wp-container-core-group-is-layout-cbb4ef9c{grid-template-columns:repeat(auto-fill, minmax(min(3px, 100%), 1fr));container-type:inline-size;}.wp-container-core-group-is-layout-08debf1e{grid-template-columns:repeat(auto-fill, minmax(max(min(8rem, 100%), (100% - (24px * (2 - 1))) /2), 1fr));container-type:inline-size;}"));
    }

    @Test
    void parentLayoutKeysKeepTheParentsOrder() {
        // php: the same two keys in another order, and a null columnCount kept, give other classes
        String child =
                "<!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":2}}} --><p>A</p><!-- /wp:paragraph -->";
        assertThat(SupportsPipelines.doBlocks(
                        "viewport",
                        "<!-- wp:group {\"layout\":{\"columnCount\":2,\"type\":\"grid\",\"minimumColumnWidth\":\"5rem\"}} --><div class=\"wp-block-group\">"
                                + child + "</div><!-- /wp:group -->"))
                .contains("<p class=\"wp-container-content-68c08762 wp-block-paragraph\">");
        assertThat(SupportsPipelines.doBlocks(
                        "viewport",
                        "<!-- wp:group {\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"5rem\",\"columnCount\":2}} --><div class=\"wp-block-group\">"
                                + child + "</div><!-- /wp:group -->"))
                .contains("<p class=\"wp-container-content-19ea5645 wp-block-paragraph\">");
        assertThat(SupportsPipelines.doBlocks(
                        "viewport",
                        "<!-- wp:group {\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"5rem\",\"columnCount\":null}} --><div class=\"wp-block-group\">"
                                + child + "</div><!-- /wp:group -->"))
                .contains("<p class=\"wp-container-content-232ef77b wp-block-paragraph\">");
    }

    @Test
    void parentLayoutThatIsNoArrayCountsAsEmpty() {
        // WordPress stops with a TypeError on a text parent layout (README D27); QuarkWord hashes an empty one
        assertThat(
                        SupportsPipelines.doBlocks(
                                "block",
                                "<!-- wp:group {\"layout\":\"flex\"} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":2}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->"))
                .contains("<p class=\"wp-container-content-d8344436 wp-block-paragraph\">A</p>");
        // php: any child layout under a number parent layout is the same TypeError (array_intersect_key)
        assertThat(
                        SupportsPipelines.doBlocks(
                                "block",
                                "<!-- wp:group {\"layout\":5} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"selfStretch\":\"fill\"}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->"))
                .contains("<p class=\"wp-container-content-ceb7f5b3 wp-block-paragraph\">A</p>");
        // php: a map minimumColumnWidth on a flex parent, child with a column start, is an explode() TypeError;
        // QuarkWord writes the column rule without the container query
        SupportsPipelines.Rendered flex = SupportsPipelines.render(
                "block",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"minimumColumnWidth\":{\"a\":1}}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"columnStart\":2}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        assertThat(flex.html()).contains("wp-container-content-");
        assertThat(flex.css()).contains("{grid-column:2;}").doesNotContain("@container");
        // and on a list or map minimumColumnWidth: the container query is left out
        assertThat(rules(".c", "{\"columnSpan\":2}", "{\"minimumColumnWidth\":[\"x\"]}", null)
                        .toString())
                .isEqualTo("[{\"selector\":\".c\",\"declarations\":{\"grid-column\":\"span 2\"}}]");
    }

    @Test
    void parentLayoutIsTheParentsRawLayoutAttribute() {
        ParentLayoutDataFilter filter = new ParentLayoutDataFilter();
        Block child = WpBlocks.parse("<!-- wp:paragraph --><p>A</p><!-- /wp:paragraph -->")
                .get(0);
        Block withLayout = Block.of("core/group", json("{\"layout\":{\"type\":\"flex\",\"columnCount\":2.0}}"));
        Block withNull = Block.of("core/group", json("{\"layout\":null}"));
        Block without = Block.of("core/columns", json("{}"));
        ScopeAccess.run(() -> {
            assertThat(filter.filter(child, child, Optional.empty(), ScopeAccess.current()))
                    .isSameAs(child);
            assertThat(filter.filter(child, child, parent(without), ScopeAccess.current()))
                    .isSameAs(child);
            assertThat(filter.filter(child, child, parent(withNull), ScopeAccess.current()))
                    .isSameAs(child);
            Block out = filter.filter(child, child, parent(withLayout), ScopeAccess.current());
            assertThat(out.extras().toString()).isEqualTo("{\"parentLayout\":{\"type\":\"flex\",\"columnCount\":2.0}}");
            assertThat(out.extras().get("parentLayout").get("columnCount").isDouble())
                    .isTrue();
            return null;
        });
    }

    @Test
    void parentLayoutChangesThePresetsHash() {
        // pairs with BT-G117: the serialised parsed block shows parentLayout after innerContent; php's answers
        Block child = WpBlocks.parse("<!-- wp:paragraph --><p>A</p><!-- /wp:paragraph -->")
                .get(0);
        Block out = ScopeAccess.run(() -> new ParentLayoutDataFilter()
                .filter(
                        child,
                        child,
                        parent(Block.of("core/group", json("{\"layout\":{\"type\":\"flex\"}}"))),
                        ScopeAccess.current()));
        assertThat(PhpSerialize.serializeToString(ParsedBlocks.toPhp(out)))
                .isEqualTo(
                        "a:6:{s:9:\"blockName\";s:14:\"core/paragraph\";s:5:\"attrs\";a:0:{}s:11:\"innerBlocks\";a:0:{}s:9:\"innerHTML\";s:8:\"<p>A</p>\";s:12:\"innerContent\";a:1:{i:0;s:8:\"<p>A</p>\";}s:12:\"parentLayout\";a:1:{s:4:\"type\";s:4:\"flex\";}}");
        assertThat(ParsedBlocks.presetsClass(child)).isEqualTo("wp-settings-79208a3a50866165a5047ceddb389b1e");
        assertThat(ParsedBlocks.presetsClass(out)).isEqualTo("wp-settings-b193f2cd57baa2fde6ea85cdc627ed09");
    }

    @Test
    void layoutFollowsAReplacementViewportBean() {
        // a theme module's ViewportMediaQueries bean replaces WordPress's breakpoints for the layout support too
        ThemeFixture block = ThemeFixture.load("block");
        Block paragraph = WpBlocks.parse(
                        "<!-- wp:paragraph {\"style\":{\"@mobile\":{\"layout\":{\"selfStretch\":\"fill\"}}}} --><p>A</p><!-- /wp:paragraph -->")
                .get(0);
        ViewportMediaQueries narrow = new ViewportMediaQueries() {
            @Override
            public LinkedHashMap<String, String> of(JsonNode viewportSetting, boolean includeDesktop) {
                LinkedHashMap<String, String> out = new LinkedHashMap<>();
                out.put("@mobile", "@media (width <= 1px)");
                return out;
            }

            @Override
            public LinkedHashMap<String, String> current(boolean includeDesktop) {
                return of(null, includeDesktop);
            }
        };
        String[] defaults =
                render(new LayoutFilter(block.globalSettings(), block.themeSupports(), block.blockStyles()), paragraph);
        String[] replaced = render(
                new LayoutFilter(block.globalSettings(), block.themeSupports(), block.blockStyles(), narrow),
                paragraph);
        assertThat(defaults)
                .containsExactly(
                        "<p class=\"wp-container-content-308c0611\">A</p>",
                        "@media (width <= 480px){.wp-container-content-308c0611{flex-grow:1;}}");
        assertThat(replaced)
                .containsExactly(
                        "<p class=\"wp-container-content-308c0611\">A</p>",
                        "@media (width <= 1px){.wp-container-content-308c0611{flex-grow:1;}}");
    }

    /** The filter's output on the paragraph's saved HTML, and the store's CSS after it. */
    private static String[] render(LayoutFilter filter, Block paragraph) {
        return ScopeAccess.run(() -> {
            String html = filter.filter(
                    paragraph.innerHtml(), paragraph, parent(paragraph).get(), ScopeAccess.current());
            String css = StyleEngine.stylesheetFromContext(
                    ScopeAccess.current().styleStores(),
                    LayoutStyle.STORE,
                    StylesheetOptions.defaults().withPrettify(false));
            return new String[] {html, css};
        });
    }

    private static Optional<BlockInstance> parent(Block parsed) {
        return Optional.of(new BlockInstance() {
            @Override
            public Optional<String> name() {
                return Optional.of(parsed.name());
            }

            @Override
            public Optional<BlockType> type() {
                return Optional.empty();
            }

            @Override
            public ObjectNode attributes() {
                return parsed.attributes();
            }

            @Override
            public ObjectNode context() {
                return JsonNodeFactory.instance.objectNode();
            }

            @Override
            public ObjectNode availableContext() {
                return JsonNodeFactory.instance.objectNode();
            }

            @Override
            public Block parsedBlock() {
                return parsed;
            }

            @Override
            public List<BlockInstance> innerBlocks() {
                return List.of();
            }

            @Override
            public String innerHtml() {
                return parsed.innerHtml();
            }

            @Override
            public List<String> innerContent() {
                return List.of();
            }
        });
    }

    private static JsonNode rules(String selector, String child, String parent, String overrides) {
        return ChildLayout.toJson(
                ChildLayout.rules(selector, node(child), node(parent), overrides == null ? null : node(overrides)));
    }

    private static Arguments call(String child, String parent, String overrides, String expected) {
        return Arguments.of(child, parent, overrides, expected);
    }

    private static String rule(String declarations) {
        return "[{\"selector\":\".c\",\"declarations\":" + declarations + "}]";
    }

    private static String rule(String declarations, String group, String reset) {
        return "[{\"selector\":\".c\",\"declarations\":" + declarations + "},{\"rules_group\":\"" + group
                + "\",\"selector\":\".c\",\"declarations\":" + reset + "}]";
    }

    private static JsonNode node(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    private static ObjectNode json(String text) {
        return (ObjectNode) node(text);
    }
}
