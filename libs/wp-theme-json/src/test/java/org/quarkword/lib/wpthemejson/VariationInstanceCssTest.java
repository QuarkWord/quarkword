package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The stylesheet of one block style variation instance, on own block types shaped as the core blocks the instances
 * style (a group with layout and block gap support, a button with its custom root selector, a paragraph, a quote) and
 * own variation data; the expected rules are WordPress's for the same data.
 */
class VariationInstanceCssTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final NullNode NO_VIEWPORT = NullNode.getInstance();

    static final ThemeJsonEnvironment ENVIRONMENT = ThemeJsonEnvironment.of(
                    List.of(
                            new BlockTypeData(
                                    "core/button",
                                    json("{\"root\":\".wp-block-button .wp-block-button__link\","
                                            + "\"dimensions\":{\"root\":\".wp-block-button\","
                                            + "\"width\":\".wp-block-button\"}}"),
                                    null,
                                    List.of("fill", "outline")),
                            new BlockTypeData(
                                    "core/group",
                                    null,
                                    json("{\"layout\":{\"allowSizingOnChildren\":true},"
                                            + "\"spacing\":{\"blockGap\":true,\"padding\":true}}"),
                                    List.of()),
                            new BlockTypeData("core/paragraph", json("{\"root\":\"p\"}"), null, List.of()),
                            new BlockTypeData(
                                    "core/quote",
                                    null,
                                    json("{\"layout\":{\"allowEditing\":false},\"spacing\":{\"blockGap\":true}}"),
                                    List.of("default", "plain"))),
                    PhpSanitizeTitle.ascii())
            .withLimits(UserDataLimits.none());

    /** The card variation's own styles: an accent background, a radius, a solid border and a block gap. */
    private static final String CARD = "{\"color\":{\"background\":\"var:preset|color|accent\"},"
            + "\"border\":{\"radius\":\"9px\",\"width\":\"1px\",\"style\":\"solid\"},"
            + "\"spacing\":{\"blockGap\":\"4rem\"}}";

    /** The nesting variation's own styles: a background, a font size, a block gap and custom CSS. */
    private static final String NEST =
            "{\"color\":{\"background\":\"#abcdef\"},\"typography\":{\"fontSize\":\"1.75rem\"},"
                    + "\"spacing\":{\"blockGap\":\"2rem\"},\"css\":\"& .x{margin:0}\"}";

    private static final String NEST_ELEMENTS = "{\"link\":{\"color\":{\"text\":\"#010203\"},"
            + "\":hover\":{\"color\":{\"text\":\"#040506\"}}},\"heading\":{\"color\":{\"text\":\"#070809\"}}}";

    /** The nesting variation's inner blocks, two of them with block style variations of their own. */
    private static final String NEST_BLOCKS = "{\"core/button\":{\"variations\":{\"outline\":"
            + "{\"color\":{\"background\":\"#111111\"}}}},\"core/paragraph\":{\"color\":{\"text\":\"#222222\"},"
            + "\"variations\":{\"qw-quiet\":{\"color\":{\"text\":\"#333333\"}},"
            + "\"qw-unreg\":{\"color\":{\"text\":\"#444444\"}}}},"
            + "\"core/quote\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#555555\"}}}}}";

    /** The site's settings with fluid typography and no wide size. */
    private static final String FLUID = "{\"typography\":{\"fluid\":true}}";

    static JsonNode json(String text) {
        return text == null ? null : PhpArrays.decode(text).value().orElseThrow();
    }

    private static String css(String block, String instance, String variation, String elements, String blocks) {
        return css(ENVIRONMENT, block, instance, variation, elements, blocks, "{}");
    }

    private static String css(
            ThemeJsonEnvironment environment,
            String block,
            String instance,
            String variation,
            String elements,
            String blocks,
            String site) {
        VariationInstanceCss.Result result = VariationInstanceCss.css(
                environment, block, instance, json(variation), json(elements), json(blocks), NO_VIEWPORT, json(site));
        assertThat(result.warnings()).as(instance + " notices").isEmpty();
        return result.css();
    }

    /** The four layout rules of a group instance with a block gap, as WordPress writes them after the block's rule. */
    private static String groupLayout(String instance, String gap) {
        String at = ":root :where(.wp-block-group.is-style-" + instance + ".wp-block-group-is-layout-";
        return at + "flow) > :first-child{margin-block-start: 0;}"
                + at + "flow) > :last-child{margin-block-end: 0;}"
                + at + "flow) > *{margin-block-start: " + gap + ";margin-block-end: 0;}"
                + at + "constrained) > :first-child{margin-block-start: 0;}"
                + at + "constrained) > :last-child{margin-block-end: 0;}"
                + at + "constrained) > *{margin-block-start: " + gap + ";margin-block-end: 0;}"
                + at + "flex){gap: " + gap + ";}"
                + at + "grid){gap: " + gap + ";}";
    }

    @Test
    void hb16RulesAreScopedToTheInstance() {
        String css = css(
                "core/group",
                "qw-card--2",
                CARD,
                "{\"link\":{\"color\":{\"text\":\"#0000ff\"}}}",
                "{\"core/paragraph\":{\"color\":{\"text\":\"#00ff00\"}}}");
        assertThat(css)
                .isEqualTo(":root :where(.is-style-qw-card--2 a:where(:not(.wp-element-button))){color: #0000ff;}"
                        + ":root :where(.is-style-qw-card--2 p){color: #00ff00;}"
                        + ":root :where(.wp-block-group.is-style-qw-card--2){background-color: "
                        + "var(--wp--preset--color--accent);border-radius: 9px;border-width: 1px;border-style: solid;}"
                        + groupLayout("qw-card--2", "4rem"));
        assertThat(css).endsWith("-is-layout-grid){gap: 4rem;}");
    }

    @Test
    void hb16CustomCssEndsTheLine() {
        assertThat(css(
                        "core/group",
                        "qw-panel--1",
                        "{\"spacing\":{\"padding\":{\"top\":\"11px\"}},\"css\":\"& p{margin:0}\","
                                + "\"color\":{\"text\":\"#222222\"}}",
                        "{}",
                        "{}"))
                .isEqualTo(":root :where(.wp-block-group.is-style-qw-panel--1){color: #222222;padding-top: 11px;}"
                        + ":root :where(.wp-block-group.is-style-qw-panel--1 p){margin:0}");
    }

    @Test
    void hb16CustomRootSelector() {
        assertThat(css(
                        "core/button",
                        "qw-ghost--4",
                        "{\"border\":{\"width\":\"2px\"},\"color\":{\"background\":\"transparent\"}}",
                        "{}",
                        "{}"))
                .isEqualTo(":root :where(.wp-block-button.is-style-qw-ghost--4 .wp-block-button__link)"
                        + "{background-color: transparent;border-width: 2px;}");
        assertThat(css("core/paragraph", "quiet-note--3", "{\"typography\":{\"fontSize\":\"0.8rem\"}}", "{}", "{}"))
                .isEqualTo(":root :where(p.is-style-quiet-note--3){font-size: 0.8rem;}");
    }

    @Test
    void hb16NothingPrintsForEmptyData() {
        assertThat(css("core/group", "qw-empty--1", "{}", "{}", "{}")).isEmpty();
        assertThat(css("core/group", "qw-empty--2", "{\"typography\":{\"qwNope\":\"x\"}}", "{}", "{}"))
                .isEmpty();
        // a value that is not an object reads as an empty one
        VariationInstanceCss.Result lists = VariationInstanceCss.css(
                ENVIRONMENT,
                "core/group",
                "qw-empty--3",
                NODES.textNode("x"),
                NODES.arrayNode(),
                NODES.numberNode(1),
                NO_VIEWPORT,
                NODES.objectNode());
        assertThat(lists.css()).isEmpty();
        assertThatThrownBy(() -> VariationInstanceCss.css(
                        ENVIRONMENT,
                        "core/group",
                        "qw-empty--4",
                        NODES.objectNode(),
                        NODES.objectNode(),
                        NODES.objectNode(),
                        null,
                        NODES.objectNode()))
                .isInstanceOf(NullPointerException.class);
    }

    /** WordPress's stylesheet of the nesting variation on a site with fluid typography and no wide size. */
    private static String nestSheet(String instance, String factor) {
        String i = ".is-style-" + instance;
        return ":root :where(" + i + " a:where(:not(.wp-element-button))){color: #010203;}"
                + ":root :where(" + i + " a:where(:not(.wp-element-button)):hover){color: #040506;}"
                + ":root :where(" + i + " h1, " + i + " h2, " + i + " h3, " + i + " h4, " + i + " h5, " + i
                + " h6){color: #070809;}"
                + ":root :where(" + i + " p){color: #222222;}"
                + ":root :where(" + i + " .wp-block-quote a:where(:not(.wp-element-button))){color: #555555;}"
                + ":root :where(.wp-block-group" + i + "){background-color: #abcdef;font-size: "
                + "clamp(1.119rem, 1.119rem + ((1vw - 0.2rem) * " + factor + "), 1.75rem);}"
                + groupLayout(instance, "2rem")
                + ":root :where(.wp-block-group" + i + " .x){margin:0}";
    }

    @Test
    void hb16InnerBlockVariationsNeverPrint() {
        ThemeJsonEnvironment registered =
                ENVIRONMENT.withRegisteredStyles(Map.of("core/paragraph", List.of("qw-quiet", "qw-unreg")));
        for (ThemeJsonEnvironment environment : List.of(ENVIRONMENT, registered)) {
            String css = css(environment, "core/group", "qw-nest--1", NEST, NEST_ELEMENTS, NEST_BLOCKS, FLUID);
            assertThat(css).isEqualTo(nestSheet("qw-nest--1", "0.789"));
            assertThat(css).doesNotContain("#111111", "#333333", "#444444", "qw-quiet", "outline", "qw-unreg");
        }
    }

    @Test
    void hb16InnerEntryOfTheOwnTypeHoldingOnlyVariationsIsDropped() {
        // the merged data holds no such entry, so the instance's own rule follows the inner block rules
        assertThat(css(
                        "core/group",
                        "qw-inner--1",
                        "{\"color\":{\"background\":\"#abcdef\"}}",
                        "{}",
                        "{\"core/group\":{\"variations\":{\"qw-quiet\":{\"color\":{\"text\":\"#333333\"}}}},"
                                + "\"core/paragraph\":{\"color\":{\"text\":\"#222222\"}}}"))
                .isEqualTo(":root :where(.is-style-qw-inner--1 p){color: #222222;}"
                        + ":root :where(.wp-block-group.is-style-qw-inner--1){background-color: #abcdef;}");
    }

    @Test
    void hb16FluidFontSizeReadsTheSiteSettings() {
        assertThat(css(ENVIRONMENT, "core/group", "qw-nest--1", NEST, NEST_ELEMENTS, NEST_BLOCKS, FLUID))
                .contains("font-size: clamp(1.119rem, 1.119rem + ((1vw - 0.2rem) * 0.789), 1.75rem);");
        // the wide size is the largest viewport fluid sizes grow to
        assertThat(css(
                        ENVIRONMENT,
                        "core/group",
                        "qw-nest--5",
                        NEST,
                        NEST_ELEMENTS,
                        NEST_BLOCKS,
                        "{\"typography\":{\"fluid\":true},\"layout\":{\"wideSize\":\"1120px\"}}"))
                .isEqualTo(nestSheet("qw-nest--5", "1.262"));
        // without fluid typography the size prints as given
        assertThat(css(ENVIRONMENT, "core/group", "qw-nest--6", NEST, "{}", "{}", "{}"))
                .contains("{background-color: #abcdef;font-size: 1.75rem;}");
    }

    @Test
    void viewportStylesFollowTheSitesBreakpoints() {
        ObjectNode viewport = NODES.objectNode().put("mobile", "600px").put("tablet", "64em");
        VariationInstanceCss.Result result = VariationInstanceCss.css(
                ENVIRONMENT,
                "core/group",
                "qw-vp--1",
                json("{\"color\":{\"text\":\"#0a0b0c\"},\"@mobile\":{\"color\":{\"text\":\"#0d0e0f\"}}}"),
                NODES.objectNode(),
                NODES.objectNode(),
                viewport,
                NODES.objectNode());
        assertThat(result.css())
                .isEqualTo(":root :where(.wp-block-group.is-style-qw-vp--1){color: #0a0b0c;}"
                        + "@media (width <= 600px){:root :where(.wp-block-group.is-style-qw-vp--1){color: #0d0e0f;}}");
    }

    @Test
    void instanceIsNotKeptInTheEnvironment() {
        String first = css("core/group", "qw-card--2", CARD, "{}", "{}");
        String second = css("core/group", "qw-card--3", CARD, "{}", "{}");
        assertThat(first).contains("is-style-qw-card--2").doesNotContain("qw-card--3");
        assertThat(second).contains("is-style-qw-card--3").doesNotContain("qw-card--2");
        assertThat(ENVIRONMENT.metadata("core/group").orElseThrow().styleVariations())
                .isEmpty();

        ThemeJsonEnvironment added = ENVIRONMENT.withStyleAdded("core/group", "qw-card--2");
        assertThat(added.metadata("core/group").orElseThrow().styleVariations()).containsOnlyKeys("qw-card--2");
        assertThat(added.metadata("core/paragraph").orElseThrow())
                .isSameAs(ENVIRONMENT.metadata("core/paragraph").orElseThrow());
        assertThat(added.metadata("core/button").orElseThrow())
                .isSameAs(ENVIRONMENT.metadata("core/button").orElseThrow());
        assertThat(added.metadata().stream().map(BlockMetadata::name).toList())
                .isEqualTo(
                        ENVIRONMENT.metadata().stream().map(BlockMetadata::name).toList());
        assertThat(added.limits()).isSameAs(ENVIRONMENT.limits());
        // a name already registered keeps its place
        ThemeJsonEnvironment twice = added.withStyleAdded("core/group", "qw-card--2");
        assertThat(twice.metadata("core/group").orElseThrow().styleVariations()).containsOnlyKeys("qw-card--2");
        // a block type that is not registered gets no metadata
        assertThat(ENVIRONMENT.withStyleAdded("qw/none", "x--1").metadata("qw/none"))
                .isEmpty();
    }

    /** The release's core block types, from their {@code block.json} files, when the release tree is unpacked. */
    static List<BlockTypeData> releaseBlockTypes() throws IOException {
        Path blocks = Path.of("target/wp-release/wordpress/wp-includes/blocks");
        if (!Files.isDirectory(blocks)) {
            return List.of();
        }
        List<Path> files;
        try (Stream<Path> list = Files.list(blocks)) {
            files = list.map(p -> p.resolve("block.json"))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
        }
        List<BlockTypeData> types = new ArrayList<>();
        for (Path file : files) {
            JsonNode block = OracleJson.MAPPER.readTree(file.toFile());
            List<String> styles = new ArrayList<>();
            block.path("styles").forEach(s -> styles.add(s.path("name").asText()));
            types.add(new BlockTypeData(
                    block.path("name").asText(), block.get("selectors"), block.get("supports"), styles));
        }
        return types;
    }

    /**
     * Each instance builds its document's schemas over every registered block type: 500 instances of the nesting
     * variation on the release's block types (the own ones when the release tree is not unpacked) stay within their
     * bound. Measured on the development machine: about {@value #MEASURED_MICROS} microseconds per instance on the
     * release's block types; the bound is {@value #BOUND_SECONDS} s for the 500.
     */
    @Test
    void instanceCostIsBounded() throws IOException {
        List<BlockTypeData> release = releaseBlockTypes();
        ThemeJsonEnvironment environment =
                release.isEmpty() ? ENVIRONMENT : ThemeJsonEnvironment.of(release, PhpSanitizeTitle.ascii());
        JsonNode variation = json(NEST);
        JsonNode elements = json(NEST_ELEMENTS);
        JsonNode blocks = json(NEST_BLOCKS);
        JsonNode site = json(FLUID);
        // warm up the writer's classes
        VariationInstanceCss.css(
                environment, "core/group", "qw-nest--0", variation, elements, blocks, NO_VIEWPORT, site);
        long start = System.nanoTime();
        List<String> sheets = assertTimeoutPreemptively(Duration.ofSeconds(BOUND_SECONDS), () -> {
            List<String> out = new ArrayList<>();
            for (int i = 1; i <= 500; i++) {
                out.add(VariationInstanceCss.css(
                                environment,
                                "core/group",
                                "qw-nest--" + i,
                                variation,
                                elements,
                                blocks,
                                NO_VIEWPORT,
                                site)
                        .css());
            }
            return out;
        });
        long micros = (System.nanoTime() - start) / 1_000 / 500;
        System.out.printf(
                "variation instance stylesheet: %d us per instance over %d block types%n",
                micros, environment.metadata().size());
        for (int i = 1; i <= 500; i++) {
            assertThat(sheets.get(i - 1)).as("instance " + i).contains(".is-style-qw-nest--" + i + " p){");
        }
    }

    static final int MEASURED_MICROS = 1_350;
    static final int BOUND_SECONDS = 6;

    @Test
    void hostileCssStaysCss() {
        assertThat(css(
                        "core/group",
                        "bad--1",
                        "{\"css\":\"</style><script>alert(4)</script>&{color:red}\","
                                + "\"color\":{\"text\":\"#010101\"}}",
                        "{}",
                        "{}"))
                .isEqualTo(":root :where(.wp-block-group.is-style-bad--1){color: #010101;}"
                        + ":root :where(.wp-block-group.is-style-bad--1){</style><script>alert(4)</script>}"
                        + ":root :where(.wp-block-group.is-style-bad--1){color:red}");
        assertThat(css("core/group", "qw-x--2", "{\"css\":\"</style>x\"}", "{}", "{}"))
                .isEqualTo(":root :where(.wp-block-group.is-style-qw-x--2){</style>x}");
    }
}
