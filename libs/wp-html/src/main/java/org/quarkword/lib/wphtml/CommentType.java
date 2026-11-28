package org.quarkword.lib.wphtml;

/** The kind of a comment token, as WordPress names it ({@code get_comment_type}). */
enum CommentType {
    /** {@code <!-- ... -->}. */
    HTML_COMMENT,
    /** {@code <!-->} or {@code <!--->}. */
    ABRUPTLY_CLOSED_COMMENT,
    /** A bogus comment such as {@code <!x>} or {@code <?x>}. */
    INVALID_HTML,
    /** {@code <![CDATA[ ... ]]>} in HTML, which has no real CDATA. */
    CDATA_LOOKALIKE,
    /** {@code <?target ... ?>} read as a bogus comment. */
    PI_NODE_LOOKALIKE;

    /** WordPress's name, such as {@code "COMMENT_AS_HTML_COMMENT"}. */
    String wordPressName() {
        return "COMMENT_AS_" + name();
    }
}
