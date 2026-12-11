package org.quarkword.coreblocks.runtime.blocks;

import java.util.Optional;
import org.quarkword.lib.wpkses.Kses;

/**
 * The check a saved CSS value passes before a core renderer writes it into a {@code style} attribute: the value must
 * stay one declaration, and WordPress's {@code safecss_filter_attr} must keep that declaration as it is. WordPress
 * writes some such values raw (the button width), so a saved {@code 1px;color:red} adds a declaration of the author's
 * choosing; QuarkWord leaves the value out instead.
 */
final class CssValues {

    private static final Kses KSES = Kses.wordPress();

    private CssValues() {}

    /**
     * The declaration {@code "<property>: <value>"} when safecss keeps it whole as one declaration; empty when the
     * value holds a {@code ;} anywhere, holds a brace outside a quoted string, or safecss drops or changes it.
     */
    static Optional<String> singleDeclaration(String property, String value) {
        if (!staysOneDeclaration(value)) {
            return Optional.empty();
        }
        String declaration = property + ": " + value;
        String kept = KSES.safeCss(declaration);
        return kept.equals(PhpValues.trim(declaration)) ? Optional.of(declaration) : Optional.empty();
    }

    /**
     * Whether {@code value} stays part of one declaration, for a browser and for safecss alike: no {@code ;} at all
     * (safecss ends a declaration at every {@code ;}, inside a quoted string or a function too, and keeps the
     * declarations it makes of the rest: {@code 1";background:url(x)} is two to it), and no brace outside a quoted
     * string. A string ends at its closing quote or at a line break (where CSS ends a bad string); a backslash escapes
     * the next character.
     */
    static boolean staysOneDeclaration(String value) {
        if (value.indexOf(';') >= 0) {
            return false;
        }
        char quote = 0;
        int length = value.length();
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            if (c == '\\') {
                i++;
                continue;
            }
            if (quote != 0) {
                if (c == quote || c == '\n' || c == '\r' || c == '\f') {
                    quote = 0;
                }
                continue;
            }
            switch (c) {
                case '"', '\'' -> quote = c;
                case '{', '}' -> {
                    return false;
                }
                default -> {}
            }
        }
        return true;
    }
}
