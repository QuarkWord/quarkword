package org.quarkword.posts;

import org.quarkword.posts.runtime.Slugs;

/**
 * WordPress's {@code sanitize_title} in its save context with the {@code en_US} accent rules: the function the posts
 * module slugs titles with, published for callers that need the same text without the {@code SlugSanitizer} bean (the
 * block renderer's supports, for one).
 */
public final class SanitizeTitle {

    private SanitizeTitle() {}

    /**
     * {@code sanitize_title($title)} as WordPress runs it when saving: accents removed, tags stripped, lower-cased,
     * punctuation and spaces folded to dashes, non-ASCII percent-encoded.
     *
     * @throws NullPointerException when {@code title} is null
     */
    public static String of(String title) {
        return Slugs.sanitizeTitle(title);
    }
}
