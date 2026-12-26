package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The {@code resolve-variables} transform of {@code wp_get_global_styles}: the merged styles with the preset and custom
 * CSS variables in their values replaced by the variables' values.
 */
public final class Variables {

    private static final String VAR = "var(";

    private Variables() {}

    /**
     * The merged data's {@code styles}, a new tree, with every text value rewritten as WordPress rewrites it; other
     * values stay as they are, and an empty object stands for data without styles. {@code merged} is the merged data of
     * every origin as {@code wp_get_global_styles} reads it: the theme's file URIs are not resolved.
     *
     * <p>The values are the root settings' preset variables of every origin (a later origin's preset of the same slug
     * wins; font sizes are their fluid values) and its custom variables, each known as {@code var(<name>)}. A value is
     * scanned for {@code var(<name>[,[ ]<fallback>])}, where the name holds no {@code )} or {@code ,}, the fallback no
     * white space, and a fallback reaches the last {@code )} of its run of non-space characters, so {@code
     * var(a)var(b)} is one reference named {@code a}. Then, reference by reference, every occurrence of the reference
     * is replaced by the named variable's value (when there is one) and every occurrence of its fallback by the value
     * of a variable spelled as the fallback (when there is one). Names are not trimmed: {@code var( --x )} stays.
     */
    public static JsonNode resolveStyles(ThemeJson merged) {
        Objects.requireNonNull(merged, "merged");
        JsonNode styles = PhpArrays.get(merged.tree(), "styles");
        if (!PhpArrays.isArray(styles)) {
            return PhpArrays.NODES.objectNode();
        }
        Map<String, String> values = values(merged.settings());
        JsonNode out = PhpArrays.copy(styles);
        Deque<JsonNode> todo = new ArrayDeque<>();
        todo.push(out);
        while (!todo.isEmpty()) {
            JsonNode node = todo.pop();
            if (node.isObject()) {
                ObjectNode object = (ObjectNode) node;
                for (Iterator<Map.Entry<String, JsonNode>> it = object.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    JsonNode value = e.getValue();
                    if (value.isTextual()) {
                        String resolved = resolve(value.textValue(), values);
                        if (resolved != null) {
                            e.setValue(PhpArrays.NODES.textNode(resolved));
                        }
                    } else if (PhpArrays.isArray(value)) {
                        todo.push(value);
                    }
                }
            } else {
                ArrayNode list = (ArrayNode) node;
                for (int i = 0; i < list.size(); i++) {
                    JsonNode value = list.get(i);
                    if (value.isTextual()) {
                        String resolved = resolve(value.textValue(), values);
                        if (resolved != null) {
                            list.set(i, PhpArrays.NODES.textNode(resolved));
                        }
                    } else if (PhpArrays.isArray(value)) {
                        todo.push(value);
                    }
                }
            }
        }
        return out;
    }

    /** The variables by {@code var(<name>)}: the presets of every origin, then the custom variables. */
    private static Map<String, String> values(JsonNode settings) {
        Map<String, String> out = new HashMap<>();
        List<Rulesets.Declaration> declarations = new ArrayList<>(
                PresetCss.presetVariables(settings, List.of(Origin.values()), settings, new ArrayList<>()));
        declarations.addAll(PresetCss.themeVariables(settings));
        for (Rulesets.Declaration d : declarations) {
            String key = VAR + d.name() + ")";
            if (d.value().isNull() || d.value().isMissingNode()) {
                out.remove(key);
            } else {
                out.put(key, PhpArrays.toPhpString(d.value()));
            }
        }
        return out;
    }

    /**
     * One value rewritten, or {@code null} when it holds no reference. Each reference is a {@code str_replace} over the
     * whole value, as in WordPress; a replacement by the same text changes nothing and is skipped, and so is a search
     * already found absent while the value has not changed since, so a value of many references that change nothing
     * or repeat one reference is resolved in time linear in its length.
     */
    static String resolve(String text, Map<String, String> values) {
        List<String[]> matches = references(text);
        if (matches.isEmpty()) {
            return null;
        }
        String resolved = text;
        Set<String> absent = new HashSet<>();
        for (String[] m : matches) {
            resolved = replace(resolved, m[0], values.get(VAR + m[1] + ")"), absent);
            if (!m[2].isEmpty()) {
                resolved = replace(resolved, m[2], values.get(m[2]), absent);
            }
        }
        return resolved;
    }

    /**
     * {@code str_replace} of one search text, skipped when there is no replacement, the replacement is the search or
     * the search is in {@code absent}, the searches known to be absent from the text; the set is cleared when the
     * text changes, then holds the search again when the new text no longer contains it.
     */
    private static String replace(String text, String search, String replacement, Set<String> absent) {
        if (replacement == null || replacement.equals(search) || absent.contains(search)) {
            return text;
        }
        String out = replace(text, search, replacement);
        if (out == text) {
            absent.add(search);
            return text;
        }
        absent.clear();
        if (out.indexOf(search) < 0) {
            absent.add(search);
        }
        return out;
    }

    /**
     * Every reference in the text from left to right, without overlaps, each as {whole, name, fallback}, found as
     * WordPress's pattern {@code var\(([^),]+)?,?\s?(\S+)?\)} finds them with greedy backtracking, in linear time.
     */
    static List<String[]> references(String text) {
        List<String[]> out = new ArrayList<>();
        int n = text.length();
        int first = text.indexOf(VAR);
        if (first < 0) {
            return out;
        }
        int[] runEnd = new int[n + 1];
        int[] nameEnd = new int[n + 1];
        int[] prevParen = new int[n + 1];
        runEnd[n] = n;
        nameEnd[n] = n;
        for (int p = n - 1; p >= 0; p--) {
            char c = text.charAt(p);
            runEnd[p] = isSpace(c) ? p : runEnd[p + 1];
            nameEnd[p] = c == ')' || c == ',' ? p : nameEnd[p + 1];
        }
        prevParen[0] = -1;
        for (int q = 1; q <= n; q++) {
            prevParen[q] = text.charAt(q - 1) == ')' ? q - 1 : prevParen[q - 1];
        }
        int from = first;
        while (from >= 0 && from <= n - VAR.length()) {
            int start = text.indexOf(VAR, from);
            if (start < 0) {
                break;
            }
            int p0 = start + VAR.length();
            // the name takes every character up to the first ) or , (a shorter name never matches where the longest
            // fails: its fallback would run through that comma to the same closing parenthesis)
            int p1 = nameEnd[p0];
            int[] found = after(text, p1, runEnd, prevParen);
            if (found == null) {
                from = start + 1;
                continue;
            }
            int end = found[1];
            out.add(new String[] {text.substring(start, end + 1), text.substring(p0, p1), text.substring(found[0], end)
            });
            from = end + 1;
        }
        return out;
    }

    /**
     * After a name ending at {@code p1}: an optional comma, an optional space, a fallback and the closing parenthesis,
     * in the pattern's order; {fallback start, closing parenthesis} or {@code null}.
     */
    private static int[] after(String text, int p1, int[] runEnd, int[] prevParen) {
        if (p1 < text.length() && text.charAt(p1) == ',') {
            int[] found = space(text, p1 + 1, runEnd, prevParen);
            if (found != null) {
                return found;
            }
        }
        return space(text, p1, runEnd, prevParen);
    }

    /** An optional space at {@code p2} (taken first), then a fallback and the closing parenthesis. */
    private static int[] space(String text, int p2, int[] runEnd, int[] prevParen) {
        if (p2 < text.length() && isSpace(text.charAt(p2))) {
            int end = close(text, p2 + 1, runEnd, prevParen);
            if (end >= 0) {
                return new int[] {p2 + 1, end};
            }
        }
        int end = close(text, p2, runEnd, prevParen);
        return end >= 0 ? new int[] {p2, end} : null;
    }

    /**
     * The closing parenthesis of a fallback starting at {@code p3}: the last {@code )} of the run of non-space
     * characters starting there (the greedy fallback gives back characters until a {@code )} follows), or {@code -1}.
     */
    private static int close(String text, int p3, int[] runEnd, int[] prevParen) {
        if (p3 >= text.length() || isSpace(text.charAt(p3))) {
            return -1;
        }
        int last = prevParen[runEnd[p3]];
        return last >= p3 ? last : -1;
    }

    /** PCRE's {@code \s} without Unicode: space, tab, line feed, vertical tab, form feed, carriage return. */
    private static boolean isSpace(char c) {
        return c == ' ' || (c >= '\t' && c <= '\r');
    }

    /**
     * {@code str_replace} of one search text: every occurrence, left to right, without overlaps; the text itself when
     * there is none.
     */
    private static String replace(String text, String search, String replacement) {
        int at = text.indexOf(search);
        if (at < 0 || search.isEmpty()) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        int from = 0;
        while (at >= 0) {
            out.append(text, from, at).append(replacement);
            from = at + search.length();
            at = text.indexOf(search, from);
        }
        return out.append(text, from, text.length()).toString();
    }
}
