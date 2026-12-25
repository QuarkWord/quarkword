package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Preset variables and classes. Unit expectations are WordPress's answers for the same documents on the own block
 * types of {@code style-cases.json}; the parity methods compare whole theme chains with a booted WordPress.
 */
class PresetCssTest {

    private static final JsonNode NONE = PhpArrays.NODES.objectNode();

    /** A palette keyed by all four origins; {@code x} in each but the blocks origin, with its own colour. */
    static final String KEYED = "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"d1\","
            + "\"color\":\"#d1\"},{\"slug\":\"x\",\"color\":\"#xd\"}],\"theme\":[{\"slug\":\"t1\",\"color\":\"#t1\"},"
            + "{\"slug\":\"x\",\"color\":\"#xt\"}],\"custom\":[{\"slug\":\"c1\",\"color\":\"#c1\"},{\"slug\":\"x\","
            + "\"color\":\"#xc\"}],\"blocks\":[{\"slug\":\"b1\",\"color\":\"#b1\",\"name\":\"b1\"}]}}}}";

    /** The presets of own block types with feature selectors, several parts, an empty and a {@code "0"} root. */
    static final String OWN_BLOCKS = "{\"version\":3,\"settings\":{\"blocks\":{\"qwtj/feat\":" + presets()
            + ",\"qwtj/multi\":" + presets() + ",\"qwtj/empty-root\":" + presets() + ",\"qwtj/zero\":" + presets()
            + "}}}";

    private static String presets() {
        return "{\"color\":{\"palette\":[{\"slug\":\"b1\",\"color\":\"#b1\"}]},\"dimensions\":{\"dimensionSizes\":"
                + "[{\"slug\":\"d1\",\"size\":\"1px\"}]},\"spacing\":{\"spacingSizes\":[{\"slug\":\"s1\",\"size\":"
                + "\"2px\"}]},\"typography\":{\"fontSizes\":[{\"slug\":\"f1\",\"size\":\"3px\"}],\"fontFamilies\":"
                + "[{\"slug\":\"ff\",\"fontFamily\":\"x\"}]},\"custom\":{\"a\":1}}";
    }

    private static String variables(String document, Collection<Origin> origins) {
        ThemeJson doc = StyleNodesTest.ownEnvironment().create(SanitizerTest.json(document), Origin.THEME);
        return PresetCss.variables(doc.tree(), doc.settingNodes(), origins, NONE, new ArrayList<>());
    }

    private static String classes(String document, Collection<Origin> origins) {
        ThemeJson doc = StyleNodesTest.ownEnvironment().create(SanitizerTest.json(document), Origin.THEME);
        return PresetCss.classes(doc.tree(), doc.settingNodes(), origins);
    }

    @Test
    void ha38OriginOrderAndPositions() {
        // a later origin's value takes the first position of its slug
        assertThat(variables(KEYED, List.of(Origin.values())))
                .isEqualTo(":root{--wp--preset--color--d-1: #d1;--wp--preset--color--x: #xc;--wp--preset--color--b-1:"
                        + " #b1;--wp--preset--color--t-1: #t1;--wp--preset--color--c-1: #c1;}");
        // the origins print in the order asked for
        assertThat(variables(KEYED, List.of(Origin.CUSTOM, Origin.THEME, Origin.DEFAULT)))
                .isEqualTo(":root{--wp--preset--color--c-1: #c1;--wp--preset--color--x: #xd;--wp--preset--color--t-1:"
                        + " #t1;--wp--preset--color--d-1: #d1;}");
        assertThat(variables(KEYED, List.of())).isEmpty();
        // an item without its value takes no position
        String noValue = "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"x\"}],"
                + "\"theme\":[{\"slug\":\"a\",\"color\":\"#a\"},{\"slug\":\"x\",\"color\":\"#x\"}]}}}}";
        assertThat(variables(noValue, List.of(Origin.values())))
                .isEqualTo(":root{--wp--preset--color--a: #a;--wp--preset--color--x: #x;}");
    }

    @Test
    void ha38FeatureSelectorTargets() {
        // per block: the block's rule first, then one rule per feature selector its presets go to
        assertThat(variables(OWN_BLOCKS, List.of(Origin.values())))
                .isEqualTo(".f{--wp--preset--spacing--s-1: 2px;--wp--preset--dimension--d-1: 1px;--wp--custom--a: 1;}"
                        + ".fc{--wp--preset--color--b-1: #b1;}"
                        + ".ft{--wp--preset--font-size--f-1: 3px;--wp--preset--font-family--ff: x;}"
                        + ".m1, .m2{--wp--preset--color--b-1: #b1;--wp--preset--font-size--f-1: 3px;"
                        + "--wp--preset--font-family--ff: x;--wp--preset--spacing--s-1: 2px;"
                        + "--wp--preset--dimension--d-1: 1px;--wp--custom--a: 1;}"
                        + "{--wp--preset--color--b-1: #b1;--wp--preset--font-size--f-1: 3px;"
                        + "--wp--preset--font-family--ff: x;--wp--preset--spacing--s-1: 2px;"
                        + "--wp--preset--dimension--d-1: 1px;--wp--custom--a: 1;}"
                        + "0{--wp--preset--color--b-1: #b1;--wp--preset--font-size--f-1: 3px;"
                        + "--wp--preset--font-family--ff: x;--wp--preset--spacing--s-1: 2px;"
                        + "--wp--preset--dimension--d-1: 1px;--wp--custom--a: 1;}");
        assertThat(PresetCss.featureSelector(SanitizerTest.json("{\"color\":{\"root\":\"\"}}"), "color", ".d"))
                .isEmpty();
        assertThat(PresetCss.featureSelector(SanitizerTest.json("{\"color\":{\"text\":\".t\"}}"), "color", ".d"))
                .isEqualTo(".d");
        assertThat(PresetCss.featureSelector(SanitizerTest.json("{\"color\":{\"root\":5}}"), "color", ".d"))
                .isEqualTo(".d");
    }

    @Test
    void ha39ClassesGroupedByClass() {
        String document = "{\"version\":3,\"settings\":{\"dimensions\":{\"aspectRatios\":[{\"slug\":\"sq\",\"ratio\":"
                + "\"1\"}]},\"color\":{\"palette\":[{\"slug\":\"p\",\"color\":\"#p\"},"
                + "{\"slug\":\"q\",\"color\":\"#q\"}],"
                + "\"gradients\":[{\"slug\":\"g\",\"gradient\":\"linear-gradient(red,blue)\"}]},\"typography\":"
                + "{\"fontSizes\":[{\"slug\":\"fs\",\"size\":\"1px\"}],\"fontFamilies\":[{\"slug\":\"ff\","
                + "\"fontFamily\":"
                + "\"serif\"}]}}}";
        assertThat(classes(document, List.of(Origin.values())))
                .isEqualTo(".has-p-color{color: var(--wp--preset--color--p) !important;}"
                        + ".has-q-color{color: var(--wp--preset--color--q) !important;}"
                        + ".has-p-background-color{background-color: var(--wp--preset--color--p) !important;}"
                        + ".has-q-background-color{background-color: var(--wp--preset--color--q) !important;}"
                        + ".has-p-border-color{border-color: var(--wp--preset--color--p) !important;}"
                        + ".has-q-border-color{border-color: var(--wp--preset--color--q) !important;}"
                        + ".has-g-gradient-background{background: var(--wp--preset--gradient--g) !important;}"
                        + ".has-fs-font-size{font-size: var(--wp--preset--font-size--fs) !important;}"
                        + ".has-ff-font-family{font-family: var(--wp--preset--font-family--ff) !important;}");
        // each slug once, at its first position, whatever the origin; items without a value still get classes
        assertThat(classes(KEYED, List.of(Origin.CUSTOM, Origin.THEME)))
                .startsWith(".has-c-1-color{color: var(--wp--preset--color--c-1) !important;}"
                        + ".has-x-color{color: var(--wp--preset--color--x) !important;}"
                        + ".has-t-1-color{color: var(--wp--preset--color--t-1) !important;}"
                        + ".has-c-1-background-color{");
    }

    @Test
    void ha39BlockClassesWrapped() {
        String css = classes(OWN_BLOCKS, List.of(Origin.values()));
        assertThat(css)
                .startsWith(":where(.f).has-b-1-color{color: var(--wp--preset--color--b-1) !important;}"
                        + ":where(.f).has-b-1-background-color{background-color: var(--wp--preset--color--b-1)"
                        + " !important;}")
                .contains(":where(.m1, .m2).has-b-1-color{color: var(--wp--preset--color--b-1) !important;}")
                // an empty selector leaves the class alone; "0" is a selector
                .contains(".has-f-1-font-size{font-size: var(--wp--preset--font-size--f-1) !important;}"
                        + ".has-ff-font-family{font-family: var(--wp--preset--font-family--ff) !important;}"
                        + ":where(0).has-b-1-color{");
    }

    @Test
    void ha40DuotoneHasNoVariable() {
        String document = "{\"version\":3,\"settings\":{\"color\":{\"duotone\":[{\"slug\":\"du\",\"colors\":[\"#000\","
                + "\"#fff\"]}],\"palette\":[{\"slug\":\"p\",\"color\":\"#p\"}]}}}";
        assertThat(variables(document, List.of(Origin.values()))).isEqualTo(":root{--wp--preset--color--p: #p;}");
        assertThat(classes(document, List.of(Origin.values()))).doesNotContain("du");
    }

    @Test
    void ha34BlocksOriginNeverPrints() {
        // the global stylesheet asks for the default, theme and custom presets only: the blocks origin's never print,
        // though the writer prints them when asked
        List<Origin> global = List.of(Origin.DEFAULT, Origin.THEME, Origin.CUSTOM);
        assertThat(variables(KEYED, global)).doesNotContain("b-1");
        assertThat(classes(KEYED, global)).doesNotContain("b-1");
        assertThat(variables(KEYED, List.of(Origin.BLOCKS))).isEqualTo(":root{--wp--preset--color--b-1: #b1;}");
    }

    @Test
    void slugsAsWordPressReadsThem() {
        String document = "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":10,\"color\":\"#10\"},"
                + "{\"slug\":\"10\",\"color\":\"#ten\"},{\"color\":\"#noslug\"},{\"slug\":true,\"color\":\"#true\"},"
                + "{\"slug\":\"a/b\",\"color\":\"#ab\"},{\"slug\":\"nocolor\"},{\"slug\":\"numcolor\",\"color\":5},"
                + "{\"slug\":\"brandPrimary\",\"color\":\"#bp\"},{\"slug\":\"\",\"color\":\"#empty\"},{\"slug\":1.5,"
                + "\"color\":\"#float\"}]}}}";
        assertThat(variables(document, List.of(Origin.values())))
                .isEqualTo(":root{--wp--preset--color--10: #ten;--wp--preset--color--: #empty;--wp--preset--color--1:"
                        + " #true;--wp--preset--color--a-b: #ab;--wp--preset--color--numcolor: 5;"
                        + "--wp--preset--color--brand-primary: #bp;--wp--preset--color--1-5: #float;}");
    }

    @Test
    void fontSizesFollowTheNodeSettingsOverTheSite() {
        // the root's fluid setting does not reach a block whose own typography settings hide it
        String document = "{\"version\":3,\"settings\":{\"typography\":{\"fluid\":true,\"fontSizes\":[{\"slug\":\"r\","
                + "\"size\":\"2rem\"}]},\"blocks\":{\"qwtj/feat\":{\"typography\":{\"fontSizes\":[{\"slug\":\"b\","
                + "\"size\":\"2rem\"}]}}}}}";
        assertThat(variables(document, List.of(Origin.values())))
                .isEqualTo(
                        ":root{--wp--preset--font-size--r: clamp(1.25rem, 1.25rem + ((1vw - 0.2rem) * 0.938), 2rem);}"
                                + ".ft{--wp--preset--font-size--b: 2rem;}");
    }

    /**
     * Preset items WordPress stops on (a text item, a list as the slug) are read as absent: the other items print as
     * WordPress prints them without the unreadable ones.
     */
    @Test
    void shapesWordPressStopsOnAreReadAsAbsent() {
        String document = "{\"version\":3,\"settings\":{\"color\":{\"palette\":[\"x\",{\"slug\":[\"q\"],\"color\":"
                + "\"#q\"},{\"slug\":\"p\",\"color\":\"#p\"}]}}}";
        assertThat(variables(document, List.of(Origin.values()))).isEqualTo(":root{--wp--preset--color--p: #p;}");
        assertThat(classes(document, List.of(Origin.values())))
                .isEqualTo(".has-p-color{color: var(--wp--preset--color--p) !important;}"
                        + ".has-p-background-color{background-color: var(--wp--preset--color--p) !important;}"
                        + ".has-p-border-color{border-color: var(--wp--preset--color--p) !important;}");
    }

    /** The default and theme palettes of whole theme chains; positions without literal default values. */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha38ThemeValueAtTheDefaultPosition() throws Exception {
        ThemeJsonParityTest.OriginContext context = ThemeJsonParityTest.originContext(
                "presets-defaults", "qwtj-defaults", "qwtj-defaults", null, null, null, null, false, false);
        Map<String, JsonNode> ours = OriginsParity.assertMatch(OriginsParity.cases(
                context,
                OriginsParity.calls(
                        "sheet",
                        OriginsParity.call("stylesheet", "merged", true)
                                .set("types", PhpArrays.NODES.arrayNode().add("variables")))));
        String css = ours.values().iterator().next().path("css").asText();
        String black = "--wp--preset--color--black: #111;";
        assertThat(css).contains(black);
        assertThat(css.indexOf(black)).isEqualTo(css.lastIndexOf("--wp--preset--color--black:"));
        assertThat(css.indexOf(black)).isLessThan(css.indexOf("--wp--preset--color--own: #222;"));
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha39OwnThemeBlockClassesMatchWordPress() throws Exception {
        ThemeJsonParityTest.OriginContext context = ThemeJsonParityTest.originContext(
                "presets-full", "qwtj-full", "qwtj-full", null, null, null, null, false, false);
        Map<String, JsonNode> ours = OriginsParity.assertMatch(OriginsParity.cases(
                context,
                OriginsParity.calls(
                        "sheet",
                        OriginsParity.call("stylesheet", "merged", true)
                                .set("types", PhpArrays.NODES.arrayNode().add("presets")))));
        String css = ours.values().iterator().next().path("css").asText();
        int btn = css.indexOf(").has-btn-color{color: var(--wp--preset--color--btn) !important;}");
        assertThat(btn).isPositive();
        assertThat(css.lastIndexOf(":where(", btn)).isNotNegative();
    }
}
