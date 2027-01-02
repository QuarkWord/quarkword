package org.quarkword.lib.wphtml;

/**
 * One queued text replacement on the document: {@code length} chars from {@code start} become {@code text}. An
 * insertion has length 0.
 *
 * @param start where the replaced chars start
 * @param length how many chars are replaced
 * @param text the new text
 * @param kind what the replacement does to its attribute, or {@link Kind#TEXT} for one that is not an attribute edit
 * @param value for {@link Kind#VALUE}, the escaped value written between the quotes; otherwise null
 */
record Replacement(int start, int length, String text, Kind kind, String value) {

    /** What a replacement does to its attribute; {@link #TEXT} for the content between tags. */
    enum Kind {
        /** The attribute gets a quoted value. */
        VALUE,
        /** The attribute is written as a bare name. */
        BOOLEAN,
        /** The attribute is removed. */
        REMOVAL,
        /** Not an attribute edit: the content between two tags, or text inserted after a tag. */
        TEXT
    }

    static Replacement removal(int start, int length) {
        return new Replacement(start, length, "", Kind.REMOVAL, null);
    }

    boolean isRemoval() {
        return kind == Kind.REMOVAL;
    }

    /** How much longer the document gets. */
    int delta() {
        return text.length() - length;
    }

    int end() {
        return start + length;
    }
}
