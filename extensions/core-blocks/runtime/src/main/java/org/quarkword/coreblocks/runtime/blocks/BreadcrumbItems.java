package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.wpformatting.Excerpts;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermQuery;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The items of a {@code core/breadcrumbs} trail, as WordPress's block lists them for the request's main query, before
 * the block drops its last item for {@code showCurrentItem}.
 *
 * <ul>
 *   <li>On the front page without {@code showOnHomePage}: no trail at all.
 *   <li>{@code Home}, when {@code showHomeItem} is set: linked to the home address off the front page and on a static
 *       front page's later content pages, else linked to the listing's first page ({@code get_pagenum_link(1)}) past
 *       its first page, else plain.
 *   <li>Then, by the first condition that holds:
 *       <ul>
 *         <li>the posts listing: the posts page's title, when a posts page is set, then {@code Page n} past the first
 *             page;
 *         <li>a static front page: {@code Page n} for a later content page;
 *         <li>a search: {@code Search results for: "\u2026"} with the attribute-escaped query cut to ten words, then
 *             {@code Page n};
 *         <li>a request that found nothing: {@code Page not found};
 *         <li>an archive: a date's year, month and day (from {@code year}, {@code monthnum} and {@code day}, or from
 *             {@code m}), a term with its ancestors, a post type's {@code archives} label or an author's display name,
 *             then {@code Page n};
 *         <li>otherwise the post the context's {@code postId} names (nothing without {@code postId} and
 *             {@code postType}, or for a post the viewer may not read), as {@link #singular} lists it.
 *       </ul>
 * </ul>
 *
 * The deepest item of a paged listing is linked to the listing's first page. Titles of posts are the {@code the_title}
 * texts with their {@code Protected: } or {@code Private: } prefix, {@code (no title)} when that is empty. Nothing is
 * listed of a post the viewer may not read: an ancestor, a post an attachment belongs to, or a posts page of that kind
 * is left out, where WordPress lists it with its title and link.
 *
 * <p>Ancestors are read once each, nearest first, by {@link Posts#ancestors} and {@link Terms#ancestors}, which stop
 * at a post or term already met, so a loop in stored parents ends. Public like the core renderers that inject it; it
 * is not an API.
 */
@ApplicationScoped
public class BreadcrumbItems {

    /**
     * One item: its label, an HTML fragment that goes through {@code wp_kses_post} when {@code html} is set and is
     * escaped otherwise, and the address it links to, if any.
     */
    public record Item(String label, Optional<String> url, boolean html) {

        public Item {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(url, "url");
        }

        static Item plain(String label) {
            return new Item(label, Optional.empty(), false);
        }

        static Item linked(String label, String url) {
            return new Item(label, Optional.of(url), false);
        }
    }

    /** The words of a search query the label keeps. */
    static final int SEARCH_WORDS = 10;

    private final BlockRenders renders;
    private final RenderChains chains;
    private final MainQueryView view;
    private final LinkBuilder links;
    private final Posts posts;
    private final PostTypes types;
    private final Taxonomies taxonomies;
    private final Terms terms;
    private final UserProfiles profiles;
    private final SiteContext site;

    @Inject
    public BreadcrumbItems(
            BlockRenders renders,
            RenderChains chains,
            MainQueryView view,
            LinkBuilder links,
            Posts posts,
            PostTypes types,
            Taxonomies taxonomies,
            Terms terms,
            UserProfiles profiles,
            SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.view = Objects.requireNonNull(view, "view");
        this.links = Objects.requireNonNull(links, "links");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.types = Objects.requireNonNull(types, "types");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.profiles = Objects.requireNonNull(profiles, "profiles");
        this.site = Objects.requireNonNull(site, "site");
    }

    /**
     * The trail for a block with these attributes and context; empty when there is none (the front page without
     * {@code showOnHomePage}, or a singular trail without a post).
     */
    public List<Item> items(BlockRenderContext context) {
        Objects.requireNonNull(context, "context");
        ObjectNode attributes = context.attributes();
        RenderScope scope = renders.scope();
        Optional<MainQuery> query = scope.mainQuery();
        boolean front = is(query, "is_front_page");
        if (front && !flag(attributes.get("showOnHomePage"), false)) {
            return List.of();
        }
        boolean home = is(query, "is_home");
        long paged = query.map(MainQuery::paged).orElse(0L);
        int page = query.map(MainQuery::page).orElse(0);
        List<Item> items = new ArrayList<>();
        if (flag(attributes.get("showHomeItem"), true)) {
            if (!front || (!home && page > 1)) {
                items.add(Item.linked("Home", links.home() + "/"));
            } else {
                items.add(paged > 1 ? Item.linked("Home", view.pagenumLink(1)) : Item.plain("Home"));
            }
        }
        if (home) {
            long postsPage = site.options().number("page_for_posts", 0);
            if (postsPage > 0) {
                scope.post(PostId.of(postsPage)).ifPresent(found -> items.add(deepest(title(found), paged)));
            }
            pageItem(items, paged);
        } else if (front) {
            pageItem(items, page);
        } else if (is(query, "is_search")) {
            String search = query.get().queryVar("s").orElse("");
            String label = "Search results for: \"" + Excerpts.trimWords(Kses.escAttr(search), SEARCH_WORDS) + "\"";
            items.add(deepest(label, paged));
            pageItem(items, paged);
        } else if (is(query, "is_404")) {
            items.add(Item.plain("Page not found"));
        } else if (is(query, "is_archive")) {
            archive(items, query.get(), paged);
            pageItem(items, paged);
        } else {
            if (!singular(items, context, scope, page, query)) {
                return List.of();
            }
        }
        return items;
    }

    /** The archive's items: a date, a term, a post type or an author. */
    private void archive(List<Item> items, MainQuery query, long paged) {
        if (query.is("is_date")) {
            date(items, query, paged);
            return;
        }
        Optional<Queried> queried = query.queried();
        if ((query.is("is_category") || query.is("is_tag") || query.is("is_tax"))
                && queried.orElse(null) instanceof Queried.Term term) {
            Optional<TermSnapshot> found = term(term.term(), term.taxonomy());
            if (found.isPresent()) {
                termAncestors(items, found.get());
                items.add(deepest(found.get().name(), paged));
            }
            return;
        }
        if (query.is("is_post_type_archive") && queried.orElse(null) instanceof Queried.PostType type) {
            types.find(type.postType())
                    .map(BreadcrumbItems::archivesLabel)
                    .ifPresent(label -> items.add(deepest(label, paged)));
            return;
        }
        if (query.is("is_author") && queried.orElse(null) instanceof Queried.Author author) {
            items.add(deepest(
                    profiles.find(author.user()).map(UserProfile::displayName).orElse(""), paged));
        }
    }

    /**
     * A date archive's year, month and day: the query's {@code year}, {@code monthnum} and {@code day}, or, without a
     * year, the first four, the next two and the two after those digits of {@code m}. A part is linked to its own
     * archive when a deeper part follows.
     */
    private void date(List<Item> items, MainQuery query, long paged) {
        int year = number(query.queryVar("year").orElse(""));
        int month = number(query.queryVar("monthnum").orElse(""));
        int day = number(query.queryVar("day").orElse(""));
        if (year == 0) {
            String m = query.queryVar("m").orElse("");
            year = number(part(m, 0, 4));
            month = number(part(m, 4, 6));
            day = number(part(m, 6, 8));
        }
        if (year == 0) {
            return;
        }
        String yearLabel = Integer.toString(year);
        if (month == 0) {
            items.add(deepest(yearLabel, paged));
            return;
        }
        items.add(Item.linked(yearLabel, links.date(year, OptionalInt.empty(), OptionalInt.empty())));
        String monthLabel = DateLocale.enUs().month(Math.floorMod(month - 1, 12) + 1);
        if (day == 0) {
            items.add(deepest(monthLabel, paged));
            return;
        }
        items.add(Item.linked(monthLabel, links.date(year, OptionalInt.of(month), OptionalInt.empty())));
        items.add(deepest(Integer.toString(day), paged));
    }

    /**
     * The trail of a post: the post the context's {@code postId} names, or, for a post of a type without hierarchy that
     * has a parent (an attachment), its parent's type archive, ancestors or terms; then the post's title. False when
     * there is no trail: no {@code postId} or {@code postType} in the context, or a post the viewer may not read.
     */
    private boolean singular(
            List<Item> items, BlockRenderContext context, RenderScope scope, int page, Optional<MainQuery> query) {
        JsonNode type = context.blockContext().get("postType");
        if (!PostReads.hasContextPostId(context) || type == null || type.isNull()) {
            return false;
        }
        Optional<PostSnapshot> post = PostReads.contextPost(context, scope);
        if (post.isEmpty()) {
            return false;
        }
        Optional<PostSnapshot> trail = post;
        if (!types.hierarchical(post.get().type()) && post.get().parent().isPresent()) {
            // the trail of the post it belongs to; nothing of a parent the viewer may not read
            trail = scope.post(post.get().parent().get());
        }
        if (trail.isPresent()) {
            trailOf(items, trail.get(), scope, context.attributes());
        }
        String title = title(post.get());
        int cpage = number(query.flatMap(q -> q.queryVar("cpage")).orElse(""));
        if (page > 1) {
            items.add(new Item(title, Optional.of(links.post(post.get())), true));
            items.add(Item.plain("Page " + PostTimeToReadRenderer.thousands(page)));
        } else if (cpage > 1) {
            items.add(new Item(title, Optional.of(links.post(post.get())), true));
            items.add(Item.plain("Comments Page " + PostTimeToReadRenderer.thousands(cpage)));
        } else {
            items.add(new Item(title, Optional.empty(), true));
        }
        return true;
    }

    /** The type archive of {@code post}, then its ancestors or its terms. */
    private void trailOf(List<Item> items, PostSnapshot post, RenderScope scope, ObjectNode attributes) {
        String type = post.type();
        archiveItem(type, scope).ifPresent(items::add);
        boolean hierarchical = types.hierarchical(type);
        // a post of a type without hierarchy lists its ancestors when it has a parent itself
        boolean useTerms = (!hierarchical && post.parent().isEmpty())
                || (!taxonomies.forType(type).isEmpty() && flag(attributes.get("prefersTaxonomy"), false));
        if (useTerms) {
            postTerms(items, post);
        } else {
            ancestors(items, post, scope);
        }
    }

    /**
     * The post type's archive, when it has one other than the home page: for {@code post}, the posts page with its
     * title (left out when the viewer may not read it), else the type's {@code archives} label.
     */
    private Optional<Item> archiveItem(String type, RenderScope scope) {
        Optional<String> link = links.postTypeArchive(type);
        if (link.isEmpty() || untrailed(link.get()).equals(untrailed(links.home()))) {
            return Optional.empty();
        }
        long postsPage = type.equals("post") ? site.options().number("page_for_posts", 0) : 0;
        if (postsPage > 0) {
            return scope.post(PostId.of(postsPage)).map(found -> Item.linked(title(found), link.get()));
        }
        return types.find(type).map(definition -> Item.linked(archivesLabel(definition), link.get()));
    }

    /**
     * The ancestors of {@code post}, farthest first, each linked with its title; those the viewer may not read left
     * out.
     */
    private void ancestors(List<Item> items, PostSnapshot post, RenderScope scope) {
        List<PostId> found;
        try {
            found = new ArrayList<>(posts.ancestors(post.id()));
        } catch (PostException | UnauthorizedException | ForbiddenException refused) {
            return;
        }
        Collections.reverse(found);
        for (PostId id : found) {
            scope.post(id)
                    .ifPresent(
                            ancestor -> items.add(new Item(title(ancestor), Optional.of(links.post(ancestor)), true)));
        }
    }

    /**
     * The first term, by name, of the first of the type's taxonomies (in registration order) that is publicly
     * queryable and shown in REST and holds a term of the post: its ancestors, then itself, each linked.
     */
    private void postTerms(List<Item> items, PostSnapshot post) {
        for (TaxonomyDefinition taxonomy : taxonomies.forType(post.type())) {
            if (!taxonomy.publiclyQueryable() || !taxonomy.showInRest()) {
                continue;
            }
            List<TermSnapshot> found;
            try {
                found = terms.postTerms(post.id(), taxonomy.key());
            } catch (UnauthorizedException | ForbiddenException | PostException | TermException refused) {
                continue;
            }
            if (!found.isEmpty()) {
                TermSnapshot term = found.get(0);
                termAncestors(items, term);
                items.add(Item.linked(term.name(), links.term(term.taxonomy(), term.id(), term.slug())));
                return;
            }
        }
    }

    /** The term's ancestors, farthest first, each linked with its name. */
    private void termAncestors(List<Item> items, TermSnapshot term) {
        List<TermId> found;
        Map<TermId, TermSnapshot> read = new HashMap<>();
        try {
            found = new ArrayList<>(terms.ancestors(term.id(), term.taxonomy()));
            if (found.isEmpty()) {
                return;
            }
            // all of them in one read, whatever their counts
            for (TermSnapshot ancestor : terms.query(TermQuery.builder()
                    .taxonomies(term.taxonomy())
                    .all(true)
                    .include(found.toArray(TermId[]::new))
                    .build())) {
                read.put(ancestor.id(), ancestor);
            }
        } catch (UnauthorizedException | ForbiddenException | TermException refused) {
            return;
        }
        Collections.reverse(found);
        for (TermId id : found) {
            TermSnapshot ancestor = read.get(id);
            if (ancestor != null) {
                items.add(
                        Item.linked(ancestor.name(), links.term(ancestor.taxonomy(), ancestor.id(), ancestor.slug())));
            }
        }
    }

    private Optional<TermSnapshot> term(TermId id, String taxonomy) {
        try {
            return terms.find(id, taxonomy);
        } catch (UnauthorizedException | ForbiddenException | TermException refused) {
            return Optional.empty();
        }
    }

    /** The title of {@code post} as the trail writes it: prefixed and filtered, {@code (no title)} when empty. */
    private String title(PostSnapshot post) {
        String title = chains.title(post);
        return title.isEmpty() ? "(no title)" : title;
    }

    /** The deepest item of a listing: plain, or linked to the listing's first page past that page. */
    private Item deepest(String label, long paged) {
        return paged > 1 ? Item.linked(label, view.pagenumLink(1)) : Item.plain(label);
    }

    private static void pageItem(List<Item> items, long page) {
        if (page > 1) {
            items.add(Item.plain("Page " + PostTimeToReadRenderer.thousands(page)));
        }
    }

    private static String archivesLabel(PostTypeDefinition definition) {
        return definition.labels().getOrDefault("archives", "");
    }

    private static boolean is(Optional<MainQuery> query, String conditional) {
        return query.isPresent() && query.get().is(conditional);
    }

    /** A boolean attribute as PHP reads it, {@code fallback} when it is not set. */
    private static boolean flag(JsonNode value, boolean fallback) {
        return value == null || value.isNull() ? fallback : PhpValues.truthy(value);
    }

    /** {@code text} without its trailing slashes. */
    private static String untrailed(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '/' || text.charAt(end - 1) == '\\')) {
            end--;
        }
        return text.substring(0, end);
    }

    /** The characters {@code from} to {@code to} of {@code text}, as far as it reaches. */
    private static String part(String text, int from, int to) {
        return text.length() <= from ? "" : text.substring(from, Math.min(to, text.length()));
    }

    /**
     * A query variable as PHP's {@code (int)} reads its leading ASCII digits, at most {@link Integer#MAX_VALUE}; 0 for
     * text that does not start with a digit.
     */
    static int number(String text) {
        long value = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                break;
            }
            value = Math.min(Integer.MAX_VALUE, value * 10 + (c - '0'));
        }
        return (int) value;
    }
}
