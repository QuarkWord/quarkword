package org.quarkword.posts;

import java.util.Optional;

/**
 * WordPress's {@code oembed_cache} posts of the current site: where an embed rendered without a post keeps its oEmbed
 * answer. Each post is named (its slug) by the cache key, is published, and holds the HTML or {@code {{unknown}}} as
 * its content; its modification time is the time of the last fetch that gave HTML.
 *
 * <p>No capability is checked, and the posts are never exposed to REST, front queries or searches (the type is not
 * public, excluded from search and not shown in REST). Each write runs in its own transaction under the site's post
 * lock and reads the post again first, so concurrent writers of one key leave one post. The content is stored as given,
 * without the caller's save filters, as WordPress stores it with kses removed. A new post's author is the current user
 * (none for a visitor); an update keeps the author and the date. A write that fails (a refused lock, a database
 * error) is logged and changes nothing; a read that fails is logged and answers nothing. When a post of another
 * status (a draft, a private, pending or trashed one) holds the key's name, nothing is written: it is never found, and a new post
 * would take a numbered name no lookup finds either. A key that is not 1 to 200
 * lower-case ASCII letters, digits, {@code -} or {@code _} names no post: it is never found and never written.
 */
public interface OEmbedCachePosts {

    /** The post type of the cache posts. */
    String TYPE = "oembed_cache";

    /** The content WordPress caches for a URL that gave no HTML. */
    String UNKNOWN = "{{unknown}}";

    /**
     * The content of the published post named {@code key}, when one exists (the newest by date, then by id, should
     * several exist).
     */
    Optional<String> find(String key);

    /**
     * HTML found: updates the content and the modification time of the post named {@code key}, or creates it
     * (published, named {@code key}, the HTML as its content).
     *
     * @return whether the post named {@code key} now holds {@code html} (false: nothing was written, as when the write
     *     failed, the key names no post or an unpublished post holds its name)
     */
    boolean store(String key, String html);

    /**
     * A fetch that gave nothing: creates the post named {@code key} with {@value #UNKNOWN} only when none exists.
     *
     * @return whether the post was created (false: nothing was written, as when a post was found, the write failed,
     *     the key names no post or an unpublished post holds its name)
     */
    boolean storeUnknown(String key);
}
