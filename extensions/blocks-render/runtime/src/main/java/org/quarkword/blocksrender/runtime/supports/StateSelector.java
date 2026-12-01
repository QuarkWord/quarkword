package org.quarkword.blocksrender.runtime.supports;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * WordPress's {@code wp_build_state_selector(base, selector, state)}: the selector of a state rule, with the block's
 * own selector replaced by the instance class.
 *
 * <ul>
 *   <li>A selector that is {@code null} (not text) or blank after PHP's {@code trim} gives {@code base + state}.
 *   <li>Otherwise it is split on its top-level commas (a comma inside parentheses does not split; a {@code )} without
 *       an open parenthesis is ignored) and each part is trimmed; empty parts are left out.
 *   <li>A part that starts with a simple token, {@code .} or {@code #} or nothing followed by ASCII letters, digits,
 *       {@code -} and {@code _}, or a {@code [...]} with at least one character inside, keeps what follows the token
 *       after {@code base}; any other part becomes {@code base} alone. Each part gets {@code state} appended.
 *   <li>The parts are joined with {@code ", "}; when none is left the result is {@code base + state}.
 * </ul>
 *
 * <p>Linear in the length of the selector.
 */
public final class StateSelector {

    private StateSelector() {}

    /**
     * The state selector.
     *
     * @param base the instance class selector, such as {@code .wp-states-1a2b3c4d}
     * @param selector the selector to scope, or {@code null} for none
     * @param state the state to append, such as {@code :hover}, or {@code ""}
     */
    public static String build(String base, String selector, String state) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(state, "state");
        if (selector == null || CustomCssProcessor.phpTrim(selector).isEmpty()) {
            return base + state;
        }
        StringBuilder out = new StringBuilder(selector.length() + base.length() + state.length());
        boolean any = false;
        for (String raw : topLevelParts(selector)) {
            String part = CustomCssProcessor.phpTrim(raw);
            if (part.isEmpty()) {
                continue;
            }
            if (any) {
                out.append(", ");
            }
            any = true;
            out.append(base);
            int token = simpleToken(part);
            if (token > 0) {
                out.append(part, token, part.length());
            }
            out.append(state);
        }
        return any ? out.toString() : base + state;
    }

    /**
     * {@code selector} split on its top-level commas, the parts as they are (not trimmed, empty ones kept): a comma
     * inside parentheses does not split, and a {@code )} without an open parenthesis is ignored.
     */
    static List<String> topLevelParts(String selector) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int from = 0;
        for (int i = 0; i < selector.length(); i++) {
            char c = selector.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                if (depth > 0) {
                    depth--;
                }
            } else if (c == ',' && depth == 0) {
                parts.add(selector.substring(from, i));
                from = i + 1;
            }
        }
        parts.add(selector.substring(from));
        return parts;
    }

    /** The length of the simple token {@code part} starts with, or 0 when it starts with none. */
    private static int simpleToken(String part) {
        char first = part.charAt(0);
        if (first == '[') {
            int close = part.indexOf(']', 1);
            return close > 1 ? close + 1 : 0;
        }
        int i = first == '.' || first == '#' ? 1 : 0;
        int start = i;
        while (i < part.length() && nameChar(part.charAt(i))) {
            i++;
        }
        return i > start ? i : 0;
    }

    private static boolean nameChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
    }
}
