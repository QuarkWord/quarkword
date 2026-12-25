package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * WordPress's selector list helpers. Expected values are WordPress's answers for the same input; the parity tier
 * compares every helper on more input.
 */
class SelectorsTest {

    @Test
    void ha32AppendRespectsParentheses() {
        assertThat(Selectors.append("a:is(b,c), d", ":hover")).isEqualTo("a:is(b,c):hover, d:hover");
        assertThat(Selectors.append(" a , b ", ":hover")).isEqualTo("a:hover, b:hover");
        assertThat(Selectors.append("a[title=\"x,y\"], b", ":hover")).isEqualTo("a[title=\"x,y\"]:hover, b:hover");
        assertThat(Selectors.append(".x,\n.y", ":hover")).isEqualTo(".x:hover, .y:hover");
        assertThat(Selectors.prepend(".x,\n.y", ".p ")).isEqualTo(".p .x, .p .y");
        assertThat(Selectors.split("a:is(b,c), d")).containsExactly("a:is(b,c)", "d");
        assertThat(Selectors.split("h1, h2, h3")).containsExactly("h1", "h2", "h3");
    }

    @Test
    void ha32Scope() {
        assertThat(Selectors.scope(".a, .b", "p, .c > d")).isEqualTo(".a p, .a .c > d, .b p, .b .c > d");
        assertThat(Selectors.scope("", "p")).isEqualTo("p");
    }

    @Test
    void ha32Variation() {
        assertThat(Selectors.variation("outline", ".qb .qb__link")).isEqualTo(".qb.is-style-outline .qb__link");
        assertThat(Selectors.variation("outline", "p")).isEqualTo("p.is-style-outline");
        assertThat(Selectors.variation("outline", ".ql > li")).isEqualTo(".ql.is-style-outline > li");
        assertThat(Selectors.variation("outline", ":is(.a,.b) .c")).isEqualTo(":is(.a,.b).is-style-outline .c");
        assertThat(Selectors.variation("outline", ".a:hover .b, .c"))
                .isEqualTo(".a.is-style-outline:hover .b, .c.is-style-outline");
        assertThat(Selectors.variation("outline", "")).isEqualTo(".is-style-outline");
        assertThat(Selectors.variation("outline", "0")).isEqualTo(".is-style-outline");
    }

    @Test
    void ha29SplitCutsAtTopLevelCommasOnly() {
        // no comma: one part, trimmed of spaces, tabs and line feeds but not a carriage return
        assertThat(Selectors.split("  a  ")).containsExactly("a");
        assertThat(Selectors.split("a\r")).containsExactly("a\r");
        // the scanner: parentheses only, counted without a floor; empty parts kept, a trailing one only with text
        assertThat(Selectors.split(",,a,,")).containsExactly("", "", "a", "");
        assertThat(Selectors.split("a[x=1,2], b")).containsExactly("a[x=1", "2]", "b");
        assertThat(Selectors.split("a), b")).containsExactly("a), b");
        assertThat(Selectors.split("a\r,b")).containsExactly("a\r", "b");
        assertThat(Selectors.split("a , ")).containsExactly("a", "");
        assertThat(Selectors.split("a/*x,y*/, b")).containsExactly("a/*x,y*/", "b");
    }

    @Test
    void ha29SuffixAndPrefixFastPath() {
        // without any of / ' " ( < \ the list is cut at every comma, a trailing empty part included
        assertThat(Selectors.append("a[x=1,2], b", ":h")).isEqualTo("a[x=1:h, 2]:h, b:h");
        assertThat(Selectors.append(",,a,,", ":h")).isEqualTo(":h, :h, a:h, :h, :h");
        assertThat(Selectors.append("a,", ":h")).isEqualTo("a:h, :h");
        assertThat(Selectors.prepend(".s, ", ".p ")).isEqualTo(".p .s, .p ");
        // with one of them the scanner decides: no trailing part after the last comma
        assertThat(Selectors.append("a(b), c,", ":h")).isEqualTo("a(b):h, c:h");
        assertThat(Selectors.append("a), b", ":h")).isEqualTo("a):h, b:h");
    }

    @Test
    void ha29ScopeAndVariationOnEmptyParts() {
        assertThat(Selectors.scope(".s", "0")).isEqualTo("0");
        assertThat(Selectors.scope("0", "p")).isEqualTo("p");
        assertThat(Selectors.scope(".s", "a(b),,c")).isEqualTo(".s a(b), .s, .s c");
        assertThat(Selectors.scope(".s, ", "p")).isEqualTo(".s p, p");
        assertThat(Selectors.variation("v", "a(b),,c")).isEqualTo("a(b).is-style-v, , c.is-style-v");
        assertThat(Selectors.variation("v", "a), b")).isEqualTo("a),.is-style-v b");
    }

    @Test
    void explodeKeepsEveryPart() {
        assertThat(Selectors.explode(".a,,.b,")).containsExactly(".a", "", ".b", "");
        assertThat(Selectors.explodeOn('.', "styles.color.text")).containsExactly("styles", "color", "text");
    }
}
