package org.quarkword.theme.qute;

import io.quarkus.qute.RawString;

/** The author of a post of the Qute API, as {@code PostApi.author()} gives it. */
public interface AuthorApi {

    /**
     * The author's display name ({@code get_the_author()}) as {@code esc_html} prints it: never unescaped, where
     * {@code the_author()} prints the stored name as it is; a reference already in the name is not encoded again. Empty
     * for a post without an author.
     */
    RawString name();

    /** {@code get_author_posts_url()}: the author's archive address, as {@code esc_url} writes it. */
    RawString link();
}
