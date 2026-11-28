package org.quarkword.lib.wphtml;

import java.util.HashSet;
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

    /** What is queued for a class name. */
    enum Action {
        ADD,
        REMOVE
    }

    /**
     * Class name to its queued action, in the order the names were first queued; queuing a name again changes its
     * action and keeps its place.
     */
    private final Map<String, Action> updates = new LinkedHashMap<>();

    void add(String className) {
        updates.put(className, Action.ADD);
    }

    void remove(String className) {
        updates.put(className, Action.REMOVE);
    }

    boolean isEmpty() {
        return updates.isEmpty();
    }

    boolean contains(Action action) {
        return updates.containsValue(action);
    }

    void clear() {
        updates.clear();
    }

    /**
     * Applies the queued changes to the decoded class value {@code value} and clears them. Returns the new value, or
     * null when nothing changed. The new value keeps the names of {@code value} that are not removed, once each and
     * in order, each after the whitespace that preceded it in {@code value} (none before the first); then the added
     * names that were not already there, in queue order, each after one space (none when the value is still empty).
     *
     * <p>A queued name that PHP stores as an integer array key ({@link PhpKeys#isInteger}, such as {@code "1"} or
     * {@code "-5"}) never equals a name written in the value, as in WordPress: removing it changes nothing, and adding
     * it appends it even when the value already has it ({@code class="1 a"} plus {@code add_class("1")} gives
     * {@code "1 a 1"}).
     */
    String apply(String value) {
        StringBuilder out = new StringBuilder(value.length() + 16);
        Set<String> kept = new HashSet<>();
        boolean changed = false;
        int i = 0;
        int n = value.length();
        while (i < n) {
            int space = i;
            while (i < n && Ascii.isWhitespace(value.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < n && !Ascii.isWhitespace(value.charAt(i))) {
                i++;
            }
            if (i == start) {
                break;
            }
            String name = value.substring(start, i);
            if (updates.get(name) == Action.REMOVE && !PhpKeys.isInteger(name)) {
                changed = true;
                continue;
            }
            if (!kept.add(name)) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(value, space, start);
            }
            out.append(name);
        }
        for (Map.Entry<String, Action> update : updates.entrySet()) {
            String name = update.getKey();
            if (update.getValue() == Action.ADD && (PhpKeys.isInteger(name) || !kept.contains(name))) {
                if (!out.isEmpty()) {
                    out.append(' ');
                }
                out.append(name);
                changed = true;
            }
        }
        updates.clear();
        return changed ? out.toString() : null;
    }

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
