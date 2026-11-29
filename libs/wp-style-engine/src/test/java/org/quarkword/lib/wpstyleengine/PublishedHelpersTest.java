package org.quarkword.lib.wpstyleengine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The kebab-case and {@code sanitize_key} helpers published on {@link StyleEngine} for the block renderer. */
class PublishedHelpersTest {

    @Test
    void toKebabCaseIsKebabCaseOf() {
        for (String text : List.of(
                "heavenlyBlue",
                "accent2Dark",
                "my_colour two",
                "10px",
                "XMLHttpRequest",
                "21stCentury",
                "don't",
                "\u00c4pfelBlau",
                "a\ud83d\ude00b",
                "",
                "---")) {
            assertThat(StyleEngine.toKebabCase(text)).as(text).isEqualTo(KebabCase.of(text));
        }
        assertThat(StyleEngine.toKebabCase("heavenlyBlue")).isEqualTo("heavenly-blue");
        assertThat(StyleEngine.toKebabCase("accent2Dark")).isEqualTo("accent-2-dark");
        assertThat(StyleEngine.toKebabCase("topLeft")).isEqualTo("top-left");
    }

    @Test
    void sanitizeKeyIsKeysSanitizeKey() {
        for (String key : List.of(
                "Color", "min height", "position:fixed", "f\u00f6nt-size", "--My_Var", "\u212aelvin", "a\u0000b", "")) {
            assertThat(StyleEngine.sanitizeKey(key)).as(key).isEqualTo(Keys.sanitizeKey(key));
        }
        assertThat(StyleEngine.sanitizeKey("Color")).isEqualTo("color");
        assertThat(StyleEngine.sanitizeKey("--My_Var")).isEqualTo("--my_var");
        assertThat(StyleEngine.sanitizeKey("f\u00f6nt-size")).isEqualTo("fnt-size");
    }
}
