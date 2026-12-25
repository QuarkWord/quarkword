package org.quarkword.lib.wpthemejson;

import java.util.Objects;

/**
 * The custom CSS of a block, element or block style variation ({@code process_blocks_custom_css}), scoped to its
 * selector. The text is cut at every {@code &}; an empty part (or {@code "0"}) is skipped. A part without {@code {}
 * is a list of declarations for the selector itself: {@code :root :where(<selector>){<part>}}. A part with braces loses
 * every <code>}</code>, must then hold exactly one {@code {} (else it is dropped) and is a nested rule: the first
 * pseudo-element of its selector (with the combinators and white space before it) moves after the {@code :where()};
 * what remains is scoped as a descendant of each selector of the list when it starts with a space and is appended to
 * each otherwise. So a part without {@code &} before it is glued to the selector ({@code a{b:c}} gives
 * {@code .wp-block-xa}). Nothing is checked or escaped.
 */
public final class CustomCss {

    private CustomCss() {}

    /** The custom CSS {@code css} scoped to {@code selector}; {@code ""} when no part gives a rule. */
    public static String process(String css, String selector) {
        Objects.requireNonNull(css, "css");
        Objects.requireNonNull(selector, "selector");
        StringBuilder out = new StringBuilder();
        if (phpEmpty(css)) {
            return "";
        }
        int start = 0;
        while (true) {
            int amp = css.indexOf('&', start);
            int end = amp < 0 ? css.length() : amp;
            part(css.substring(start, end), selector, out);
            if (amp < 0) {
                return out.toString();
            }
            start = amp + 1;
        }
    }

    private static void part(String part, String selector, StringBuilder out) {
        if (phpEmpty(part)) {
            return;
        }
        if (part.indexOf('{') < 0) {
            out.append(":root :where(")
                    .append(Viewports.trim(selector))
                    .append("){")
                    .append(Viewports.trim(part))
                    .append('}');
            return;
        }
        String rule = part.replace("}", "");
        int open = rule.indexOf('{');
        if (rule.indexOf('{', open + 1) >= 0) {
            return;
        }
        String nested = rule.substring(0, open);
        String value = rule.substring(open + 1);
        String pseudo = pseudoElement(nested);
        if (!pseudo.isEmpty()) {
            nested = nested.replace(pseudo, "");
        }
        String scoped = nested.startsWith(" ") ? Selectors.scope(selector, nested) : Selectors.append(selector, nested);
        out.append(":root :where(")
                .append(scoped)
                .append(')')
                .append(pseudo)
                .append('{')
                .append(Viewports.trim(value))
                .append('}');
    }

    /**
     * The leftmost run of combinators ({@code >}, {@code +}, {@code ~}) and white space followed by {@code ::} and at
     * least one ASCII letter or hyphen, with all of those letters; {@code ""} for none.
     */
    static String pseudoElement(String selector) {
        int n = selector.length();
        for (int start = 0; start < n; start++) {
            int at = start;
            while (at < n && combinator(selector.charAt(at))) {
                at++;
            }
            if (at + 2 < n
                    && selector.charAt(at) == ':'
                    && selector.charAt(at + 1) == ':'
                    && nameChar(selector.charAt(at + 2))) {
                int end = at + 3;
                while (end < n && nameChar(selector.charAt(end))) {
                    end++;
                }
                return selector.substring(start, end);
            }
            if (at > start) {
                // no later start inside this run can reach "::" either
                start = at - 1;
            }
        }
        return "";
    }

    private static boolean phpEmpty(String text) {
        return text.isEmpty() || "0".equals(text);
    }

    /** {@code >}, {@code +}, {@code ~} or what PCRE's {@code \s} matches. */
    private static boolean combinator(char c) {
        return c == '>' || c == '+' || c == '~' || c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f'
                || c == '\r';
    }

    private static boolean nameChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '-';
    }
}
