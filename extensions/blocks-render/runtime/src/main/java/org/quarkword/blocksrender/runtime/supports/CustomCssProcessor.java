package org.quarkword.blocksrender.runtime.supports;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * WordPress's {@code WP_Theme_JSON::process_blocks_custom_css}: a block's custom CSS scoped to a selector. The CSS is
 * cut at every {@code &}; a part that is {@code ""} or {@code "0"} is skipped. A part without {@code {} is a list of
 * declarations for the selector itself, {@code :root :where(<selector>){<part>}}. A part with braces loses every
 * {@code }}, must then hold exactly one {@code {}, and is a nested rule: its selector (the text before the brace)
 * gives up its first pseudo-element (with the combinators and white space before it), which follows the
 * {@code :where()}; what remains is scoped as a descendant of the selector when it starts with a space, and is
 * appended to it otherwise. Parts are trimmed as PHP's {@code trim} does, selectors of a list as WordPress's selector
 * splitter does (commas inside parentheses or quotes, or after a backslash, do not split; space, tab and line feed are
 * trimmed).
 */
public final class CustomCssProcessor {

    private CustomCssProcessor() {}

    /**
     * The custom CSS {@code css} scoped to {@code selector}; {@code ""} for {@code ""} and {@code "0"} and when no part
     * gives a rule.
     */
    public static String process(String css, String selector) {
        Objects.requireNonNull(css, "css");
        Objects.requireNonNull(selector, "selector");
        if (phpEmpty(css)) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        int start = 0;
        while (start <= css.length()) {
            int amp = css.indexOf('&', start);
            int end = amp < 0 ? css.length() : amp;
            part(css.substring(start, end), selector, out);
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return out.toString();
    }

    private static void part(String part, String selector, StringBuilder out) {
        if (phpEmpty(part)) {
            return;
        }
        int open = part.indexOf('{');
        if (open < 0) {
            out.append(":root :where(")
                    .append(phpTrim(selector))
                    .append("){")
                    .append(phpTrim(part))
                    .append('}');
            return;
        }
        String rule = part.replace("}", "");
        open = rule.indexOf('{');
        if (rule.indexOf('{', open + 1) >= 0) {
            return;
        }
        String nested = rule.substring(0, open);
        String value = rule.substring(open + 1);
        String pseudo = pseudoElement(nested);
        if (!pseudo.isEmpty()) {
            nested = nested.replace(pseudo, "");
        }
        String scoped = nested.startsWith(" ") ? scope(selector, nested) : append(selector, nested);
        out.append(":root :where(")
                .append(scoped)
                .append(')')
                .append(pseudo)
                .append('{')
                .append(phpTrim(value))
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
                // a run that does not lead to "::" cannot start a match anywhere inside it either
                start = at - 1;
            }
        }
        return "";
    }

    /**
     * WordPress's {@code WP_Theme_JSON::scope_selector(scope, selector)}: each selector of the list as a descendant
     * of each scope of its list, {@code ", "}-joined; an empty half gives the other one alone. A scope or selector that
     * is {@code ""} or {@code "0"} leaves the selector as it is.
     */
    static String scope(String scope, String selector) {
        if (phpEmpty(scope) || phpEmpty(selector)) {
            return selector;
        }
        List<String> outers = splitSelectors(scope, true);
        List<String> inners = splitSelectors(selector, true);
        StringBuilder out = new StringBuilder();
        for (String outer : outers) {
            for (String inner : inners) {
                String one;
                if (!phpEmpty(outer) && !phpEmpty(inner)) {
                    one = outer + " " + inner;
                } else if (phpEmpty(outer)) {
                    one = inner;
                } else {
                    one = outer;
                }
                out.append(out.isEmpty() ? "" : ", ").append(one);
            }
        }
        return out.toString();
    }

    /**
     * WordPress's {@code append_to_selector}: {@code toAppend} after each selector of the list, {@code ", "}-joined.
     */
    static String append(String selector, String toAppend) {
        StringBuilder out = new StringBuilder();
        for (String part : splitSelectors(selector, false)) {
            out.append(out.isEmpty() ? "" : ", ").append(part).append(toAppend);
        }
        return out.toString();
    }

    /**
     * A selector list cut at its top-level commas: not inside parentheses (the depth must be exactly zero) or quotes,
     * and not after a backslash, which escapes the next character; each selector trimmed of space, tab and line feed.
     * With {@code dropTrailingEmpty}, a last selector that is empty before trimming is left out.
     */
    static List<String> splitSelectors(String list, boolean dropTrailingEmpty) {
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < list.length(); i++) {
            char c = list.charAt(i);
            if (c == '\\') {
                current.append(c);
                if (i + 1 < list.length()) {
                    current.append(list.charAt(++i));
                }
                continue;
            }
            if (quote != 0) {
                current.append(c);
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (c == ',' && depth == 0) {
                out.add(selectorTrim(current.toString()));
                current.setLength(0);
                continue;
            }
            current.append(c);
        }
        if (!dropTrailingEmpty || !current.isEmpty()) {
            out.add(selectorTrim(current.toString()));
        }
        return out;
    }

    private static String selectorTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && selectorSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && selectorSpace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean selectorSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n';
    }

    /** PHP's {@code trim}: space, tab, line feed, carriage return, NUL and vertical tab at both ends. */
    static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && phpSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && phpSpace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean phpSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0 || c == 0x0B;
    }

    private static boolean phpEmpty(String text) {
        return text.isEmpty() || "0".equals(text);
    }

    private static boolean combinator(char c) {
        return c == '>' || c == '+' || c == '~' || c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f'
                || c == '\r';
    }

    private static boolean nameChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '-';
    }
}
