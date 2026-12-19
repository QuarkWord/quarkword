package org.quarkword.lib.wphtml;

/** The kind of token the processor stands on, as WordPress names it ({@code get_token_type}). */
public enum TokenType {
    /** An opening or closing tag, or a whole special element such as SCRIPT or TEXTAREA. */
    TAG("#tag"),
    TEXT("#text"),
    COMMENT("#comment"),
    DOCTYPE("#doctype"),
    /** {@code </} followed by something that is not a letter, such as {@code </%x>}. */
    FUNKY_COMMENT("#funky-comment"),
    /** {@code </>}. */
    PRESUMPTUOUS_TAG("#presumptuous-tag"),
    PROCESSING_INSTRUCTION("#processing-instruction"),
    /** Only in foreign content, which the tag processor never enters on its own; the rich-text walk reads it there. */
    CDATA_SECTION("#cdata-section");

    private final String wordPressName;

    TokenType(String wordPressName) {
        this.wordPressName = wordPressName;
    }

    /** WordPress's name for this token type, such as {@code "#tag"}. */
    public String wordPressName() {
        return wordPressName;
    }
}
