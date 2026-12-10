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
     * value would add a declaration (a {@code ;} outside a string or a function), holds a brace, or safecss drops or
     * changes it.
     */
    static Optional<String> singleDeclaration(String property, String value) {
        if (!staysOneDeclaration(value)) {
            return Optional.empty();
        }
        String declaration = property + ": " + value;
        String kept = KSES.safeCss(declaration);
        return kept.equals(phpTrim(declaration)) ? Optional.of(declaration) : Optional.empty();
    }

    /**
     * Whether a browser reads {@code value} as part of one declaration: no {@code ;} outside a quoted string or a
     * parenthesised group, and no brace. A string ends at its closing quote or at a line break (where CSS ends a bad
     * string, so a {@code ;} after the break would count); a backslash escapes the next character.
     */
    static boolean staysOneDeclaration(String value) {
        char quote = 0;
        int depth = 0;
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
                case '(' -> depth++;
                case ')' -> depth = Math.max(0, depth - 1);
                case '{', '}' -> {
                    return false;
                }
                case ';' -> {
                    if (depth == 0) {
                        return false;
                    }
                }
                default -> {}
            }
        }
        return true;
    }

    /** PHP's {@code trim} without a character list: space, tab, line feed, carriage return, NUL and vertical tab. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isTrimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }
}
