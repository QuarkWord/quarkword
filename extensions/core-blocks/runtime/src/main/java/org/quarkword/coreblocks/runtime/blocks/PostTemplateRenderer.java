package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.PostThumbnails;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SanitizeTitle;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.PostClasses;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/post-template}, as WordPress's render callback writes it: {@code <ul wrapper>} and one
 * {@code <li class="...">} per post of the query, holding the template's inner blocks rendered for that post.
 *
 * <ul>
 *   <li>The posts: with a truthy {@code query.inherit} in the block context, the main query's posts (none without a
 *       main query, as in a REST render); otherwise the Query block's own query ({@link BlockQueries}) at the page its
 *       page key gives ({@link QueryContext}). No post renders {@code ""}.
 *   <li>The wrapper's extra classes, in this order: {@code is-flex-container columns-<columns>} when the context's
 *       {@code displayLayout.type} is {@code flex} and the context has a {@code query} ({@code <columns>} as PHP prints
 *       it: {@code Array} for a list or an object, nothing when missing); {@code has-link-color} with a link colour;
 *       for a {@code grid} layout with a {@code columnCount} that PHP reads as non-empty, {@code columns-<count>}
 *       through {@code sanitize_title}, then {@code has-native-responsive-grid} when it also has a non-empty
 *       {@code minimumColumnWidth}.
 *   <li>Each item is one loop item ({@link BlockRenders#withLoopPost(org.quarkword.core.RenderPost, LoopItem,
 *       java.util.function.Supplier)}) with the post as the global post and {@code postType} and {@code postId} in the
 *       context of every block inside ({@link BlockRenders#renderInner}): an item of the main query outside the main
 *       loop, of its clone inside it, or of the block's own secondary query. After the last item the post data goes
 *       back to the main query's post ({@link BlockRenders#resetPostData()}), as {@code wp_reset_postdata()} does.
 *   <li>Before the first item, what the items' blocks read is read once for the list ({@link LoopCaches}): the posts,
 *       their authors and their terms, and their featured images when the template holds a featured image block or a
 *       cover using the featured image, as WordPress primes its caches for a query's posts.
 *   <li>The item's classes are {@link PostClasses} with {@code wp-block-post} first, attribute-escaped; with a truthy
 *       context {@code enhancedPagination} the {@code <li>} gets {@code data-wp-key="post-template-item-<id>"} before
 *       {@code class}. An item whose blocks render nothing is still an empty {@code <li>}.
 * </ul>
 */
@ApplicationScoped
public class PostTemplateRenderer implements BlockRenderer {

    static final String NAME = "core/post-template";

    private static final List<String> EXTRA = List.of("wp-block-post");

    private final BlockRenders renders;
    private final BlockQueries queries;
    private final BlockWrapper wrapper;
    private final RenderChains chains;
    private final PostThumbnails thumbnails;
    private final ThemeSupports theme;
    private final PostTypes types;
    private final Taxonomies taxonomies;
    private final Terms terms;
    private final Posts posts;
    private final SiteContext site;
    private final UserProfiles users;
    private final LoopCacheWrites writes;
    private final LinkBuilder links;
    private final RenderMedia media;

    @Inject
    public PostTemplateRenderer(
            BlockRenders renders,
            BlockQueries queries,
            BlockWrapper wrapper,
            RenderChains chains,
            PostThumbnails thumbnails,
            ThemeSupports theme,
            PostTypes types,
            Taxonomies taxonomies,
            Terms terms,
            Posts posts,
            SiteContext site,
            UserProfiles users,
            LoopCacheWrites writes,
            LinkBuilder links,
            RenderMedia media) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.queries = Objects.requireNonNull(queries, "queries");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.thumbnails = Objects.requireNonNull(thumbnails, "thumbnails");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.types = Objects.requireNonNull(types, "types");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.site = Objects.requireNonNull(site, "site");
        this.users = Objects.requireNonNull(users, "users");
        this.writes = Objects.requireNonNull(writes, "writes");
        this.links = Objects.requireNonNull(links, "links");
        this.media = Objects.requireNonNull(media, "media");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public boolean skipInnerBlocks() {
        return true;
    }

    @Override
    public String render(BlockRenderContext context) {
        Optional<BlockInstance> block = context.block();
        if (block.isEmpty()) {
            return "";
        }
        RenderScope scope = renders.scope();
        boolean inherit = QueryContext.inherit(context);
        List<PostSnapshot> items = inherit
                ? scope.mainQuery().map(MainQuery::posts).orElse(List.of())
                : queries.custom(context, QueryContext.page(scope, QueryContext.pageKey(context)))
                        .posts();
        if (items.isEmpty()) {
            return "";
        }
        ObjectNode blockContext = context.blockContext();
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", PhpValues.trim(wrapperClasses(blockContext, context.attributes())));
        String wrapperAttributes = wrapper.attributes(extra);
        boolean keyed = PhpValues.truthy(blockContext.get("enhancedPagination"));
        boolean mainLoopRunning = scope.inTheLoop();
        LoopItem item = inherit
                ? (mainLoopRunning ? LoopItem.mainQueryClone() : LoopItem.mainLoop())
                : LoopItem.secondary(mainLoopRunning);
        prime(scope, block.get(), items);
        PostClasses.Facts facts = facts(scope);
        StringBuilder html = new StringBuilder();
        html.append("<ul ").append(wrapperAttributes).append('>');
        for (PostSnapshot post : items) {
            ObjectNode overrides = JsonNodeFactory.instance.objectNode();
            overrides.put("postType", post.type());
            overrides.put("postId", post.id().value());
            String inner =
                    renders.withLoopPost(post.renderPost(), item, () -> renders.renderInner(block.get(), overrides));
            String classes = String.join(" ", PostClasses.classes(post, EXTRA, termsOf(scope, post), facts));
            html.append("<li");
            if (keyed) {
                html.append(" data-wp-key=\"post-template-item-")
                        .append(post.id().value())
                        .append('"');
            }
            html.append(" class=\"").append(Kses.escAttr(classes)).append("\">");
            html.append(inner).append("</li>");
        }
        // a post loop ends with wp_reset_postdata()
        renders.resetPostData();
        return html.append("</ul>").toString();
    }

    /** The wrapper's own classes, before PHP's trim, as listed in the class comment. */
    static String wrapperClasses(ObjectNode blockContext, ObjectNode attributes) {
        StringBuilder classes = new StringBuilder();
        JsonNode displayLayout = blockContext.get("displayLayout");
        JsonNode query = blockContext.get("query");
        if (displayLayout != null && !displayLayout.isNull() && query != null && !query.isNull()) {
            JsonNode type = displayLayout.isObject() ? displayLayout.get("type") : null;
            if (type != null && type.isTextual() && type.textValue().equals("flex")) {
                classes.append("is-flex-container columns-").append(PhpValues.phpString(displayLayout.get("columns")));
            }
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            classes.append(" has-link-color");
        }
        JsonNode layout = attributes.get("layout");
        if (layout != null && layout.isObject()) {
            JsonNode type = layout.get("type");
            JsonNode columnCount = layout.get("columnCount");
            if (type != null && type.isTextual() && type.textValue().equals("grid") && PhpValues.truthy(columnCount)) {
                classes.append(' ').append(SanitizeTitle.of("columns-" + PhpValues.phpString(columnCount)));
                if (PhpValues.truthy(layout.get("minimumColumnWidth"))) {
                    classes.append(" has-native-responsive-grid");
                }
            }
        }
        return classes.toString();
    }

    /**
     * Reads once for the list what its items' blocks read, as WordPress primes its caches for a query's posts: the
     * posts, their authors and their terms ({@link LoopCaches}), and their featured images when an inner block, at any
     * depth, is a post featured image or a cover using the featured image ({@code update_post_thumbnail_cache}).
     */
    private void prime(RenderScope scope, BlockInstance block, List<PostSnapshot> items) {
        if (Arc.container().requestContext().isActive()) {
            // the request's term writes from now on forget what is primed
            writes.watch();
        }
        LoopCaches caches = LoopCaches.of(scope);
        caches.prime(scope, items, users, terms, taxonomies);
        caches.primeLinks(items, links);
        if (usesFeaturedImage(block.parsedBlock())) {
            thumbnails.prime(items);
        }
    }

    /**
     * Whether a block inside {@code template}, at any depth, is {@code core/post-featured-image} or a
     * {@code core/cover} whose saved {@code useFeaturedImage} PHP reads as true.
     */
    static boolean usesFeaturedImage(Block template) {
        Deque<Block> pending = new ArrayDeque<>(template.innerBlocks());
        while (!pending.isEmpty()) {
            Block inner = pending.pop();
            String name = inner.name();
            if ("core/post-featured-image".equals(name)
                    || ("core/cover".equals(name) && PhpValues.truthy(inner.attribute("useFeaturedImage")))) {
                return true;
            }
            pending.addAll(inner.innerBlocks());
        }
        return false;
    }

    /**
     * The post's terms of a taxonomy for its classes, as {@code get_the_terms} reads them: any public taxonomy's (as
     * the list primed them, else read); none when the post is gone since the query read it.
     */
    private Function<String, List<TermSnapshot>> termsOf(RenderScope scope, PostSnapshot post) {
        return taxonomy -> {
            try {
                Optional<List<TermSnapshot>> primed = LoopCaches.of(scope).postTerms(scope, post.id(), taxonomy);
                return primed.isPresent() ? primed.get() : terms.publicPostTerms(post.id(), taxonomy);
            } catch (UnauthorizedException | ForbiddenException | PostException | TermException refused) {
                return List.of();
            }
        };
    }

    /** What the item classes read from the site, the theme and the request, the sticky posts read once per list. */
    private PostClasses.Facts facts(RenderScope scope) {
        boolean homeFirstPage = scope.mainQuery()
                .filter(main -> main.is("is_home") && !main.is("is_paged"))
                .isPresent();
        Set<PostId> sticky = homeFirstPage ? new HashSet<>(posts.stickyPosts()) : Set.of();
        Optional<PostSnapshot> attachmentPage = scope.mainQuery()
                .filter(main -> main.is("is_attachment"))
                .flatMap(MainQuery::queried)
                .filter(Queried.Post.class::isInstance)
                .map(queried -> ((Queried.Post) queried).post());
        ZoneId zone = site.zone();
        return new PostClasses.Facts() {
            @Override
            public boolean supportsFormats(String type) {
                return types.supports(type, "post-formats");
            }

            @Override
            public List<String> publicTaxonomies(String type) {
                return taxonomies.forType(type).stream()
                        .filter(TaxonomyDefinition::publicly)
                        .map(TaxonomyDefinition::key)
                        .toList();
            }

            @Override
            public boolean passwordRequired(PostSnapshot post) {
                return chains.passwordRequired(post);
            }

            @Override
            public boolean themeSupportsThumbnails() {
                return theme.has("post-thumbnails");
            }

            @Override
            public long thumbnailId(PostId post) {
                return thumbnails.thumbnailId(post);
            }

            @Override
            public boolean stickyShown(PostId post) {
                return sticky.contains(post);
            }

            @Override
            public boolean isAttachment(PostSnapshot post) {
                return attachmentPage
                        .map(attachment -> PostClasses.namedBy(attachment, post, zone, mimeType(post)))
                        .orElse(false);
            }
        };
    }

    /** The post's {@code post_mime_type}: an attachment's type as stored, {@code ""} for any other post. */
    private String mimeType(PostSnapshot post) {
        return post.type().equals("attachment")
                ? media.attachment(post.id().value())
                        .map(RenderMedia.AttachmentView::mimeType)
                        .orElse("")
                : "";
    }
}
