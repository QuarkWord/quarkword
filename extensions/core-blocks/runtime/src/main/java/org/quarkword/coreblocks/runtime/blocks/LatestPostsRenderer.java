package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.runtime.BlocksConfig;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderChains.ExcerptOverrides;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.UserId;
import org.quarkword.coreblocks.PostThumbnails;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.SiteZone;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostOrders;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SanitizeTitle;
import org.quarkword.posts.TaxClause;
import org.quarkword.posts.TaxQuery;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/latest-posts}, as WordPress's render callback writes it: {@code <ul wrapper>}, then one
 * {@code <li>…</li>} and a line feed per post, then {@code </ul>}; an empty list when no post is found.
 *
 * <p>The posts are the site's published posts of type {@code post} (never a private, draft or scheduled one, whoever
 * views), sticky posts in their place, read as WordPress's {@code WP_Query} reads the attributes:
 *
 * <ul>
 *   <li>{@code postsToShow} (default 5): empty as PHP reads it ({@code 0}, {@code "0"}) takes the site's
 *       {@code posts_per_page} option; a value equal to -1 lists every post; otherwise PHP's {@code (int)}, its
 *       absolute value below -1 and 1 for 0 ({@code "3.7"} is 3, {@code 0.5} and {@code 1e400} are 1). A value whose
 *       cast is -1 without being -1 ({@code -1.5}), or whose absolute value leaves the integer range
 *       ({@code -9223372036854775809}), makes WordPress's query fail: the list is empty. The size is capped at
 *       {@code quarkword.blocks.max-query-items}, every post included.
 *   <li>{@code categories} (a list of objects; a text is turned into one by {@link LatestPostsCategoriesFilter}): the
 *       {@code id} of each object that has one, as PHP's {@code absint} reads it, the posts of those categories
 *       themselves (not of their children); ids that are all 0 find nothing; no id at all is no condition. A list
 *       keeps its first {@value QueryBlockVars#MAX_IDS} distinct ids.
 *   <li>{@code selectedAuthor}: PHP's text of it keeping only digits and hyphens ({@code 2.5} is 25, {@code 1e15}
 *       is 1015, {@code "0e503"} is 0503); none when that is empty or a number equal to 0 ({@code "00"},
 *       {@code "-0"}); otherwise the posts of the author its leading integer names, or, when it starts with a hyphen,
 *       the posts of every other author.
 *   <li>{@code order} and {@code orderBy} as WordPress reads them ({@link PostOrders}).
 * </ul>
 *
 * <p>Each item is one loop item of the block's own query ({@link LoopItem#secondary}), with the post as the global
 * post: its featured image ({@code displayFeaturedImage} and a thumbnail id), its title link (the front-end title,
 * {@code (no title)} when empty as PHP reads it), its author ({@code displayAuthor}; {@code by} and the stored display
 * name, unless empty), its date ({@code displayPostDate}; the {@code c} date and the {@code date_format} date, as
 * stored) and its content ({@code displayPostContent}): with {@code displayPostContentRadio} {@code excerpt}, the
 * excerpt at {@code excerptLength} words, its {@code  [&hellip;]} replaced by a read-more link when PHP's integer of
 * the length is not above the length; with {@code full_post}, the stored content through WordPress's block content
 * filters, once per post along the render (a post reaching itself shows an empty content the second time). A post
 * whose password the visitor has not given shows {@code This content is password protected.} for either. After the
 * list the post data goes back to the global post the block found, as WordPress's {@code setup_postdata} leaves it.
 * The posts' authors and terms, and their featured images when shown, are read once for the list.
 */
@ApplicationScoped
public class LatestPostsRenderer implements BlockRenderer {

    static final String NAME = "core/latest-posts";

    /** The more text WordPress ends a trimmed excerpt with. */
    static final String MORE = " [&hellip;]";

    static final String PROTECTED = "This content is password protected.";

    /** The guard kind of a post whose full content is being rendered. */
    static final String GUARD = "latest-posts";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final Posts posts;
    private final BlockQueries queries;
    private final PostThumbnails thumbnails;
    private final PostDataBinding dates;
    private final UserProfiles users;
    private final Terms terms;
    private final Taxonomies taxonomies;
    private final LoopCacheWrites writes;
    private final SiteContext site;
    private final int maxItems;
    private final Kses kses = Kses.wordPress();

    @Inject
    public LatestPostsRenderer(
            BlockRenders renders,
            RenderChains chains,
            BlockWrapper wrapper,
            LinkBuilder links,
            Posts posts,
            BlockQueries queries,
            PostThumbnails thumbnails,
            PostDataBinding dates,
            UserProfiles users,
            Terms terms,
            Taxonomies taxonomies,
            LoopCacheWrites writes,
            SiteContext site,
            BlocksConfig config) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.queries = Objects.requireNonNull(queries, "queries");
        this.thumbnails = Objects.requireNonNull(thumbnails, "thumbnails");
        this.dates = Objects.requireNonNull(dates, "dates");
        this.users = Objects.requireNonNull(users, "users");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.writes = Objects.requireNonNull(writes, "writes");
        this.site = Objects.requireNonNull(site, "site");
        this.maxItems = config.maxQueryItems();
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        RenderScope scope = renders.scope();
        List<PostSnapshot> items = posts(attributes);

        Optional<RenderPost> previous = scope.currentPost();
        StringBuilder list = new StringBuilder();
        if (!items.isEmpty()) {
            prime(scope, items, PhpValues.truthy(attributes.get("displayFeaturedImage")));
            LoopItem item = LoopItem.secondary(scope.inTheLoop());
            Item shape = new Item(attributes);
            Dates dated = shape.date() ? new Dates(dates.zone(), site.options().string("date_format", "")) : null;
            for (PostSnapshot post : items) {
                list.append(renders.withLoopPost(post.renderPost(), item, () -> item(post, shape, dated, scope)));
            }
        }
        // the previous global post is set up again, not the main query's (WordPress's setup_postdata)
        previous.ifPresent(renders::setupPostData);

        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", listClasses(attributes));
        return "<ul " + wrapper.attributes(extra) + ">" + list + "</ul>";
    }

    /**
     * The posts the list shows for the prepared {@code attributes}, as the viewer may read them; none where WordPress's
     * query fails. Public for the module's tests only; it is not an API.
     */
    public List<PostSnapshot> posts(ObjectNode attributes) {
        return query(attributes, queries.optionPerPage(), maxItems)
                .map(q -> posts.query(q).posts())
                .orElse(List.of());
    }

    /** What every item of the list shows, from the block's attributes. */
    private record Item(
            boolean image,
            String size,
            String imageClasses,
            String style,
            boolean imageLink,
            boolean author,
            boolean date,
            boolean excerpt,
            boolean fullPost,
            int excerptLength,
            boolean readMore) {

        Item(ObjectNode attributes) {
            this(
                    PhpValues.truthy(attributes.get("displayFeaturedImage")),
                    text(attributes.get("featuredImageSizeSlug"), "thumbnail"),
                    LatestPostsRenderer.imageClasses(attributes.get("featuredImageAlign")),
                    imageStyle(attributes),
                    PhpValues.truthy(attributes.get("addLinkToFeaturedImage")),
                    PhpValues.truthy(attributes.get("displayAuthor")),
                    PhpValues.truthy(attributes.get("displayPostDate")),
                    PhpValues.truthy(attributes.get("displayPostContent"))
                            && "excerpt".equals(text(attributes.get("displayPostContentRadio"), "excerpt")),
                    PhpValues.truthy(attributes.get("displayPostContent"))
                            && "full_post".equals(text(attributes.get("displayPostContentRadio"), "excerpt")),
                    PostExcerptRenderer.wordLimit(attributes.get("excerptLength")),
                    LatestPostsRenderer.readMore(attributes.get("excerptLength")));
        }
    }

    /** The site's zone and {@code date_format}, read once for a list showing dates. */
    private record Dates(SiteZone zone, String format) {}

    /** One {@code <li>} and its line feed, for {@code post} as the global post. */
    private String item(PostSnapshot post, Item shape, Dates dated, RenderScope scope) {
        String title = chains.title(post);
        if (title.isEmpty() || title.equals("0")) {
            title = "(no title)";
        }
        String link = kses.escUrl(links.post(post));
        StringBuilder li = new StringBuilder("<li>");
        if (shape.image() && thumbnails.thumbnailId(post.id()) != 0) {
            String image = thumbnails.html(post.id(), shape.size(), Map.of("style", shape.style()));
            if (shape.imageLink()) {
                image = "<a href=\"" + link + "\" aria-label=\"" + Kses.escAttr(title) + "\">" + image + "</a>";
            }
            li.append("<div class=\"")
                    .append(shape.imageClasses())
                    .append("\">")
                    .append(image)
                    .append("</div>");
        }
        li.append("<a class=\"wp-block-latest-posts__post-title\" href=\"")
                .append(link)
                .append("\">")
                .append(title)
                .append("</a>");
        if (shape.author()) {
            String name = authorName(scope, post);
            if (!name.isEmpty() && !name.equals("0")) {
                li.append("<div class=\"wp-block-latest-posts__post-author\">by ")
                        .append(name)
                        .append("</div>");
            }
        }
        if (dated != null) {
            SiteZone zone = dated.zone();
            String stored = PostDataBinding.mysqlDate(post.localDate(zone.zone()));
            String format = dated.format();
            li.append("<time datetime=\"")
                    .append(Kses.escAttr(WpDates.mysql2date("c", stored, true, zone, DateLocale.enUs())
                            .orElse("")))
                    .append("\" class=\"wp-block-latest-posts__post-date\">")
                    .append(WpDates.mysql2date(format, stored, true, zone, DateLocale.enUs())
                            .orElse(""))
                    .append("</time>");
        }
        if (shape.excerpt()) {
            li.append("<div class=\"wp-block-latest-posts__post-excerpt\">")
                    .append(excerpt(post, shape, link, title))
                    .append("</div>");
        }
        if (shape.fullPost()) {
            li.append("<div class=\"wp-block-latest-posts__post-full-content\">")
                    .append(fullPost(post, scope))
                    .append("</div>");
        }
        return li.append("</li>\n").toString();
    }

    /** The excerpt at the block's length, its more text turned into the read-more link where WordPress does. */
    private String excerpt(PostSnapshot post, Item shape, String link, String title) {
        if (chains.passwordRequired(post)) {
            return PROTECTED;
        }
        String excerpt =
                chains.getExcerpt(post, new ExcerptOverrides(OptionalInt.of(shape.excerptLength()), Optional.empty()));
        if (shape.readMore() && excerpt.endsWith(MORE)) {
            excerpt = excerpt.substring(0, excerpt.length() - MORE.length())
                    + "… <a class=\"wp-block-latest-posts__read-more\" href=\"" + link
                    + "\" rel=\"noopener\">Read more<span class=\"screen-reader-text\">: " + Kses.escAttr(title)
                    + "</span></a>";
        }
        return excerpt;
    }

    /**
     * The stored content through the block content filters, empty while a render this one is nested in shows the same
     * post's content.
     */
    private String fullPost(PostSnapshot post, RenderScope scope) {
        if (chains.passwordRequired(post)) {
            return PROTECTED;
        }
        String content = scope.guarded(
                        GUARD,
                        Long.toString(post.id().value()),
                        () -> chains.blockContentFilters(post.content(), GUARD))
                .orElse("");
        return content.replace("]]>", "]]&gt;");
    }

    /** The stored display name of the post's author, as its list primed it; empty without one. */
    private String authorName(RenderScope scope, PostSnapshot post) {
        Optional<UserId> author = post.author();
        if (author.isEmpty()) {
            return "";
        }
        return LoopCaches.of(scope)
                .author(author.get())
                .orElseGet(() -> users.find(author.get()))
                .map(UserProfile::displayName)
                .orElse("");
    }

    /** Reads once for the list what its items read: the posts, their authors and terms, and their featured images. */
    private void prime(RenderScope scope, List<PostSnapshot> items, boolean images) {
        if (Arc.container().requestContext().isActive()) {
            // the request's term writes from now on forget what is primed
            writes.watch();
        }
        LoopCaches.of(scope).prime(scope, items, users, terms, taxonomies);
        if (images) {
            thumbnails.prime(items);
        }
    }

    /**
     * The block's query, as {@code WP_Query} reads the attributes (see the class comment); empty when WordPress's
     * query fails, so the list is empty.
     */
    static Optional<PostQuery> query(ObjectNode attributes, long optionPerPage, int maxItems) {
        PostQuery.Builder builder = PostQuery.builder().types("post").statuses("publish");
        long size = size(attributes.get("postsToShow"), optionPerPage);
        if (size == FAILS) {
            return Optional.empty();
        }
        builder.perPage((int) (size == -1 ? maxItems : Math.min(size, maxItems)));

        List<JsonNode> ids = categoryIds(attributes.get("categories"));
        if (!ids.isEmpty()) {
            List<Long> kept = QueryBlockVars.absints(ids, false, new int[] {QueryBlockVars.MAX_IDS});
            builder.taxQuery(new TaxQuery(
                    TaxClause.Relation.AND,
                    List.of(new TaxClause.Terms("category", kept, false, TaxClause.Operator.IN))));
        }

        author(attributes.get("selectedAuthor"), builder);

        String order = text(attributes.get("order"), "desc");
        for (PostOrder entry : PostOrders.parse(text(attributes.get("orderBy"), "date"), order)) {
            builder.orderBy(entry.key(), entry.ascending());
        }
        return Optional.of(builder.build());
    }

    /** The size answer for a query WordPress's database refuses. */
    static final long FAILS = Long.MIN_VALUE;

    /**
     * The posts per page {@code WP_Query} takes from {@code postsToShow}: -1 for every post, {@link #FAILS} where its
     * query fails, else the count (uncapped).
     */
    static long size(JsonNode value, long optionPerPage) {
        if (!PhpValues.truthy(value)) {
            return optionPerPage;
        }
        if (phpNumber(value) == -1.0) {
            return -1;
        }
        long cast = PhpValues.toLong(value);
        if (cast == Long.MIN_VALUE || cast == -1) {
            // the absolute value is a float, or the cast is -1 without the value being -1: LIMIT 0, -1
            return FAILS;
        }
        if (cast < -1) {
            return -cast;
        }
        return cast == 0 ? 1 : cast;
    }

    /** The {@code id} values of the list's objects that have one, as PHP's {@code array_column} gives them. */
    static List<JsonNode> categoryIds(JsonNode categories) {
        List<JsonNode> ids = new ArrayList<>();
        if (categories == null || !categories.isArray()) {
            return ids;
        }
        for (JsonNode entry : categories) {
            if (entry.isObject() && entry.has("id")) {
                ids.add(entry.get("id"));
            }
        }
        return ids;
    }

    /**
     * The author condition of {@code selectedAuthor} (see the class comment). An excluded author 0 excludes nothing,
     * as no post has that author.
     */
    static void author(JsonNode value, PostQuery.Builder builder) {
        if (value == null || value.isNull() || value.isContainerNode() || value.isBoolean()) {
            return;
        }
        if (value.isTextual() && !org.quarkword.core.runtime.PhpValues.isNumeric(value.textValue())) {
            return;
        }
        String text = PhpValues.phpString(value);
        StringBuilder kept = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '0' && c <= '9') || c == '-') {
                kept.append(c);
            }
        }
        // WordPress's '0' != author, on the kept text: none for an empty one and for one whose number is 0
        if (kept.isEmpty() || zero(kept)) {
            return;
        }
        long id = PhpValues.toLong(TextNode.valueOf(kept.toString()));
        if (kept.charAt(0) == '-') {
            if (id != 0 && id != Long.MIN_VALUE) {
                builder.authorNotIn(UserId.of(Math.abs(id)));
            }
        } else if (id > 0) {
            builder.authorIn(UserId.of(id));
        }
    }

    /** Whether a text of digits and hyphens is a number equal to 0 as PHP compares it ({@code "00"}, {@code "-0"}). */
    private static boolean zero(CharSequence kept) {
        int start = kept.charAt(0) == '-' ? 1 : 0;
        if (start == kept.length()) {
            return false;
        }
        for (int i = start; i < kept.length(); i++) {
            if (kept.charAt(i) != '0') {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the read-more link replaces the more text: PHP's integer of {@code excerptLength} is not above the
     * length itself, compared as PHP compares numbers. A length counted as absent (55) allows it.
     */
    static boolean readMore(JsonNode length) {
        if (length == null || length.isNull() || !(length.isNumber() || length.isTextual())) {
            return true;
        }
        long cast = PhpValues.toLong(length);
        if (cast == Long.MAX_VALUE || PhpValues.isInt(length)) {
            return true;
        }
        return (double) cast <= phpNumber(length);
    }

    /** PHP's numeric value of a number or a numeric text, as a float; NaN for anything else. */
    private static double phpNumber(JsonNode value) {
        if (PhpValues.isInt(value)) {
            return value.longValue();
        }
        if (value.isNumber()) {
            return value.doubleValue();
        }
        if (value.isTextual() && org.quarkword.core.runtime.PhpValues.isNumeric(value.textValue())) {
            return PhpValues.toDouble(value.textValue());
        }
        return Double.NaN;
    }

    /** The list's classes before the wrapper's: the grid ones, then the dates, author and link colour flags. */
    static String listClasses(ObjectNode attributes) {
        StringBuilder classes = new StringBuilder("wp-block-latest-posts__list");
        JsonNode layout = attributes.get("layout");
        JsonNode layoutType = layout != null && layout.isObject() ? layout.get("type") : null;
        boolean grid = layoutType != null && !layoutType.isNull()
                ? layoutType.isTextual() && layoutType.textValue().equals("grid")
                : text(attributes.get("postLayout"), "").equals("grid");
        if (grid) {
            classes.append(" is-grid");
            JsonNode columnCount = layout != null && layout.isObject() ? layout.get("columnCount") : null;
            JsonNode count = columnCount != null && !columnCount.isNull() ? columnCount : attributes.get("columns");
            if (PhpValues.truthy(count)) {
                classes.append(' ').append(SanitizeTitle.of("columns-" + PhpValues.phpString(count)));
                if (layout != null && layout.isObject() && PhpValues.truthy(layout.get("minimumColumnWidth"))) {
                    classes.append(" has-native-responsive-grid");
                }
            }
        }
        if (PhpValues.truthy(attributes.get("displayPostDate"))) {
            classes.append(" has-dates");
        }
        if (PhpValues.truthy(attributes.get("displayAuthor"))) {
            classes.append(" has-author");
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            classes.append(" has-link-color");
        }
        return classes.toString();
    }

    /** The featured image's {@code <div>} classes: the alignment's after the block's own. */
    private static String imageClasses(JsonNode align) {
        String classes = "wp-block-latest-posts__featured-image";
        return align != null && !align.isNull()
                ? classes + " align" + Kses.escAttr(PhpValues.phpString(align))
                : classes;
    }

    /** The featured image's {@code style}: the maximum width and height as PHP prints them, each when set. */
    private static String imageStyle(ObjectNode attributes) {
        StringBuilder style = new StringBuilder();
        JsonNode width = attributes.get("featuredImageSizeWidth");
        if (width != null && !width.isNull()) {
            style.append("max-width:").append(PhpValues.phpString(width)).append("px;");
        }
        JsonNode height = attributes.get("featuredImageSizeHeight");
        if (height != null && !height.isNull()) {
            style.append("max-height:").append(PhpValues.phpString(height)).append("px;");
        }
        return style.toString();
    }

    /** A text attribute, or {@code fallback} when it is not a text (the type's schema gives its default then). */
    private static String text(JsonNode value, String fallback) {
        return value != null && value.isTextual() ? value.textValue() : fallback;
    }
}
