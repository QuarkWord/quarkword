package org.quarkword.lib.wpshortcode;

import java.util.Objects;

/**
 * One shortcode found by {@link Shortcodes#spans(String)}, with its offsets in the scanned text: {@code
 * text.substring(start, end)} equals {@code shortcode.match().whole()}, escape brackets included.
 *
 * @param start the offset of the opening {@code [}
 * @param end the offset just after the last character matched
 * @param shortcode the match; its content is the raw enclosed text
 */
public record ShortcodeSpan(int start, int end, Shortcode shortcode) {

    public ShortcodeSpan {
        Objects.requireNonNull(shortcode, "shortcode");
        if (start < 0 || end - start != shortcode.match().whole().length()) {
            throw new IllegalArgumentException("offsets " + start + ".." + end + " do not fit the match");
        }
    }

    /** True for {@code [[tag]]}, which renders as literal text. */
    public boolean escaped() {
        return shortcode.match().escaped();
    }

    /** The offset of the raw attribute text, right after the name. */
    public int attributesStart() {
        ShortcodeMatch m = shortcode.match();
        return start + 1 + m.openEscape().length() + m.name().length();
    }

    /** The offset just after the raw attribute text: the self-closing {@code /} or the {@code ]}. */
    public int attributesEnd() {
        return attributesStart() + shortcode.match().attributeText().length();
    }

    /** The offset just after the enclosed content; {@link #end()} minus the escape for a standalone shortcode. */
    public int contentEnd() {
        ShortcodeMatch m = shortcode.match();
        int closer = shortcode.enclosing() ? m.name().length() + 3 : 0;
        return end - m.closeEscape().length() - closer;
    }

    /** The offset of the enclosed content; equals {@link #contentEnd()} when there is none. */
    public int contentStart() {
        return contentEnd() - shortcode.match().content().length();
    }
}
