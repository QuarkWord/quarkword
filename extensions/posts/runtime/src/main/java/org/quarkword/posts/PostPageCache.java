package org.quarkword.posts;

import java.util.function.Supplier;

/**
 * A caller's cache of query pages for {@link Posts#query(PostQuery, PostPageCache)}, as WordPress's query cache keys a
 * {@code WP_Query} on its variables after {@code pre_get_posts}: the posts module runs the {@link PostQueryFilter}s
 * first, on every call, then asks the cache for the page of the query as requested and as filtered. A cache answers a
 * page it keeps for both, or reads it with {@code read} (which runs the filtered query without filtering it again).
 */
@FunctionalInterface
public interface PostPageCache {

    /** The page of {@code requested}, which the query filters turned into {@code filtered}. */
    PostPage page(PostQuery requested, PostQuery filtered, Supplier<PostPage> read);
}
