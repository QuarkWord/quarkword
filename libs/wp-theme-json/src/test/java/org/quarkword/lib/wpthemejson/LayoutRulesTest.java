package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpthemejson.SheetFixtures.blockStyles;
import static org.quarkword.lib.wpthemejson.SheetFixtures.document;
import static org.quarkword.lib.wpthemejson.SheetFixtures.styles;
import static org.quarkword.lib.wpthemejson.SheetFixtures.theme;

import org.junit.jupiter.api.Test;

/** The root layout rules and the layout rules of the root and of blocks that support a layout. */
class LayoutRulesTest {

    private static final StylesheetOptions DEFAULTS = StylesheetOptions.defaults();

    @Test
    void ha48RootLayoutSpacingStyle() {
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"layout\":{\"contentSize\":\"640px\"}},"
                + "\"styles\":{\"color\":{\"text\":\"red\"}}}");
        assertThat(styles(doc, DEFAULTS))
                .startsWith(":root { --wp--style--global--content-size: 640px;--wp--style--global--wide-size: 640px; }"
                        + ":where(body) { margin: 0; }.wp-site-blocks > .alignleft { float: left; margin-right: 2em; }")
                .endsWith("body{color: red;}");
        // a document without styles has no root node and no root layout rules
        assertThat(styles(document("{\"version\":3,\"settings\":{\"layout\":{\"contentSize\":\"640px\"}}}"), DEFAULTS))
                .isEmpty();
    }

    @Test
    void ha48UnsafeSizeBecomesInitial() {
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"layout\":{\"contentSize\":\"10px\","
                + "\"wideSize\":\"expression(alert(1))\"}},\"styles\":{\"color\":{\"text\":\"red\"}}}");
        assertThat(styles(doc, DEFAULTS))
                .startsWith(
                        ":root { --wp--style--global--content-size: 10px;--wp--style--global--wide-size: initial; }");
    }

    @Test
    void ha48RootGapPrintedAsItIs() {
        // block gap support without a root gap prints the empty value
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":true}},"
                + "\"styles\":{\"blocks\":{\"qwtj/cols\":{\"spacing\":{\"blockGap\":{\"top\":\"1rem\","
                + "\"left\":\"2rem\"}}}}}}");
        assertThat(styles(doc, DEFAULTS.withDisableLayoutStyles(true)))
                .isEqualTo(":where(body) { margin: 0; }.wp-site-blocks > .alignleft { float: left; margin-right: 2em; }"
                        + ".wp-site-blocks > .alignright { float: right; margin-left: 2em; }"
                        + ".wp-site-blocks > .aligncenter { justify-content: center; margin-left: auto;"
                        + " margin-right: auto; }"
                        + ":where(.wp-site-blocks) > * { margin-block-start: ; margin-block-end: 0; }"
                        + ":where(.wp-site-blocks) > :first-child { margin-block-start: 0; }"
                        + ":where(.wp-site-blocks) > :last-child { margin-block-end: 0; }"
                        + ":root { --wp--style--block-gap: ; }");
    }

    @Test
    void ha49BlockGapFalseActsAsSupport() throws Exception {
        assertThat(styles(theme("qwtj-gap-false"), DEFAULTS)).isEqualTo(styles(theme("qwtj-gap-true"), DEFAULTS));
        String withFalse = styles(
                document("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":false}},"
                        + "\"styles\":{\"spacing\":{\"blockGap\":\"1.5rem\"}}}"),
                DEFAULTS);
        assertThat(withFalse)
                .contains(":where(.wp-site-blocks) > * { margin-block-start: 1.5rem; margin-block-end: 0; }"
                        + ":where(.wp-site-blocks) > :first-child { margin-block-start: 0; }"
                        + ":where(.wp-site-blocks) > :last-child { margin-block-end: 0; }"
                        + ":root { --wp--style--block-gap: 1.5rem; }"
                        + ":root :where(.is-layout-flow) > :first-child{margin-block-start: 0;}")
                .contains(":root :where(.is-layout-flex){gap: 1.5rem;}:root :where(.is-layout-grid){gap: 1.5rem;}");
        assertThat(withFalse)
                .isEqualTo(styles(
                        document("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":true}},"
                                + "\"styles\":{\"spacing\":{\"blockGap\":\"1.5rem\"}}}"),
                        DEFAULTS));
    }

    @Test
    void ha50ObjectGapPrintsTwoValuesInMargin() {
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":true}},"
                + "\"styles\":{\"blocks\":{\"qwtj/cols\":{\"spacing\":{\"blockGap\":{\"top\":\"1rem\","
                + "\"left\":\"2rem\"}}}}}}");
        assertThat(blockStyles(doc))
                .isEqualTo(":root :where(.wp-block-qwtj-cols-is-layout-flow) > :first-child{margin-block-start: 0;}"
                        + ":root :where(.wp-block-qwtj-cols-is-layout-flow) > :last-child{margin-block-end: 0;}"
                        + ":root :where(.wp-block-qwtj-cols-is-layout-flow) > *{margin-block-start: 1rem 2rem;"
                        + "margin-block-end: 0;}"
                        + ":root :where(.wp-block-qwtj-cols-is-layout-constrained) > :first-child"
                        + "{margin-block-start: 0;}"
                        + ":root :where(.wp-block-qwtj-cols-is-layout-constrained) > :last-child"
                        + "{margin-block-end: 0;}"
                        + ":root :where(.wp-block-qwtj-cols-is-layout-constrained) > *{margin-block-start: 1rem 2rem;"
                        + "margin-block-end: 0;}"
                        + ":root :where(.wp-block-qwtj-cols-is-layout-flex){gap: 1rem 2rem;}"
                        + ":root :where(.wp-block-qwtj-cols-is-layout-grid){gap: 1rem 2rem;}");
    }

    @Test
    void ha50WithoutSupportFlexGridFallbacks() {
        // the theme's own block gap is ignored: the block type's default gap and the root's 0.5em print
        ThemeJson doc = document(
                "{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/cols\":{\"spacing\":" + "{\"blockGap\":\"4rem\"}}}}}");
        assertThat(blockStyles(doc))
                .isEqualTo(":where(.wp-block-qwtj-cols.is-layout-flex){gap: 2em;}"
                        + ":where(.wp-block-qwtj-cols.is-layout-grid){gap: 2em;}");
        assertThat(styles(doc, DEFAULTS))
                .contains(".wp-site-blocks > .aligncenter { justify-content: center; margin-left: auto;"
                        + " margin-right: auto; }:where(.is-layout-flex){gap: 0.5em;}:where(.is-layout-grid)"
                        + "{gap: 0.5em;}.is-layout-flow > .alignleft{")
                .doesNotContain("4rem");
    }

    @Test
    void ha50UnsafeGapDeclarationsDropped() {
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":true}},"
                + "\"styles\":{\"blocks\":{\"qwtj/g\":{\"spacing\":{\"blockGap\":\"url(javascript:alert(1))\"}}}}}");
        assertThat(blockStyles(doc))
                .isEqualTo(":root :where(.wp-block-qwtj-g-is-layout-flow) > :first-child{margin-block-start: 0;}"
                        + ":root :where(.wp-block-qwtj-g-is-layout-flow) > :last-child{margin-block-end: 0;}"
                        + ":root :where(.wp-block-qwtj-g-is-layout-flow) > *{margin-block-end: 0;}"
                        + ":root :where(.wp-block-qwtj-g-is-layout-constrained) > :first-child"
                        + "{margin-block-start: 0;}"
                        + ":root :where(.wp-block-qwtj-g-is-layout-constrained) > :last-child{margin-block-end: 0;}"
                        + ":root :where(.wp-block-qwtj-g-is-layout-constrained) > *{margin-block-end: 0;}");
    }

    @Test
    void ha50DisableLayoutStyles() {
        ThemeJson doc = document("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":true}},"
                + "\"styles\":{\"blocks\":{\"qwtj/cols\":{\"spacing\":{\"blockGap\":{\"top\":\"1rem\","
                + "\"left\":\"2rem\"}}}}}}");
        assertThat(styles(doc, DEFAULTS.withDisableLayoutStyles(true))).doesNotContain("is-layout");
        assertThat(styles(doc, DEFAULTS)).contains("is-layout");
    }

    @Test
    void ha52RootPaddingRulesOnlyWhenTrue() throws Exception {
        String on = styles(theme("qwtj-rootpad-str"), DEFAULTS);
        assertThat(on)
                .startsWith(
                        ":where(body) { margin: 0; }.wp-site-blocks { padding-top: var(--wp--style--root--padding-top);"
                                + " padding-bottom: var(--wp--style--root--padding-bottom); }.has-global-padding {"
                                + " padding-right: var(--wp--style--root--padding-right); padding-left:"
                                + " var(--wp--style--root--padding-left); }")
                .endsWith("body{padding: 10px;}");
        assertThat(styles(theme("qwtj-rootpad-off"), DEFAULTS))
                .doesNotContain("has-global-padding")
                .endsWith("body{padding: 10px;}");
        // only the boolean true turns them on
        ThemeJson one = document("{\"version\":3,\"settings\":{\"useRootPaddingAwareAlignments\":1},"
                + "\"styles\":{\"spacing\":{\"padding\":{\"top\":\"1px\"}}}}");
        assertThat(styles(one, DEFAULTS)).doesNotContain("has-global-padding").endsWith("body{padding-top: 1px;}");
    }
}
