package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.quarkword.lib.wpthemejson.SheetFixtures.blockStyles;
import static org.quarkword.lib.wpthemejson.SheetFixtures.document;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;

/** Block, element and variation custom CSS, and the root custom CSS. */
class CustomCssTest {

    @Test
    void ha61Nesting() {
        assertThat(CustomCss.process("color:red", ".wp-block-x")).isEqualTo(":root :where(.wp-block-x){color:red}");
        assertThat(CustomCss.process("color:red;& a{color:blue}", ".wp-block-x"))
                .isEqualTo(":root :where(.wp-block-x){color:red;}:root :where(.wp-block-x a){color:blue}");
        assertThat(CustomCss.process("&::before{content:\"x\"}", ".wp-block-x"))
                .isEqualTo(":root :where(.wp-block-x)::before{content:\"x\"}");
        assertThat(CustomCss.process("& .x::after{c:d}", ".wp-block-x"))
                .isEqualTo(":root :where(.wp-block-x .x)::after{c:d}");
        assertThat(CustomCss.process("&:hover{color:red}", ".wp-block-x"))
                .isEqualTo(":root :where(.wp-block-x:hover){color:red}");
        assertThat(CustomCss.process("& a{b:c}", ".a, .b")).isEqualTo(":root :where(.a a, .b a){b:c}");
    }

    @Test
    void ha61GluesWithoutAmpersand() {
        assertThat(CustomCss.process("a{b:c}", ".wp-block-x")).isEqualTo(":root :where(.wp-block-xa){b:c}");
        assertThat(CustomCss.process("a{b:c}", ".a, .b")).isEqualTo(":root :where(.aa, .ba){b:c}");
    }

    @Test
    void ha61CommaListQuirk() {
        assertThat(CustomCss.process("& a, & b{x:y}", ".wp-block-x"))
                .isEqualTo(":root :where(.wp-block-x){a,}:root :where(.wp-block-x b){x:y}");
    }

    @Test
    void ha61UnbalancedDropped() {
        assertThat(CustomCss.process("& a{b:c}}d{e:f}", ".wp-block-x")).isEmpty();
        assertThat(CustomCss.process("& a{b{c}", ".x")).isEmpty();
        assertThat(CustomCss.process("&{a", ".x")).isEqualTo(":root :where(.x){a}");
        assertThat(CustomCss.process("", ".wp-block-x")).isEmpty();
        assertThat(CustomCss.process("0", ".x")).isEmpty();
        assertThatNullPointerException().isThrownBy(() -> CustomCss.process(null, ".x"));
    }

    @Test
    void ha61ElementCssPrintedPerPseudoNode() {
        // the link's custom CSS prints with its own node and again with its :hover node
        ThemeJson doc = document("{\"version\":3,\"styles\":{\"elements\":{\"link\":{\"color\":{\"text\":\"red\"},"
                + "\":hover\":{\"color\":{\"text\":\"#f00\"}},\"css\":\"&:hover{color:red}\"}}}}");
        assertThat(blockStyles(doc))
                .isEqualTo("a:where(:not(.wp-element-button)){color: red;}"
                        + ":root :where(a:where(:not(.wp-element-button)):hover){color:red}"
                        + ":root :where(a:where(:not(.wp-element-button)):hover){color: #f00;}"
                        + ":root :where(a:where(:not(.wp-element-button)):hover:hover){color:red}");
    }

    @Test
    void ha62RootCssVerbatim() {
        ThemeJson doc = document("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"},"
                + "\"css\":\"body{outline:1px solid red}\"}}");
        assertThat(SheetFixtures.sheet(doc, EnumSet.of(StylesheetType.CUSTOM_CSS)))
                .isEqualTo("body{outline:1px solid red}");
        // the styles type leaves the root's custom CSS out, and the custom CSS prints last whatever the order asked
        assertThat(blockStyles(doc)).isEqualTo("body{color: red;}");
        assertThat(SheetFixtures.sheet(doc, EnumSet.allOf(StylesheetType.class)))
                .endsWith("body{color: red;}body{outline:1px solid red}");
        assertThat(SheetFixtures.sheet(doc, EnumSet.of(StylesheetType.BASE_LAYOUT_STYLES)))
                .isEmpty();
    }
}
