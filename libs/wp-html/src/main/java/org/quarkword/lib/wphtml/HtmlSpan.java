package org.quarkword.lib.wphtml;

/**
 * A region of the processor's current document: {@code start} and {@code length} in chars.
 *
 * @param start the offset of the first char
 * @param length the number of chars
 */
public record HtmlSpan(int start, int length) {

    public HtmlSpan {
        if (start < 0) {
            throw new IllegalArgumentException("start must not be negative: " + start);
        }
        if (length < 0) {
            throw new IllegalArgumentException("length must not be negative: " + length);
        }
    }

    /** The offset just after the span. */
    public int end() {
        return start + length;
    }
}
