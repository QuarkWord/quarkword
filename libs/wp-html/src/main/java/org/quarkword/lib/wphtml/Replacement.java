package org.quarkword.lib.wphtml;

/**
 * One queued text replacement on the document: {@code length} chars from {@code start} become {@code text}. An
 * insertion has length 0.
 *
 * @param start where the replaced chars start
 * @param length how many chars are replaced
 * @param text the new text
 * @param kind what the replacement does to its attribute: {@link #VALUE}, {@link #BOOLEAN} or {@link #REMOVAL}
 * @param value for {@link #VALUE}, the escaped value written between the quotes; otherwise null
 */
record Replacement(int start, int length, String text, int kind, String value) {

    /** The attribute gets a quoted value. */
    static final int VALUE = 0;
    /** The attribute is written as a bare name. */
    static final int BOOLEAN = 1;
    /** The attribute is removed. */
    static final int REMOVAL = 2;

    static Replacement removal(int start, int length) {
        return new Replacement(start, length, "", REMOVAL, null);
    }

    boolean isRemoval() {
        return kind == REMOVAL;
    }

    /** How much longer the document gets. */
    int delta() {
        return text.length() - length;
    }

    int end() {
        return start + length;
    }
}
