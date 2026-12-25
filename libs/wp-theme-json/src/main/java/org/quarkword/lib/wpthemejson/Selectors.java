package org.quarkword.lib.wpthemejson;

import java.util.ArrayList;
import java.util.List;

/**
 * WordPress's selector list helpers: splitting a list at its top-level commas, adding a suffix or a prefix to each
 * part, nesting one list inside another and inserting a block style variation's class.
 */
final class Selectors {

    private Selectors() {}

    /** PHP's {@code explode(',', $text)}. */
    static List<String> explode(String text) {
        return explodeOn(',', text);
    }

    /** PHP's {@code explode($delimiter, $text)} for a one-character delimiter. */
    static List<String> explodeOn(char delimiter, String text) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        for (int i = text.indexOf(delimiter); i >= 0; i = text.indexOf(delimiter, start)) {
            parts.add(text.substring(start, i));
            start = i + 1;
        }
        parts.add(text.substring(start));
        return parts;
    }

    /**
     * {@code split_selector_list}: a list without a comma is one part, trimmed of spaces, tabs and line feeds;
     * otherwise the parts the scanner of {@link #scan} finds.
     */
    static List<String> split(String selector) {
        if (selector.indexOf(',') < 0) {
            return List.of(trim(selector));
        }
        return scan(selector);
    }

    /**
     * The parts the suffix and prefix helpers see: a list without a comma is one part; a list without any of
     * {@code / ' " ( < \} is cut at every comma (the spaces, tabs and line feeds around each comma and at both ends
     * removed, empty parts kept); any other list goes through the scanner of {@link #scan}.
     */
    static List<String> parts(String selector) {
        if (selector.indexOf(',') < 0) {
            return List.of(trim(selector));
        }
        for (int i = 0; i < selector.length(); i++) {
            if ("/'\"(<\\".indexOf(selector.charAt(i)) >= 0) {
                return scan(selector);
            }
        }
        List<String> out = new ArrayList<>();
        for (String part : explode(trim(selector))) {
            out.add(trim(part));
        }
        return out;
    }

    /**
     * The selector list scanner: a part ends at each comma outside parentheses (counted without a floor, so a stray
     * closing parenthesis keeps the commas after it inside the part), quotes, escapes and comments; square brackets do
     * not nest. Every part ending at a comma is kept, empty or not; the text after the last comma is a part only when
     * there is some. Parts are trimmed of spaces, tabs and line feeds.
     */
    static List<String> scan(String selector) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        char quote = 0;
        int start = 0;
        int n = selector.length();
        for (int i = 0; i < n; i++) {
            char c = selector.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '\\') {
                i++;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '/' && i + 1 < n && selector.charAt(i + 1) == '*') {
                int end = selector.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 1;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(trim(selector.substring(start, i)));
                start = i + 1;
            }
        }
        if (start < n) {
            parts.add(trim(selector.substring(start)));
        }
        return parts;
    }

    /** {@code prepend_to_selector}: each part of the list prefixed, joined with {@code ", "}. */
    static String prepend(String selector, String prefix) {
        List<String> out = new ArrayList<>();
        for (String part : parts(selector)) {
            out.add(prefix + part);
        }
        return String.join(", ", out);
    }

    /** {@code append_to_selector}: each part of the list followed by the suffix, joined with {@code ", "}. */
    static String append(String selector, String suffix) {
        List<String> out = new ArrayList<>();
        for (String part : parts(selector)) {
            out.add(part + suffix);
        }
        return String.join(", ", out);
    }

    /**
     * {@code scope_selector}: every part of the selector inside every part of the scope, each pair trimmed, joined
     * with {@code ", "}; an empty scope or selector ({@code ""}, {@code "0"}) keeps the selector.
     */
    static String scope(String scope, String selector) {
        if (isEmpty(scope) || isEmpty(selector)) {
            return selector;
        }
        List<String> out = new ArrayList<>();
        List<String> selectors = split(selector);
        for (String outer : split(scope)) {
            for (String inner : selectors) {
                out.add(trim(outer + " " + inner));
            }
        }
        return String.join(", ", out);
    }

    /**
     * A block style variation's selector: {@code .is-style-<name>} after the first run of characters other than white
     * space and colons in each part of the block's selector, or the class alone for an empty selector ({@code ""},
     * {@code "0"}).
     */
    static String variation(String name, String selector) {
        String variation = ".is-style-" + name;
        if (isEmpty(selector)) {
            return variation;
        }
        List<String> out = new ArrayList<>();
        for (String part : split(selector)) {
            int i = 0;
            while (i < part.length() && (part.charAt(i) == ':' || isSpace(part.charAt(i)))) {
                i++;
            }
            int j = i;
            while (j < part.length() && part.charAt(j) != ':' && !isSpace(part.charAt(j))) {
                j++;
            }
            out.add(j > i ? part.substring(0, j) + variation + part.substring(j) : part);
        }
        return String.join(", ", out);
    }

    private static String trim(String s) {
        int a = 0;
        int b = s.length();
        while (a < b && isTrimmed(s.charAt(a))) {
            a++;
        }
        while (b > a && isTrimmed(s.charAt(b - 1))) {
            b--;
        }
        return s.substring(a, b);
    }

    /** White space as a regular expression's {@code \\s} knows it. */
    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == 0x0B;
    }

    /** Trimmed characters: space, tab and line feed (not a carriage return). */
    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n';
    }

    /** PHP's {@code empty()} of a text. */
    private static boolean isEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }
}
