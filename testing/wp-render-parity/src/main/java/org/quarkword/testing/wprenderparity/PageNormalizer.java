package org.quarkword.testing.wprenderparity;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Makes two whole pages comparable: removes, on both sides, the elements a later slice prints (the open gaps), and
 * splits a page into its head and its body.
 *
 * <p>The open gaps are a closed list, {@link #GAPS}: the theme.json global styles, the block style variation styles
 * and the font faces (M3h), and the import map, module preloads, script modules, script module data and classic
 * scripts with their inline parts (M3j). Nothing else is removed: the speculation rules, every other style and every
 * link stay and are compared.
 */
public final class PageNormalizer {

    /**
     * An open-gap element: its tag name, the attributes that identify it and the text that ends it ({@code ">"} for an
     * element that is only its start tag), with the slice that owns it.
     *
     * <p>An identifying value is matched in one of these forms: a literal value ({@code importmap}); {@code *}, any
     * value, the attribute only present; {@code <prefix>*}; {@code *<suffix>}; or alternatives joined by {@code |}.
     * Tag and attribute names are matched without regard to ASCII case, values exactly, whatever the order of the
     * tag's attributes and their quotes.
     */
    public record Gap(String tag, Map<String, String> identifying, String closing, String slice) {

        public Gap {
            identifying = Collections.unmodifiableMap(new LinkedHashMap<>(identifying));
        }

        boolean matches(String name, Map<String, String> attributes) {
            if (!tag.equals(name)) {
                return false;
            }
            for (Map.Entry<String, String> e : identifying.entrySet()) {
                String value = attributes.get(e.getKey());
                if (value == null || !valueMatches(e.getValue(), value)) {
                    return false;
                }
            }
            return true;
        }

        private static boolean valueMatches(String forms, String value) {
            int from = 0;
            while (true) {
                int bar = forms.indexOf('|', from);
                String form = forms.substring(from, bar < 0 ? forms.length() : bar);
                boolean match;
                if (form.equals("*")) {
                    match = true;
                } else if (form.startsWith("*")) {
                    match = value.endsWith(form.substring(1));
                } else if (form.endsWith("*")) {
                    match = value.startsWith(form.substring(0, form.length() - 1));
                } else {
                    match = value.equals(form);
                }
                if (match) {
                    return true;
                }
                if (bar < 0) {
                    return false;
                }
                from = bar + 1;
            }
        }
    }

    /** The open-gap elements, in this order, each with its slice. */
    public static final List<Gap> GAPS = List.of(
            gap("style", "</style>", "M3h", "id", "global-styles-inline-css"),
            gap("style", "</style>", "M3h", "id", "block-style-variation-styles-inline-css"),
            gap("style", "</style>", "M3h", "class", "wp-fonts-local"),
            gap("script", "</script>", "M3j", "id", "wp-importmap", "type", "importmap"),
            gap("link", ">", "M3j", "rel", "modulepreload"),
            gap("script", "</script>", "M3j", "type", "module", "id", "*-js-module"),
            gap("script", "</script>", "M3j", "id", "wp-script-module-data-*"),
            gap("script", "</script>", "M3j", "id", "*-js", "src", "*"),
            gap("script", "</script>", "M3j", "id", "*-js-before|*-js-after|*-js-extra"));

    private PageNormalizer() {}

    private static Gap gap(String tag, String closing, String slice, String... identifying) {
        Map<String, String> attributes = new LinkedHashMap<>();
        for (int i = 0; i < identifying.length; i += 2) {
            attributes.put(identifying[i], identifying[i + 1]);
        }
        return new Gap(tag, attributes, closing, slice);
    }

    /**
     * The page without each {@link #GAPS} element and the one {@code "\n"} that follows it when present; nothing else
     * changes. An element whose start tag or closing never comes is kept. The text of a comment, and of a script or
     * style that stays, is never read for elements. Linear in the length of the page.
     */
    public static String withoutOpenGaps(String page) {
        Scan scan = new Scan(page);
        StringBuilder out = null;
        int n = page.length();
        int copied = 0;
        int i = page.indexOf('<');
        while (i >= 0 && i < n) {
            if (page.startsWith("<!--", i)) {
                int end = page.indexOf("-->", i + 4);
                if (end < 0) {
                    break;
                }
                i = page.indexOf('<', end + 3);
                continue;
            }
            int nameEnd = i + 1;
            while (nameEnd < n && isAsciiAlphanumeric(page.charAt(nameEnd))) {
                nameEnd++;
            }
            if (nameEnd == i + 1
                    || !isAsciiLetter(page.charAt(i + 1))
                    || (nameEnd < n && !endsName(page.charAt(nameEnd)))) {
                i = page.indexOf('<', i + 1);
                continue;
            }
            String name = page.substring(i + 1, nameEnd).toLowerCase(Locale.ROOT);
            Map<String, String> attributes = new HashMap<>();
            int tagEnd = scan.attributes(nameEnd, attributes);
            if (tagEnd < 0) {
                i = page.indexOf('<', nameEnd);
                continue;
            }
            Gap gap = null;
            for (Gap g : GAPS) {
                if (g.matches(name, attributes)) {
                    gap = g;
                    break;
                }
            }
            boolean rawText = name.equals("script") || name.equals("style");
            if (gap != null) {
                int end = gap.closing().equals(">") ? tagEnd : scan.find(gap.closing(), tagEnd);
                if (end >= 0) {
                    end += gap.closing().equals(">") ? 0 : gap.closing().length();
                    if (end < n && page.charAt(end) == '\n') {
                        end++;
                    }
                    if (out == null) {
                        out = new StringBuilder(n);
                    }
                    out.append(page, copied, i);
                    copied = end;
                    i = page.indexOf('<', end);
                    continue;
                }
            }
            if (rawText) {
                int close = scan.find("</" + name, tagEnd);
                i = close >= 0 ? page.indexOf('<', close + 1) : page.indexOf('<', tagEnd);
            } else {
                i = page.indexOf('<', tagEnd);
            }
        }
        return out == null ? page : out.append(page, copied, n).toString();
    }

    /**
     * The head: from the start through the first {@code "</head>"} and the {@code "\n"} after it; empty without one.
     */
    public static String head(String page) {
        return page.substring(0, headEnd(page));
    }

    /** The body: everything after {@link #head(String)}; the whole page when it has no {@code "</head>"}. */
    public static String body(String page) {
        return page.substring(headEnd(page));
    }

    private static int headEnd(String page) {
        int at = page.indexOf("</head>");
        if (at < 0) {
            return 0;
        }
        int end = at + "</head>".length();
        return end < page.length() && page.charAt(end) == '\n' ? end + 1 : end;
    }

    /** Reads start tags and finds closings in one page, each search bounded by what is left to find. */
    private static final class Scan {

        private final String s;
        private final int lastDouble;
        private final int lastSingle;
        private final Map<String, Integer> lastClosing = new HashMap<>();

        Scan(String s) {
            this.s = s;
            this.lastDouble = s.lastIndexOf('"');
            this.lastSingle = s.lastIndexOf('\'');
        }

        /**
         * Reads the attributes of the start tag whose name ends at {@code at} into {@code out} (names in lower case,
         * the first of a repeated name kept, a name without a value given {@code ""}); the index after its {@code >},
         * or -1 when the tag or one of its quoted values never ends.
         */
        int attributes(int at, Map<String, String> out) {
            int n = s.length();
            int i = at;
            while (true) {
                while (i < n && (isAsciiSpace(s.charAt(i)) || s.charAt(i) == '/')) {
                    i++;
                }
                if (i >= n) {
                    return -1;
                }
                if (s.charAt(i) == '>') {
                    return i + 1;
                }
                int nameStart = i;
                i++;
                while (i < n && !isAsciiSpace(s.charAt(i)) && "/>=".indexOf(s.charAt(i)) < 0) {
                    i++;
                }
                String name = s.substring(nameStart, i).toLowerCase(Locale.ROOT);
                int k = i;
                while (k < n && isAsciiSpace(s.charAt(k))) {
                    k++;
                }
                String value = "";
                if (k < n && s.charAt(k) == '=') {
                    k++;
                    while (k < n && isAsciiSpace(s.charAt(k))) {
                        k++;
                    }
                    if (k >= n) {
                        return -1;
                    }
                    char q = s.charAt(k);
                    if (q == '"' || q == '\'') {
                        if (k >= (q == '"' ? lastDouble : lastSingle)) {
                            return -1;
                        }
                        int close = s.indexOf(q, k + 1);
                        value = s.substring(k + 1, close);
                        i = close + 1;
                    } else {
                        int start = k;
                        while (k < n && !isAsciiSpace(s.charAt(k)) && s.charAt(k) != '>') {
                            k++;
                        }
                        value = s.substring(start, k);
                        i = k;
                    }
                }
                out.putIfAbsent(name, value);
            }
        }

        /** The first index at or after {@code from} where {@code text} starts, ignoring ASCII case; -1 when none. */
        int find(String text, int from) {
            int last = lastClosing.computeIfAbsent(text, this::lastIndexOf);
            if (from > last) {
                return -1;
            }
            for (int i = s.indexOf('<', from); i >= 0 && i <= last; i = s.indexOf('<', i + 1)) {
                if (s.regionMatches(true, i, text, 0, text.length())) {
                    return i;
                }
            }
            return -1;
        }

        private int lastIndexOf(String text) {
            for (int i = s.lastIndexOf('<'); i >= 0; i = i == 0 ? -1 : s.lastIndexOf('<', i - 1)) {
                if (s.regionMatches(true, i, text, 0, text.length())) {
                    return i;
                }
            }
            return -1;
        }
    }

    private static boolean endsName(char c) {
        return isAsciiSpace(c) || c == '>' || c == '/';
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isAsciiAlphanumeric(char c) {
        return isAsciiLetter(c) || (c >= '0' && c <= '9');
    }

    private static boolean isAsciiSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }
}
