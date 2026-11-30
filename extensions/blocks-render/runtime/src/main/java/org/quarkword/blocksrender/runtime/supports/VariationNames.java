package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

/**
 * The block style variation names in a class string, and the instance class a rendered variation leaves in it, read
 * as WordPress reads them: {@code is-style-} must start at a word boundary (a word character is an ASCII letter,
 * digit or underscore, so {@code b-is-style-q} names {@code q}), a name is a run of characters other than space, tab,
 * line feed, vertical tab, form feed and carriage return that ends at a word boundary, and the names starting with
 * {@code default} are never variations.
 */
final class VariationNames {

    private static final String PREFIX = "is-style-";
    private static final String DEFAULT = "default";

    private VariationNames() {}

    /**
     * WordPress's {@code wp_get_block_style_variation_name_from_class}: every variation name of the class string in
     * order; {@code null} when {@code className} is not text.
     */
    static List<String> from(JsonNode className) {
        if (className == null || !className.isTextual()) {
            return null;
        }
        String text = className.textValue();
        List<String> names = new ArrayList<>();
        int from = 0;
        while (true) {
            int at = text.indexOf(PREFIX, from);
            if (at < 0) {
                return names;
            }
            int start = at + PREFIX.length();
            int end = startsAtBoundary(text, at) && !text.startsWith(DEFAULT, start) ? nameEnd(text, start) : -1;
            if (end < 0) {
                from = at + 1;
            } else {
                names.add(text.substring(start, end));
                from = end;
            }
        }
    }

    /**
     * The first instance class in the class string: {@code is-style-} at a word boundary, the shortest name, then
     * {@code --} and digits ending at a word boundary ({@code is-style-section-1--2}); {@code null} when there is none.
     */
    static String instanceClass(String text) {
        int from = 0;
        while (true) {
            int at = text.indexOf(PREFIX, from);
            if (at < 0) {
                return null;
            }
            if (startsAtBoundary(text, at)) {
                int start = at + PREFIX.length();
                int end = start + 1;
                for (; end <= text.length() && !space(text.charAt(end - 1)); end++) {
                    if (text.startsWith("--", end)) {
                        int digits = end + 2;
                        int stop = digits;
                        while (stop < text.length() && text.charAt(stop) >= '0' && text.charAt(stop) <= '9') {
                            stop++;
                        }
                        if (stop > digits && boundary(text, stop)) {
                            return text.substring(at, stop);
                        }
                    }
                }
                // a later start in the same run of non-space characters has the same candidate ends, and fails too
                from = end - 1;
                continue;
            }
            from = at + 1;
        }
    }

    /** The end of the longest name from {@code start} that ends at a word boundary, or -1. */
    private static int nameEnd(String text, int start) {
        int end = start;
        while (end < text.length() && !space(text.charAt(end))) {
            end++;
        }
        while (end > start && !boundary(text, end)) {
            end--;
        }
        return end > start ? end : -1;
    }

    /** Whether the {@code is-style-} at {@code at} starts at a word boundary (its first letter is a word character). */
    private static boolean startsAtBoundary(String text, int at) {
        return at == 0 || !word(text.charAt(at - 1));
    }

    /** A word boundary before position {@code i}: a word character on exactly one side. */
    private static boolean boundary(String text, int i) {
        boolean before = i > 0 && word(text.charAt(i - 1));
        boolean after = i < text.length() && word(text.charAt(i));
        return before != after;
    }

    private static boolean word(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }
}
