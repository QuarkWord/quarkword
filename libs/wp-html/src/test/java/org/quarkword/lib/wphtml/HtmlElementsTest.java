package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.List;
import org.junit.jupiter.api.Test;

class HtmlElementsTest {

    static final List<String> VOID = List.of(
            "AREA",
            "BASE",
            "BASEFONT",
            "BGSOUND",
            "BR",
            "COL",
            "EMBED",
            "FRAME",
            "HR",
            "IMG",
            "INPUT",
            "KEYGEN",
            "LINK",
            "META",
            "PARAM",
            "SOURCE",
            "TRACK",
            "WBR");

    // G358: WP_HTML_Processor::is_void ASCII-uppercases the name, then knows exactly 18 void elements
    @Test
    void g358() {
        for (String name : VOID) {
            assertThat(HtmlElements.isVoid(name)).as(name).isTrue();
            assertThat(HtmlElements.isVoid(lower(name))).as(name).isTrue();
            assertThat(HtmlElements.isVoid(lower(name.substring(0, 1)) + name.substring(1)))
                    .as(name)
                    .isTrue();
        }
        // "İMG" starts with a capital I with a dot, which only a Unicode fold would turn into "I"
        for (String name : List.of("", "SVG", "IMAGE", "MENUITEM", "TEMPLATE", "İMG", "div", "p", "IMG ")) {
            assertThat(HtmlElements.isVoid(name)).as(name).isFalse();
        }
    }

    @Test
    void nullIsRefused() {
        assertThatNullPointerException()
                .isThrownBy(() -> HtmlElements.isVoid(null))
                .withMessage("tagName");
    }

    private static String lower(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return out.toString();
    }
}
