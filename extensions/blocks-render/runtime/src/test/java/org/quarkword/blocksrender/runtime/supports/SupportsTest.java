package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ClassicGlobalSettings;
import org.quarkword.core.WordPressPriority;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * The shared support helpers (BS7, BS8, BT3, BT17, SE1), the support order (BT "Filter order", BT6), the PHP number
 * text, the theme fixtures and the block style registry. Truth tables not in the reader documents were recorded with
 * php through the parity driver's {@code supports_call} on a block type built from the supports below
 * ({@code block_has_support}, {@code wp_should_skip_block_supports_serialization}, {@code round}, {@code strval}).
 */
class SupportsTest {

    /** The supports of the synthetic type php answered for. */
    static final String SUPPORTS = "{\"a\":true,\"b\":[],\"c\":{},\"d\":1,\"e\":\"true\",\"f\":false,"
            + "\"g\":{\"h\":true,\"i\":{\"j\":[1]}},\"k\":null,\"l\":0,\"m\":\"x\","
            + "\"n\":{\"__experimentalSkipSerialization\":true},"
            + "\"o\":{\"__experimentalSkipSerialization\":[\"x\",\"y\"]},"
            + "\"p\":{\"__experimentalSkipSerialization\":\"1\"},"
            + "\"q\":{\"__experimentalSkipSerialization\":0},"
            + "\"r\":{\"__experimentalSkipSerialization\":{\"k\":\"x\"}},"
            + "\"s\":{\"__experimentalSkipSerialization\":[null]},"
            + "\"t\":true,\"u\":{\"skipSerialization\":true},"
            + "\"v\":{\"__experimentalSkipSerialization\":\"0\"},"
            + "\"w\":{\"__experimentalSkipSerialization\":[]},"
            + "\"x\":{\"__experimentalSkipSerialization\":1.5}}";

    static final Optional<BlockType> TYPE = Optional.of(BlockType.builder("qw/unregistered")
            .supports(SupportTestBlocks.object(SUPPORTS))
            .build());

    static boolean has(String... path) {
        return Supports.hasSupport(TYPE, List.of(path), false);
    }

    static boolean hasOrDefault(String... path) {
        return Supports.hasSupport(TYPE, List.of(path), true);
    }

    /** BS7/BT3: exactly true or any array (even empty) is support; a missing step or a null value gives the default. */
    @Test
    void hasSupportTruthTable() {
        assertThat(has("a")).isTrue();
        assertThat(has("b")).isTrue();
        assertThat(has("c")).isTrue();
        assertThat(has("d")).isFalse();
        assertThat(hasOrDefault("d")).isFalse();
        assertThat(has("e")).isFalse();
        assertThat(hasOrDefault("e")).isFalse();
        assertThat(has("f")).isFalse();
        assertThat(hasOrDefault("f")).isFalse();
        assertThat(has("g")).isTrue();
        assertThat(has("k")).isFalse();
        assertThat(hasOrDefault("k")).isTrue();
        assertThat(has("l")).isFalse();
        assertThat(hasOrDefault("l")).isFalse();
        assertThat(has("m")).isFalse();
        assertThat(hasOrDefault("m")).isFalse();
        // paths
        assertThat(has("g", "h")).isTrue();
        assertThat(has("g", "i")).isTrue();
        assertThat(has("g", "i", "j")).isTrue();
        assertThat(has("g", "h", "z")).isFalse();
        assertThat(hasOrDefault("g", "h", "z")).isTrue();
        assertThat(has("zz")).isFalse();
        assertThat(hasOrDefault("zz")).isTrue();
        assertThat(has("a", "b")).isFalse();
        assertThat(hasOrDefault("a", "b")).isTrue();
        // php-recorded: a null at the end of a longer path is never support (_wp_array_get returns the null); a
        // one-step null is isset()
        Optional<BlockType> nested = Optional.of(BlockType.builder("qw/n")
                .supports(SupportTestBlocks.object("{\"g\":{\"n\":null},\"k\":null}"))
                .build());
        assertThat(Supports.hasSupport(nested, List.of("g", "n"), true)).isFalse();
        assertThat(Supports.hasSupport(nested, List.of("g", "n"), false)).isFalse();
        assertThat(Supports.hasSupport(nested, List.of("k"), true)).isTrue();
        // a list is indexed by a canonical integer step; anything else is a missing step
        Optional<BlockType> lists = Optional.of(BlockType.builder("qw/l")
                .supports(SupportTestBlocks.object("{\"g\":[true,[]],\"h\":[1],\"i\":[[true]],\"j\":[null]}"))
                .build());
        assertThat(Supports.hasSupport(lists, List.of("g", "0"), false)).isTrue();
        assertThat(Supports.hasSupport(lists, List.of("g", "1"), false)).isTrue();
        assertThat(Supports.hasSupport(lists, List.of("h", "0"), true)).isFalse();
        assertThat(Supports.hasSupport(lists, List.of("g", "2"), true)).isTrue();
        assertThat(Supports.hasSupport(lists, List.of("g", "01"), true)).isTrue();
        assertThat(Supports.hasSupport(lists, List.of("g", "-1"), true)).isTrue();
        assertThat(Supports.hasSupport(lists, List.of("g", "a"), true)).isTrue();
        assertThat(Supports.hasSupport(lists, List.of("i", "0", "0"), false)).isTrue();
        assertThat(Supports.hasSupport(lists, List.of("j", "0"), true)).isFalse();
        // an unregistered block answers the default
        assertThat(Supports.hasSupport(Optional.empty(), List.of("a"), false)).isFalse();
        assertThat(Supports.hasSupport(Optional.empty(), List.of("a"), true)).isTrue();
        assertThatThrownBy(() -> Supports.hasSupport(TYPE, List.of(), false))
                .isInstanceOf(IllegalArgumentException.class);
        // BT-G13: a list of alignments counts as align support; the fixtures carry WordPress's block.json
        Optional<BlockType> paragraph = Optional.of(CoreBlockFixtures.type("core/paragraph"));
        assertThat(Supports.hasSupport(paragraph, List.of("align"), false)).isTrue();
        assertThat(Supports.hasSupport(paragraph, List.of("className"), true)).isFalse();
        assertThat(Supports.hasSupport(paragraph, List.of("customClassName"), true))
                .isTrue();
        assertThat(Supports.hasSupport(paragraph, List.of("color", "link"), false))
                .isTrue();
        assertThat(Supports.hasSupport(paragraph, List.of("color", "background"), true))
                .isTrue();
        assertThat(Supports.hasSupport(paragraph, List.of("color", "background"), false))
                .isFalse();
    }

    /** BS8/BT17 and BT-G164: only the prefixed key, a list by strict membership, any other value by truthiness. */
    @Test
    void skipSerializationVariants() {
        for (String feature : new String[] {"x", "y", "z", null}) {
            assertThat(Supports.skipSerialization(TYPE, "n", feature))
                    .as("n %s", feature)
                    .isTrue();
            assertThat(Supports.skipSerialization(TYPE, "p", feature))
                    .as("p %s", feature)
                    .isTrue();
            assertThat(Supports.skipSerialization(TYPE, "q", feature))
                    .as("q %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "t", feature))
                    .as("t %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "u", feature))
                    .as("u %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "v", feature))
                    .as("v %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "w", feature))
                    .as("w %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "x", feature))
                    .as("x %s", feature)
                    .isTrue();
            assertThat(Supports.skipSerialization(TYPE, "zz", feature))
                    .as("zz %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "a", feature))
                    .as("a %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "", feature))
                    .as("'' %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, "0", feature))
                    .as("'0' %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(TYPE, null, feature))
                    .as("null %s", feature)
                    .isFalse();
            assertThat(Supports.skipSerialization(Optional.empty(), "n", feature))
                    .as("no type %s", feature)
                    .isFalse();
        }
        assertThat(Supports.skipSerialization(TYPE, "o", "x")).isTrue();
        assertThat(Supports.skipSerialization(TYPE, "o", "y")).isTrue();
        assertThat(Supports.skipSerialization(TYPE, "o", "z")).isFalse();
        assertThat(Supports.skipSerialization(TYPE, "o", null)).isFalse();
        assertThat(Supports.skipSerialization(TYPE, "r", "x")).isTrue();
        assertThat(Supports.skipSerialization(TYPE, "r", "y")).isFalse();
        assertThat(Supports.skipSerialization(TYPE, "r", null)).isFalse();
        assertThat(Supports.skipSerialization(TYPE, "s", "x")).isFalse();
        assertThat(Supports.skipSerialization(TYPE, "s", null)).isTrue();
        // BT-G164 on the shipped block.json files (core/calendar is not among the fixtures)
        Optional<BlockType> button = Optional.of(CoreBlockFixtures.type("core/button"));
        Optional<BlockType> cover = Optional.of(CoreBlockFixtures.type("core/cover"));
        Optional<BlockType> group = Optional.of(CoreBlockFixtures.type("core/group"));
        assertThat(Supports.skipSerialization(button, "color", "link")).isTrue();
        assertThat(Supports.skipSerialization(cover, "color", "gradients")).isTrue();
        assertThat(Supports.skipSerialization(cover, "color", "text")).isFalse();
        assertThat(Supports.skipSerialization(group, "shadow", null)).isFalse();
        assertThat(Supports.skipSerialization(button, "shadow", null)).isTrue();
        assertThat(Supports.skipSerialization(button, "dimensions", "width")).isTrue();
        assertThat(Supports.skipSerialization(button, "dimensions", "minHeight"))
                .isFalse();
        assertThat(Supports.skipSerialization(Optional.empty(), "color", "text"))
                .isFalse();
    }

    /** SE1: PHP's empty() on decoded JSON values. */
    @Test
    void phpEmptyValues() {
        for (String empty : List.of("\"\"", "\"0\"", "0", "0.0", "-0.0", "null", "false", "[]", "{}", "-0")) {
            assertThat(Supports.phpEmpty(SupportTestBlocks.json(empty)))
                    .as(empty)
                    .isTrue();
            assertThat(Supports.truthy(SupportTestBlocks.json(empty))).as(empty).isFalse();
        }
        assertThat(Supports.phpEmpty(null)).isTrue();
        assertThat(Supports.phpEmpty(SupportTestBlocks.object("{}").path("missing")))
                .isTrue();
        for (String full : List.of(
                "\"a\"",
                "\"00\"",
                "\" \"",
                "\"0.0\"",
                "1",
                "-1",
                "0.1",
                "true",
                "[0]",
                "[null]",
                "{\"a\":null}",
                "18446744073709551616")) {
            assertThat(Supports.phpEmpty(SupportTestBlocks.json(full))).as(full).isFalse();
            assertThat(Supports.truthy(SupportTestBlocks.json(full))).as(full).isTrue();
        }
        ObjectNode node = SupportTestBlocks.object("{\"a\":null,\"b\":false,\"c\":0}");
        assertThat(Supports.isSet(node.get("a"))).isFalse();
        assertThat(Supports.isSet(node.get("missing"))).isFalse();
        assertThat(Supports.isSet(node.path("missing"))).isFalse();
        assertThat(Supports.isSet(node.get("b"))).isTrue();
        assertThat(Supports.isSet(node.get("c"))).isTrue();
    }

    /** Every constant is WordPress priority 10 with its sub-order; the render_block chain is strictly decreasing. */
    @Test
    void supportOrderMatchesWordPressPriorities() {
        Map<Integer, Integer> renderBlock = Map.ofEntries(
                Map.entry(SupportOrder.TYPOGRAPHY, 0),
                Map.entry(SupportOrder.INLINE_NOTES, 1),
                Map.entry(SupportOrder.PRESETS_CLASS, 2),
                Map.entry(SupportOrder.ELEMENTS_CLASS, 3),
                Map.entry(SupportOrder.LAYOUT, 4),
                Map.entry(SupportOrder.POSITION, 5),
                Map.entry(SupportOrder.DIMENSIONS, 6),
                Map.entry(SupportOrder.DUOTONE, 7),
                Map.entry(SupportOrder.BACKGROUND, 8),
                Map.entry(SupportOrder.VARIATION_CLASS, 9),
                Map.entry(SupportOrder.VISIBILITY, 10),
                Map.entry(SupportOrder.CUSTOM_CSS_CLASS, 11),
                Map.entry(SupportOrder.STATES, 12));
        renderBlock.forEach((value, sub) -> assertThat(value).isEqualTo(WordPressPriority.of(10, sub)));
        List<Integer> chain = List.of(
                SupportOrder.TYPOGRAPHY,
                SupportOrder.INLINE_NOTES,
                SupportOrder.PRESETS_CLASS,
                SupportOrder.ELEMENTS_CLASS,
                SupportOrder.LAYOUT,
                SupportOrder.POSITION,
                SupportOrder.DIMENSIONS,
                SupportOrder.DUOTONE,
                SupportOrder.BACKGROUND,
                SupportOrder.VARIATION_CLASS,
                SupportOrder.VISIBILITY,
                SupportOrder.CUSTOM_CSS_CLASS,
                SupportOrder.STATES);
        for (int i = 1; i < chain.size(); i++) {
            assertThat(chain.get(i)).isLessThan(chain.get(i - 1));
        }
        assertThat(SupportOrder.DATA_ELEMENTS).isEqualTo(WordPressPriority.of(10, 4));
        assertThat(SupportOrder.DATA_PARENT_LAYOUT).isEqualTo(WordPressPriority.of(10, 5));
        assertThat(SupportOrder.DATA_VARIATION).isEqualTo(WordPressPriority.of(10, 6));
        assertThat(SupportOrder.DATA_CUSTOM_CSS).isEqualTo(WordPressPriority.of(10, 7));
        assertThat(SupportOrder.PRE_PRESETS).isEqualTo(WordPressPriority.of(10, 0));
        assertThat(SupportOrder.GROUP_RESTORE).isEqualTo(WordPressPriority.of(10, 0));
        assertThat(SupportOrder.IMAGE_RESTORE_LAYOUT).isEqualTo(WordPressPriority.of(10, 0));
        assertThat(SupportOrder.IMAGE_RESTORE_DUOTONE).isEqualTo(WordPressPriority.of(10, 1));
        // BT6: the wrapper registry order, highest priority first
        List<String> order = List.of(
                "align",
                "custom-classname",
                "generated-classname",
                "colors",
                "typography",
                "border",
                "spacing",
                "dimensions",
                "shadow",
                "aria-label",
                "anchor");
        assertThat(SupportOrder.WRAPPER_POSITIONS).hasSize(order.size());
        for (int i = 0; i < order.size(); i++) {
            assertThat(SupportOrder.WRAPPER_POSITIONS.get(order.get(i))).isEqualTo(1100 - 100 * i);
        }
    }

    /** PHP's (string) cast and (string) round(x, 3), as php answered for each value. */
    @Test
    void phpNumberText() {
        assertThat(PhpText.number(1.0)).isEqualTo("1");
        assertThat(PhpText.number(-0.0)).isEqualTo("-0");
        assertThat(PhpText.number(0.1 + 0.2)).isEqualTo("0.3");
        assertThat(PhpText.number(1.0 / 3)).isEqualTo("0.33333333333333");
        assertThat(PhpText.number(1e20)).isEqualTo("1.0E+20");
        assertThat(PhpText.number(123456789012345.678)).isEqualTo("1.2345678901235E+14");
        assertThat(PhpText.round3(0.0005)).isEqualTo("0.001");
        assertThat(PhpText.round3(1.0005)).isEqualTo("1.001");
        assertThat(PhpText.round3(2.5e-4)).isEqualTo("0");
        assertThat(PhpText.round3(1.2345)).isEqualTo("1.235");
        assertThat(PhpText.round3(-0.0005)).isEqualTo("-0.001");
        assertThat(PhpText.round3(0.1 + 0.2)).isEqualTo("0.3");
        assertThat(PhpText.round3(1234.5675)).isEqualTo("1234.568");
        assertThat(PhpText.round3(1e20)).isEqualTo("1.0E+20");
        assertThat(PhpText.round3(0.1)).isEqualTo("0.1");
        assertThat(PhpText.round3(2)).isEqualTo("2");
        assertThat(PhpText.round3(2.5)).isEqualTo("2.5");
        assertThat(PhpText.round3(1.0)).isEqualTo("1");
        assertThat(PhpText.round3(-0.0)).isEqualTo("-0");
        assertThat(PhpText.round3(0.0015)).isEqualTo("0.002");
        assertThat(PhpText.round3(0.0025)).isEqualTo("0.003");
        assertThat(PhpText.round3(1.0 / 3)).isEqualTo("0.333");
        assertThat(PhpText.round3(123456789012345.678)).isEqualTo("1.2345678901235E+14");
        assertThat(PhpText.round3(5e-324)).isEqualTo("0");
        assertThat(PhpText.round3(1e15)).isEqualTo("1.0E+15");
        assertThat(PhpText.round3(0.9995)).isEqualTo("1");
        assertThat(PhpText.round3(0.0004999999999999999)).isEqualTo("0");
        assertThat(PhpText.round3(Double.POSITIVE_INFINITY)).isEqualTo("INF");
    }

    /** Every dumped theme loads, with the facts the readers relied on. */
    @Test
    void themeFixturesLoad() {
        assertThat(ThemeFixture.THEMES).hasSize(11);
        for (String name : ThemeFixture.THEMES) {
            ThemeFixture theme = ThemeFixture.load(name);
            assertThat(theme.theme()).isEqualTo(name);
            assertThat(theme.themeSupports().stylesheet()).isEqualTo(name);
            assertThat(theme.globalSettings()
                            .settings()
                            .get("color")
                            .get("palette")
                            .get("default"))
                    .isNotNull();
            assertThat(theme.globalSettings().style("spacing", "blockGap")).isPresent();
            assertThat(theme.blockStyles().has("core/group", "tight")).as(name).isTrue();
            assertThat(theme.blockStyles().has("core/group", "default")).isFalse();
            assertThat(theme.blockStyles().has("core/nope", "tight")).isFalse();
            assertThat(theme.themeSupports().has("core-block-patterns")).isTrue();
            assertThat(theme.themeSupports().has("nope")).isFalse();
            assertThat(theme.themeSupports().contentWidth()).isEqualTo(OptionalInt.empty());
            boolean blockTheme = Map.of("classic", false, "classicsup", false, "nolayout", false, "qwclassic", false)
                    .getOrDefault(name, true);
            assertThat(theme.themeSupports().blockTheme()).as(name).isEqualTo(blockTheme);
            assertThat(theme.globalSettings().themeHasThemeJson()).as(name).isEqualTo(blockTheme);
            assertThat(theme.themeSupports().has("html5")).as(name).isEqualTo(blockTheme);
            assertThat(theme.themeSupports().has("html5", "caption")).as(name).isEqualTo(blockTheme);
            assertThat(theme.themeSupports().has("html5", "nope")).isFalse();
        }
        ThemeFixture classicsup = ThemeFixture.load("classicsup");
        assertThat(classicsup.themeSupports().has("appearance-tools")).isTrue();
        assertThat(classicsup.themeSupports().has("appearance-tools", "anything"))
                .isTrue();
        assertThat(classicsup.themeSupports().has("border")).isTrue();
        assertThat(classicsup.globalSettings().setting("spacing", "blockGap"))
                .map(JsonNode::asBoolean)
                .contains(true);
        assertThat(classicsup.globalSettings().setting("position", "sticky"))
                .map(JsonNode::asBoolean)
                .contains(true);
        ThemeFixture nolayout = ThemeFixture.load("nolayout");
        assertThat(nolayout.themeSupports().has("disable-layout-styles")).isTrue();
        assertThat(ThemeFixture.load("classic").themeSupports().has("disable-layout-styles"))
                .isFalse();
        ThemeFixture block = ThemeFixture.load("block");
        assertThat(block.globalSettings().setting("layout", "wideSize"))
                .map(JsonNode::asText)
                .contains("1200px");
        assertThat(block.globalSettings().setting("typography", "fluid"))
                .map(JsonNode::asBoolean)
                .contains(true);
        assertThat(block.globalSettings().style("blocks", "core/group", "variations", "tight", "spacing", "blockGap"))
                .map(JsonNode::asText)
                .contains("3px");
        ThemeFixture twentytwentyfive = ThemeFixture.load("twentytwentyfive");
        assertThat(twentytwentyfive.blockStyles().has("core/list", "checkmark-list"))
                .isTrue();
        assertThat(twentytwentyfive.themeSupports().has("post-formats", "aside"))
                .isTrue();
        assertThat(twentytwentyfive.themeSupports().has("post-formats", "nope")).isFalse();
        assertThatThrownBy(() -> ThemeFixture.load("nope")).isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * The classic fixture is the shipped stub: the same settings, and the same styles apart from the placeholder the
     * probe type qw/layout-default-gap adds (BS "Theme.json settings dependence": a block with an
     * __experimentalDefault gap gets a null blockGap placeholder).
     */
    @Test
    void classicFixtureEqualsTheShippedStub() {
        GlobalSettings stub = new ClassicGlobalSettings();
        for (String name : List.of("classic", "qwclassic")) {
            FixedGlobalSettings fixture = ThemeFixture.load(name).globalSettings();
            assertThat(fixture.themeHasThemeJson()).isFalse();
            assertThat(fixture.settings()).as(name).isEqualTo(stub.settings());
            ObjectNode styles = (ObjectNode) fixture.styles();
            ObjectNode blocks = (ObjectNode) styles.get("blocks");
            assertThat(blocks.get("qw/layout-default-gap"))
                    .isEqualTo(SupportTestBlocks.json("{\"spacing\":{\"blockGap\":null}}"));
            List<String> probeKeys = new ArrayList<>();
            blocks.fieldNames().forEachRemaining(key -> {
                if (!key.startsWith("core/")) {
                    probeKeys.add(key);
                }
            });
            assertThat(probeKeys).containsExactly("qw/layout-default-gap");
            blocks.remove("qw/layout-default-gap");
            assertThat(styles).as(name).isEqualTo(stub.styles());
            // the keys the BS table names
            assertThat(fixture.setting("spacing", "blockGap"))
                    .hasValueSatisfying(n -> assertThat(n.isNull()).isTrue());
            assertThat(fixture.setting("useRootPaddingAwareAlignments"))
                    .map(JsonNode::asBoolean)
                    .contains(false);
            assertThat(fixture.setting("viewport")).isEmpty();
            assertThat(fixture.style("spacing", "blockGap"))
                    .map(JsonNode::asText)
                    .contains("24px");
            assertThat(fixture.style("blocks", "core/columns", "spacing", "blockGap"))
                    .hasValueSatisfying(n -> assertThat(n.isNull()).isTrue());
            assertThat(fixture.setting("position")).isEmpty();
            assertThat(fixture.setting("typography", "fluid")).isEmpty();
            assertThat(fixture.setting("layout")).isEmpty();
            assertThat(fixture.setting("appearanceTools"))
                    .map(JsonNode::asBoolean)
                    .contains(false);
        }
    }

    /** The default registry answers from the types' styles lists. */
    @Test
    void defaultBlockStylesComeFromTheTypes() {
        Optional<BlockType> button = Optional.of(CoreBlockFixtures.type("core/button"));
        assertThat(DefaultRegisteredBlockStyles.declares(button, "fill")).isTrue();
        assertThat(DefaultRegisteredBlockStyles.declares(button, "outline")).isTrue();
        assertThat(DefaultRegisteredBlockStyles.declares(button, "default")).isFalse();
        assertThat(DefaultRegisteredBlockStyles.declares(Optional.of(CoreBlockFixtures.type("core/group")), "tight"))
                .isFalse();
        assertThat(DefaultRegisteredBlockStyles.declares(Optional.empty(), "fill"))
                .isFalse();
    }
}
