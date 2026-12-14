package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.runtime.BlocksConfig;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.posts.PostPage;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.taxonomy.Taxonomies;

/**
 * The custom query of a Query block, run for the viewer: what post-template, the pagination links, no-results and
 * total list or count when the block does not inherit the main query. Each call builds the query from the block
 * context ({@link QueryBlockVars}) and runs it again, as WordPress does for each of those blocks. Public for the
 * module's tests only; it is not an API.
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

    @Inject
    public BlockQueries(
            Posts posts,
            PostTypes types,
            Taxonomies taxonomies,
            SiteContext site,
            BlockRenders renders,
            BlocksConfig config) {
        this.posts = posts;
        this.types = types;
        this.taxonomies = taxonomies;
        this.site = site;
        this.renders = renders;
        this.maxItems = config.maxQueryItems();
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
        return posts.query(query.query());
    }

    /**
     * The posts of {@code context}'s query at {@code page}, as {@link #custom} lists them, with the page size query-total
     * counts them by, from one build of the query: the size the query runs with, or -1 when it takes a
     * {@code posts_per_page} option of -1 (every post), as WordPress's {@code posts_per_page} keeps it.
     */
    public Counted counted(BlockRenderContext context, long page) {
        QueryBlockVars.BlockQuery query = build(context, page);
        PostPage found = query.matchesNothing() ? new PostPage(List.of(), 0, 0) : posts.query(query.query());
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
                posts.stickyPosts(),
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
