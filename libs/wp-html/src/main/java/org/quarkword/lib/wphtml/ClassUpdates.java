package org.quarkword.lib.wphtml;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The class changes queued on the current tag, and how its class names are read. A class attribute's value is split
 * on the five ASCII whitespace characters only; empty pieces are skipped and names compare exactly, without case
 * folding.
 */
final class ClassUpdates {

    /** Class name to true for an addition and false for a removal, in the order the names were first queued. */
    private final Map<String, Boolean> updates = new LinkedHashMap<>();

    /**
     * The distinct class names of a decoded class value, in first-occurrence order; unmodifiable. With no change
     * queued, these are the names as written.
     */
    List<String> classList(String value) {
        Set<String> names = new LinkedHashSet<>();
        int i = 0;
        int n = value.length();
        while (i < n) {
            while (i < n && Ascii.isWhitespace(value.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < n && !Ascii.isWhitespace(value.charAt(i))) {
                i++;
            }
            if (i > start) {
                names.add(value.substring(start, i));
            }
        }
        return List.copyOf(names);
    }

    /** Whether {@code className} is one of the class names of a decoded class value; never for {@code ""}. */
    static boolean contains(String value, String className) {
        int length = className.length();
        if (length == 0) {
            return false;
        }
        int i = 0;
        int n = value.length();
        while (i < n) {
            while (i < n && Ascii.isWhitespace(value.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < n && !Ascii.isWhitespace(value.charAt(i))) {
                i++;
            }
            if (i - start == length && value.startsWith(className, start)) {
                return true;
            }
        }
        return false;
    }
}
