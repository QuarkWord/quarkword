package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpthemejson.SheetFixtures.blockStyles;
import static org.quarkword.lib.wpthemejson.SheetFixtures.document;
import static org.quarkword.lib.wpthemejson.SheetFixtures.styles;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The rules of the root, element and block nodes. */
class BlockRulesTest {

    @Test
    void ha53WrappingRules() {
        ThemeJson doc = document("{\"version\":3,\"styles\":{\"elements\":{\"link\":{\"color\":{\"text\":\"red\"}},"
                + "\"cite\":{\"typography\":{\"fontStyle\":\"italic\"}},"
                + "\"caption\":{\"typography\":{\"fontSize\":\"0.8rem\"}}}}}");
        String css = blockStyles(doc);
        // element-only selectors print plain, class-based ones inside :root :where()
        assertThat(css)
                .startsWith("a:where(:not(.wp-element-button)){color: red;}:root :where(.wp-element-caption, ")
                .endsWith("){font-size: 0.8rem;}cite{font-style: italic;}");
    }

    @Test
    void ha53ButtonPercentWidth() {
        assertThat(blockStyles(document("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/btn\":{\"dimensions\":"
                        + "{\"width\":\"50%\"}}}}}")))
                .isEqualTo(":root :where(.wp-block-button){width: calc(50 * 1% - (var(--wp--style--block-gap, 0.5em)"
                        + " * (1 - 50 / 100)));}");
        // a dimension preset of the document holding a percentage
        assertThat(blockStyles(document("{\"version\":3,\"settings\":{\"dimensions\":{\"dimensionSizes\":"
                        + "[{\"slug\":\"third\",\"size\":\"33.3%\",\"name\":\"Third\"}]}},\"styles\":{\"blocks\":"
                        + "{\"qwtj/btn\":{\"dimensions\":{\"width\":\"var:preset|dimension|third\"}}}}}")))
                .isEqualTo(":root :where(.wp-block-button){width: calc(33.3 * 1% - (var(--wp--style--block-gap,"
                        + " 0.5em) * (1 - 33.3 / 100)));}");
    }

    @Test
    void ha53SeparatorColor() {
        String background =
                "{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/sep\":{\"color\":" + "{\"background\":\"#999\"}}}}}";
        assertThat(blockStyles(document(background)))
                .isEqualTo(":root :where(.wp-block-separator){background-color: #999;color: #999;}");
        assertThat(blockStyles(document("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/sep\":{\"color\":"
                        + "{\"background\":\"#999\"},\"border\":{\"color\":\"#111\"}}}}}")))
                .isEqualTo(":root :where(.wp-block-separator){background-color: #999;border-color: #111;}");
    }

    @Test
    void ha53HtmlMinHeightForRootBackground() {
        assertThat(blockStyles(document(
                        "{\"version\":3,\"styles\":{\"color\":{\"gradient\":\"linear-gradient(red,blue)\"}}}")))
                .isEqualTo("html{min-height: calc(100% - var(--wp-admin--admin-bar--height, 0px));}"
                        + "body{background: linear-gradient(red,blue);}");
    }

    @Test
    void ha53FeatureSelectorsTakeTheirDeclarations() {
        assertThat(blockStyles(document("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/feat\":{\"color\":"
                        + "{\"text\":\"red\"},\"typography\":{\"fontSize\":\"12px\",\"lineHeight\":\"2\"},\"spacing\":"
                        + "{\"margin\":{\"top\":\"1px\"}},\"css\":\"a:b\"}}}}")))
                .isEqualTo(":root :where(.s){margin-top: 1px;}:root :where(.s .c){color: red;}"
                        + ":root :where(.s .fs){font-size: 12px;}:root :where(.s .t){line-height: 2;}"
                        + ":root :where(.s-css){a:b}");
    }

    @Test
    void ha53ScalarFeatureSelectorsAreArrayKeys() {
        Map<String, String> keys = new LinkedHashMap<>();
        keys.put("5", "5");
        keys.put("1.5", "1");
        keys.put("true", "1");
        keys.put("false", "0");
        keys.put("1e20", "7766279631452241920");
        keys.put("-1e20", "-7766279631452241920");
        keys.forEach((selector, key) -> {
            ObjectNode data = (ObjectNode) SanitizerTest.json("{\"typography\":{\"fontSize\":\"2px\"}}");
            Map<String, List<Rulesets.Declaration>> rules = BlockRules.featureDeclarations(
                    SanitizerTest.json(
                            "{\"root\":\".q\",\"typography\":{\"root\":\".t\",\"fontSize\":" + selector + "}}"),
                    data,
                    "qwtj/q",
                    JsonNodeFactory.instance.objectNode(),
                    JsonNodeFactory.instance.objectNode(),
                    new ArrayList<>());
            assertThat(rules.keySet()).as(selector).containsExactly(key, ".t");
            assertThat(Rulesets.toRuleset(":root :where(" + key + ")", rules.get(key)))
                    .isEqualTo(":root :where(" + key + "){font-size: 2px;}");
        });
    }

    @Test
    void ha47RefsResolveInFeatureRules() {
        assertThat(blockStyles(document("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"},\"blocks\":"
                        + "{\"qwtj/feat\":{\"color\":{\"text\":{\"ref\":\"styles.color.text\"}}}}}}")))
                .isEqualTo("body{color: red;}:root :where(.s .c){color: red;}");
    }

    @Test
    void ha53DuotoneFilterOnTheDuotoneSelector() {
        assertThat(blockStyles(document("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/duo\":{\"filter\":"
                        + "{\"duotone\":\"var(--wp--preset--duotone--ink)\"}},\"qwtj/g\":{\"filter\":"
                        + "{\"duotone\":\"var(--x)\"}}}}}")))
                .isEqualTo(".wp-block-qwtj-duo img{filter: var(--wp--preset--duotone--ink);}");
        assertThat(blockStyles(document(
                        "{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/duo\":{\"filter\":{\"duotone\":\"unset\"}}}}}")))
                .isEmpty();
    }

    @Test
    void ha54PseudoStateResponsive() {
        assertThat(blockStyles(document("{\"version\":3,\"settings\":{\"viewport\":{\"mobile\":\"600px\"}},"
                        + "\"styles\":{\"blocks\":{\"qwtj/g\":{\"@mobile\":{\"color\":{\"text\":\"blue\"}}}}}}")))
                .isEqualTo("@media (width <= 600px){:root :where(.wp-block-qwtj-g){color: blue;}}");
        assertThat(blockStyles(document("{\"version\":3,\"styles\":{\"elements\":{\"link\":{\"color\":{\"text\":"
                        + "\"red\"},\":hover\":{\"color\":{\"text\":\"#f00\"}}}}}}")))
                .isEqualTo("a:where(:not(.wp-element-button)){color: red;}"
                        + ":root :where(a:where(:not(.wp-element-button)):hover){color: #f00;}");
    }

    @Test
    void ha55NoVariationRulesInGlobalStyles() {
        ThemeJson doc = document("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/g\":{\"color\":{\"text\":\"red\"},"
                + "\"variations\":{\"outline\":{\"color\":{\"text\":\"navy\"}}}}}}}");
        assertThat(blockStyles(doc)).isEqualTo(":root :where(.wp-block-qwtj-g){color: red;}");
        assertThat(styles(
                        doc,
                        StylesheetOptions.defaults()
                                .withSkipRootLayoutStyles(true)
                                .withIncludeBlockStyleVariations(true)))
                .isEqualTo(":root :where(.wp-block-qwtj-g){color: red;}"
                        + ":root :where(.wp-block-qwtj-g.is-style-outline){color: navy;}");
    }

    private static final StylesheetOptions VARIATIONS =
            StylesheetOptions.defaults().withSkipRootLayoutStyles(true).withIncludeBlockStyleVariations(true);

    @Test
    void ha55VariationRulesWhenAsked() {
        // feature rules, declarations, layout rules from the variation's gap, custom CSS, then its viewports
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":true}},\"styles\":"
                + "{\"blocks\":{\"qwtj/btnlay\":{\"variations\":{\"v\":{\"color\":{\"text\":\"c\"},\"spacing\":"
                + "{\"blockGap\":\"2px\"},\"css\":\"k:l\",\"@mobile\":{\"color\":{\"text\":\"m\"}}}}}}}}");
        assertThat(styles(doc, VARIATIONS))
                .isEqualTo(":root :where(.bl.is-style-v .c){color: c;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-flow) > :first-child{margin-block-start: 0;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-flow) > :last-child{margin-block-end: 0;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-flow) > *{margin-block-start: 2px;"
                        + "margin-block-end: 0;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-constrained) > :first-child"
                        + "{margin-block-start: 0;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-constrained) > :last-child{margin-block-end: 0;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-constrained) > *{margin-block-start: 2px;"
                        + "margin-block-end: 0;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-flex){gap: 2px;}"
                        + ":root :where(.bl.is-style-v.bl-is-layout-grid){gap: 2px;}"
                        + ":root :where(.bl.is-style-v){k:l}"
                        + "@media (width <= 480px){:root :where(.bl.is-style-v .c){color: m;}}");
    }

    @Test
    void ha55VariationPseudoClassesAndViewportElements() {
        // the pseudo classes of a viewport's elements print after the variation's own pseudo classes
        ThemeJson doc = document("{\"version\":3,\"styles\":{\"blocks\":{\"core/navigation-link\":{\"variations\":"
                + "{\"outline\":{\":hover\":{\"color\":{\"text\":\"h\"}},\"@mobile\":{\"elements\":{\"link\":"
                + "{\"color\":{\"text\":\"l\"},\":hover\":{\"color\":{\"text\":\"lh\"}}}}}}}}}}}");
        assertThat(styles(doc, VARIATIONS))
                .isEqualTo("@media (width <= 480px){:root :where(.wp-block-navigation-link.is-style-outline"
                        + " a:where(:not(.wp-element-button))){color: l;}}"
                        + ":root :where(.wp-block-navigation-link.is-style-outline:hover){color: h;}"
                        + "@media (width <= 480px){:root :where(.wp-block-navigation-link.is-style-outline"
                        + " a:where(:not(.wp-element-button)):hover){color: lh;}}");
    }

    @Test
    void ha55VariationFeatureSelectorLosesItsPrefix() {
        assertThat(styles(
                        document("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/pfx\":{\"variations\":{\"v\":"
                                + "{\"color\":{\"text\":\"red\"}}}}}}}"),
                        VARIATIONS))
                .isEqualTo(":root :where(.c.is-style-v){color: red;}");
    }

    @Test
    void ha53ButtonWidthPresetFromTheButtonBlock() {
        // the presets are the button block's, then the root's, whatever block the width is on
        assertThat(blockStyles(document("{\"version\":3,\"settings\":{\"dimensions\":{\"dimensionSizes\":"
                        + "[{\"slug\":\"half\",\"size\":\"20%\",\"name\":\"h\"}]},\"blocks\":{\"qwtj/btn\":"
                        + "{\"dimensions\":{\"dimensionSizes\":[{\"slug\":\"half\",\"size\":\"50%\","
                        + "\"name\":\"h\"}]}}}},"
                        + "\"styles\":{\"blocks\":{\"qwtj/btn\":{\"dimensions\":{\"width\":"
                        + "\"var:preset|dimension|half\"}}}}}")))
                .isEqualTo(":root :where(.wp-block-button){width: calc(20 * 1% - (var(--wp--style--block-gap, 0.5em)"
                        + " * (1 - 20 / 100)));}");
        // the button block's list of an origin hides the root's list of that origin
        assertThat(blockStyles(document("{\"version\":3,\"settings\":{\"dimensions\":{\"dimensionSizes\":"
                        + "[{\"slug\":\"half\",\"size\":\"20%\",\"name\":\"h\"}]},\"blocks\":{\"core/button\":"
                        + "{\"dimensions\":{\"dimensionSizes\":[{\"slug\":\"other\",\"size\":\"50%\","
                        + "\"name\":\"o\"}]}}}},"
                        + "\"styles\":{\"blocks\":{\"qwtj/btn\":{\"dimensions\":{\"width\":"
                        + "\"var:preset|dimension|half\"}}}}}")))
                .isEqualTo(":root :where(.wp-block-button){width: var(--wp--preset--dimension--half);}");
    }

    @Test
    void ha33RootSelectorOnBodySettings() {
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"blocks\":{\"qwtj/body\":{\"color\":{\"palette\":"
                + "[{\"slug\":\"b\",\"color\":\"#111\",\"name\":\"B\"}]}}}},"
                + "\"styles\":{\"color\":{\"text\":\"red\"}}}");
        assertThat(doc.stylesheet(
                        java.util.EnumSet.of(StylesheetType.VARIABLES, StylesheetType.PRESETS),
                        java.util.EnumSet.allOf(Origin.class),
                        StylesheetOptions.defaults().withRootSelector(".rt")))
                .isEqualTo(".rt{--wp--preset--color--b: #111;}"
                        + ":where(.rt).has-b-color{color: var(--wp--preset--color--b) !important;}"
                        + ":where(.rt).has-b-background-color{background-color: var(--wp--preset--color--b)"
                        + " !important;}"
                        + ":where(.rt).has-b-border-color{border-color: var(--wp--preset--color--b) !important;}");
        // on body itself the classes stand alone, as on the root
        assertThat(SheetFixtures.sheet(doc, java.util.EnumSet.of(StylesheetType.PRESETS)))
                .startsWith(".has-b-color{color: var(--wp--preset--color--b) !important;}")
                .doesNotContain(":where(body)");
    }

    @Test
    void ha29SelectorsDropFeatureSelectors() {
        // the block declares selectors, so the old feature selector of its supports is not used
        assertThat(blockStyles(document("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/search\":{\"typography\":"
                        + "{\"fontSize\":\"12px\"}}}}}")))
                .isEqualTo(":root :where(.wp-block-qwtj-search){font-size: 12px;}");
    }

    @Test
    void stylesForBlockIsOneNodesRules() {
        ThemeJson doc = document(
                "{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/sep\":{\"color\":" + "{\"background\":\"#999\"}}}}}");
        List<StyleNode> nodes = doc.styleNodes(false, false);
        assertThat(nodes.get(1).name()).isEqualTo("qwtj/sep");
        assertThat(doc.stylesForBlock(nodes.get(1)))
                .isEqualTo(":root :where(.wp-block-separator){background-color: #999;color: #999;}");
        assertThat(doc.stylesForBlock(new StyleNode(List.of("styles"), null, null, null, null, List.of())))
                .isEmpty();
    }

    @Test
    void arrayCustomCssIsReadAsAbsent() {
        // PHP stops with a type error on custom CSS that is an array; the library prints nothing for it
        ThemeJson doc = SheetFixtures.ENVIRONMENT.create(
                SheetFixtures.json("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"},\"css\":[\"x\"]}}"),
                Origin.THEME);
        assertThat(styles(
                        doc,
                        StylesheetOptions.defaults()
                                .withSkipRootLayoutStyles(true)
                                .withScope(".sc")))
                .isEqualTo(":root :where(.sc body){color: red;}");
    }
}
