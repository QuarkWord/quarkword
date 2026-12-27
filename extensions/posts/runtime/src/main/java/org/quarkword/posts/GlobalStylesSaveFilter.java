package org.quarkword.posts;

import java.util.Optional;

/**
 * WordPress's content filter for global styles ({@code wp_filter_global_styles_post}), which runs on the content of
 * every filtered save, whatever the post type, before kses: content that decodes as flagged user global styles keeps
 * only what WordPress keeps of it; any other content is left alone. The default, used when no module knows global
 * styles, is absent and leaves every content unchanged.
 */
public interface GlobalStylesSaveFilter {

    /** Whether a module filters global styles content. */
    boolean present();

    /**
     * The content as WordPress's filter leaves it, or empty where WordPress's filter returns {@code false} (the post
     * is then saved with empty content).
     *
     * @param filters the caller's save filters: custom CSS is kept only for a caller whose custom CSS is not stripped
     */
    Optional<String> filter(String content, SaveFilters filters);
}
