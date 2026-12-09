package org.quarkword.multisite.runtime;

import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Objects;
import org.quarkword.persistence.runtime.OptionSanitizing;

/**
 * The rules of site names: a given title has at most 255 characters (code points), what the name column holds, and the
 * name stored is the title as WordPress's {@code blogname} filter stores it (HTML-escaped), cut to the column.
 */
final class SiteNames {

    static final int MAX_CODE_POINTS = 255;

    private SiteNames() {}

    /** The name, refused when it is longer than the column holds. */
    static String require(String name) {
        Objects.requireNonNull(name, "name");
        if (name.codePointCount(0, name.length()) > MAX_CODE_POINTS) {
            throw new IllegalArgumentException("a site name has at most " + MAX_CODE_POINTS + " characters");
        }
        return name;
    }

    /**
     * The name a site titled {@code title} gets: its {@code blogname} as WordPress stores it, cut to the column, never
     * inside a character reference (a reference the cut would split is left out whole).
     */
    static String stored(String title) {
        String escaped = OptionSanitizing.stored("blogname", TextNode.valueOf(title))
                .orElseThrow()
                .textValue();
        String cut = firstCodePoints(escaped);
        if (cut.length() < escaped.length()) {
            int amp = cut.lastIndexOf('&');
            if (amp > cut.lastIndexOf(';')) {
                return cut.substring(0, amp);
            }
        }
        return cut;
    }

    /** The text cut to the characters the column holds. */
    static String firstCodePoints(String text) {
        if (text.codePointCount(0, text.length()) <= MAX_CODE_POINTS) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, MAX_CODE_POINTS));
    }
}
