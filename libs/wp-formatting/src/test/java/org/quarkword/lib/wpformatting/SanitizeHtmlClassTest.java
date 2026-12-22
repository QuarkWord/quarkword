package org.quarkword.lib.wpformatting;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@code sanitize_html_class} without a fallback, with the values WordPress 7.1.3 gives for the same texts. */
class SanitizeHtmlClassTest {

    @Test
    void asWordPressSanitizesAClass() {
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("%41b", "b");
        expected.put("a%4", "a4");
        expected.put("a%zz", "azz");
        expected.put("\u00fcn\u00ef", "n");
        expected.put("a b", "ab");
        expected.put("", "");
        expected.put("0", "0");
        expected.put("-_A9", "-_A9");
        expected.put("%4", "4");
        expected.put("%%41x", "x");
        expected.put("a%41%42c", "ac");
        expected.put("%E6%97%A5x", "x");
        expected.put("a\u0000b", "ab");
        expected.put("a%", "a");
        expected.put("x%4g", "x4g");
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            assertThat(Formatting.sanitizeHtmlClass(entry.getKey()))
                    .as(entry.getKey())
                    .isEqualTo(entry.getValue());
        }
    }
}
