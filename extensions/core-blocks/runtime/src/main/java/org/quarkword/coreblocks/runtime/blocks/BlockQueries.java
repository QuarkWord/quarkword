package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.runtime.BlocksConfig;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.posts.PostPage;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.taxonomy.Taxonomies;

/**
 * The custom query of a Query block, run for the viewer: what post-template, the pagination links, no-results and
 * total list or count when the block does not inherit the main query. Each call builds the query from the block
 * context ({@link QueryBlockVars}) for each of those blocks, as WordPress does; within a request an identical query
 * for the same viewer is answered from the request's memo ({@link BlockQueryMemo}), as WordPress's query cache answers
 * it, so a Query block's post-template, pagination and total read the posts once. Public for the module's tests only;
 * it is not an API.
 */
@ApplicationScoped
public class BlockQueries {

    /** WordPress's default for the {@code posts_per_page} option. */
    private static final long DEFAULT_PER_PAGE = 10;

    private final Posts posts;
    private final PostTypes types;
    private final Taxonomies taxonomies;
    private final SiteContext site;
    private final BlockRenders renders;
    private final int maxItems;
    private final BlockQueryWrites writes;
    private final Instance<CurrentIdentityAssociation> identities;

    @Inject
    public BlockQueries(
            Posts posts,
            PostTypes types,
            Taxonomies taxonomies,
            SiteContext site,
            BlockRenders renders,
            BlocksConfig config,
            BlockQueryWrites writes,
            Instance<CurrentIdentityAssociation> identities) {
        this.posts = posts;
        this.types = types;
        this.taxonomies = taxonomies;
        this.site = site;
        this.renders = renders;
        this.maxItems = config.maxQueryItems();
        this.writes = writes;
        this.identities = identities;
    }

    /**
     * The posts of {@code context}'s query at {@code page}, as the viewer may read them: none (found 0, no pages) for
     * a query that matches nothing without running it; a page beyond the last holds only the sticky posts WordPress
     * adds there.
     */
    public PostPage custom(BlockRenderContext context, long page) {
        QueryBlockVars.BlockQuery query = build(context, page);
        if (query.matchesNothing()) {
            return new PostPage(List.of(), 0, 0);
        }
        return run(query.query());
    }

    /**
     * The posts of {@code query} as the viewer may read them, uncounted ({@link PostQuery#noFoundRows}), as WordPress's
     * {@code get_posts} passes {@code no_found_rows}: for a list that shows no total, such as latest-posts. An
     * identical query of the request answers from its memo.
     */
    public List<PostSnapshot> uncounted(PostQuery query) {
        return run(query.toBuilder().noFoundRows(true).build()).posts();
    }

    /**
     * {@code query}'s page for the viewer: the query filters run on every call, and the request's memo answers a query
     * asked before in the request whose filtered query is the same too, as WordPress's query cache keys on the query
     * after {@code pre_get_posts}; outside a request it is run each time.
     */
    private PostPage run(PostQuery query) {
        if (!Arc.container().requestContext().isActive()) {
            return posts.query(query);
        }
        // the request's writes from now on forget the kept pages
        writes.watch();
        BlockQueryMemo memo = BlockQueryMemo.of(renders.scope());
        long siteId = site.siteId().value();
        String who = viewer();
        return posts.query(query, (requested, filtered, read) -> memo.page(siteId, who, requested, filtered, read));
    }

    /** The site's sticky posts, read once per request in a request (forgotten when a post is stuck or unstuck). */
    private List<PostId> stickyPosts(RenderScope scope) {
        if (!Arc.container().requestContext().isActive()) {
            return posts.stickyPosts();
        }
        writes.watch();
        return BlockQueryMemo.of(scope).stickyPosts(site.siteId().value(), posts::stickyPosts);
    }

    /** The memo's key of the current identity: the system, a QuarkWord user, another principal, or nobody. */
    private String viewer() {
        if (!identities.isResolvable()) {
            return "anonymous";
        }
        SecurityIdentity identity = identities.get().getIdentity();
        if (identity == null || identity.isAnonymous()) {
            return "anonymous";
        }
        if (SystemIdentity.isSystem(identity)) {
            return "system";
        }
        return QuarkWordPrincipal.of(identity)
                .map(principal -> "user:" + principal.user().value())
                .orElseGet(() -> "principal:" + identity.getPrincipal().getName());
    }

    /**
     * The posts of {@code context}'s query at {@code page}, as {@link #custom} lists them, with the page size
     * query-total counts them by, from one build of the query: the size the query runs with, or -1 when it takes a
     * {@code posts_per_page} option of -1 (every post), as WordPress's {@code posts_per_page} keeps it.
     */
    public Counted counted(BlockRenderContext context, long page) {
        QueryBlockVars.BlockQuery query = build(context, page);
        PostPage found = query.matchesNothing() ? new PostPage(List.of(), 0, 0) : run(query.query());
        return new Counted(found, query.totalPerPage());
    }

    /** A page of a block query and the page size query-total counts it by. */
    public record Counted(PostPage page, int perPage) {}

    /** The site's {@code posts_per_page} option as {@code WP_Query} normalises it, uncapped (-1 is every post). */
    public long optionPerPage() {
        return QueryBlockVars.optionPerPage(site.options().integer("posts_per_page", DEFAULT_PER_PAGE));
    }

    private QueryBlockVars.BlockQuery build(BlockRenderContext context, long page) {
        Objects.requireNonNull(context, "context");
        JsonNode query = context.blockContext().get("query");
        return QueryBlockVars.build(query, page, environment(renders.scope()));
    }

    private QueryBlockVars.QueryEnvironment environment(RenderScope scope) {
        long globalPostId = scope.currentPost().map(post -> post.id().value()).orElse(0L);
        return new QueryBlockVars.QueryEnvironment(
                stickyPosts(scope),
                globalPostId,
                maxItems,
                type -> types.find(type).map(PostPermissions::typeViewable).orElse(false),
                types::hierarchical,
                taxonomy -> taxonomies
                        .find(taxonomy)
                        .map(TaxonomyDefinition::publiclyQueryable)
                        .orElse(false),
                Set.copyOf(PostFormats.SLUGS),
                site.options().integer("posts_per_page", DEFAULT_PER_PAGE));
    }
}
