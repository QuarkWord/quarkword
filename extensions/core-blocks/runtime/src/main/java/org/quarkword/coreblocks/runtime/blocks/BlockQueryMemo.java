package org.quarkword.coreblocks.runtime.blocks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostPage;
import org.quarkword.posts.PostQuery;

/**
 * The pages the block queries of one request found, as WordPress's query cache answers an identical {@code WP_Query}
 * of the same request without SQL: post-template, the pagination links, no-results and total of one Query block run
 * the query once, and so do two Query blocks or two latest-posts lists with the same settings. One per request, a slot
 * of its render scope, so two requests never share one.
 *
 * <p>A page is kept under the site, the viewer (whose capabilities decide which private posts the query finds), the
 * query as built from the block's settings and the site's options (its normalised arguments, the page, the page size
 * and the sticky posts read for it) and the query as the {@code PostQueryFilter}s turned it, which run on every call
 * before the memo is asked, as WordPress keys its cache on the query after {@code pre_get_posts}: a filter that answers
 * differently for the same block query (one that leaves out the loop's current post) gets its own page. Conditions and
 * search columns of other modules that read state outside the query are not part of the key. A query ordered at
 * random is never kept, as WordPress never caches one. The request's writes that can change what a query finds forget every page ({@link
 * BlockQueryWrites}): a post saved, trashed, restored, deleted or re-parented, an attachment added or edited, a post
 * stuck or unstuck, terms assigned, a term created, updated or deleted, an option changed, and a change of a user's
 * roles or super-admin grant. A post meta value written in the request fires no event, so a page read before it keeps
 * the posts' old meta, as the request's post cache does; WordPress reads the query again then.
 */
final class BlockQueryMemo {

    /** A kept page: the site, the viewer it was found for, the query as built and as the query filters left it. */
    private record Key(long site, String viewer, PostQuery requested, PostQuery filtered) {}

    private final Map<Key, PostPage> pages = new HashMap<>();

    /** The site's sticky posts, by site, as the queries were built with them. */
    private final Map<Long, List<PostId>> sticky = new HashMap<>();

    /** The request's memo. */
    static BlockQueryMemo of(RenderScope scope) {
        return Objects.requireNonNull(scope, "scope").slot(BlockQueryMemo.class, BlockQueryMemo::new);
    }

    /**
     * The page {@code requested}, filtered into {@code filtered}, finds for {@code viewer} on {@code site}: the one
     * kept, else what {@code run} reads, kept unless the query orders at random.
     */
    PostPage page(long site, String viewer, PostQuery requested, PostQuery filtered, Supplier<PostPage> run) {
        Objects.requireNonNull(viewer, "viewer");
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(filtered, "filtered");
        if (random(requested) || random(filtered)) {
            return run.get();
        }
        Key key = new Key(site, viewer, requested, filtered);
        PostPage kept = pages.get(key);
        if (kept == null) {
            kept = Objects.requireNonNull(run.get(), "page");
            pages.put(key, kept);
        }
        return kept;
    }

    /**
     * The site's sticky posts the queries are built with ({@code sticky_posts}, which WordPress reads from its option
     * cache): the ones kept, else what {@code read} gives, kept.
     */
    List<PostId> stickyPosts(long site, Supplier<List<PostId>> read) {
        return sticky.computeIfAbsent(site, key -> List.copyOf(read.get()));
    }

    /** Forgets every kept page and the sticky posts. */
    void forget() {
        pages.clear();
        sticky.clear();
    }

    private static boolean random(PostQuery query) {
        return query.orderBy().stream().anyMatch(order -> order.key() == OrderKey.RAND);
    }
}
