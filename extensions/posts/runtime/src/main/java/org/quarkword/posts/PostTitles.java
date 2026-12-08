package org.quarkword.posts;

import java.util.Objects;

/**
 * WordPress's {@code get_the_title} prefixes on the front end: {@code Protected: } before the title of a post with a
 * password (neither empty nor {@code "0"}, whatever the visitor's cookie), else {@code Private: } before the title of
 * a post whose status is {@code private}. The {@code the_title} filters run after the prefix, so callers apply them to
 * the prefixed text. Places that print the bare title (the document title, adjacent post links) take no prefix.
 */
public final class PostTitles {

    private PostTitles() {}

    /** {@code title} with the post's prefix, as {@link PostTitles} describes it. */
    public static String prefixed(PostSnapshot post, String title) {
        Objects.requireNonNull(post, "post");
        return prefixed(title, post.password(), post.status());
    }

    /** {@code title} with the prefix a post with {@code password} and {@code status} gets. */
    public static String prefixed(String title, String password, String status) {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(password, "password");
        Objects.requireNonNull(status, "status");
        if (!password.isEmpty() && !password.equals("0")) {
            return "Protected: " + title;
        }
        if (status.equals("private")) {
            return "Private: " + title;
        }
        return title;
    }
}
