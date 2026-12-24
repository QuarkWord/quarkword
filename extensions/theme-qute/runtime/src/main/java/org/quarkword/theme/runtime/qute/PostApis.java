package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.RawString;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.PostThumbnails;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.UserId;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRequest;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.PostClasses;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.theme.qute.AuthorApi;
import org.quarkword.theme.qute.PostApi;
import org.quarkword.theme.qute.PostsApi;
import org.quarkword.theme.qute.TermApi;

/**
 * The values of the Qute API's {@code posts} and {@code post} roots for a page of the current site, made per page and
 * never kept: the main query's posts, each printed by {@code {#loop}} as WordPress's {@code the_post()} sets it up,
 * and the post a singular page shows. Every member is read when a file prints it, for the page's viewer.
 */
@ApplicationScoped
public class PostApis {

    private static final Kses KSES = Kses.wordPress();

    /** The post data of the global post printed outside a loop: the main query's, not in the loop. */
    private static final LoopItem OUTSIDE = new LoopItem(true, false, false, 1);

    /** The size {@code the_post_thumbnail()} asks for. */
    static final String THUMBNAIL_SIZE = "post-thumbnail";

    @Inject
    RenderChains chains;

    @Inject
    BlockRenders renders;

    @Inject
    LinkBuilder links;

    @Inject
    PostThumbnails thumbnails;

    @Inject
    ThemeSupports theme;

    @Inject
    PostTypes types;

    @Inject
    Taxonomies taxonomies;

    @Inject
    Terms terms;

    @Inject
    Posts posts;

    @Inject
    SiteContext site;

    @Inject
    RenderMedia media;

    @Inject
    UserProfiles users;

    /** The {@code posts} root of {@code request}, a request of the current site. */
    public PagePosts posts(FrontRequest request) {
        Page page = new Page(request);
        PostPageCounts counts =
                new PostPageCounts(request.posts().found(), request.posts().maxPages());
        return new PagePosts(items(request).stream().map(page::post).toList(), counts, renders, new NoPost());
    }

    /**
     * The {@code post} root outside a loop: WordPress's global post at the moment a file prints it, read from
     * {@code posts} ({@link PagePosts#global()}).
     */
    public PostApi global(PagePosts posts) {
        return new GlobalPost(posts);
    }

    /**
     * {@code get_author_posts_url()} for no author (user 0, no nicename): the author base of the permalink structure,
     * {@code /author/}, or {@code ?author=0} with plain permalinks, as {@code esc_url} writes it.
     */
    private String noAuthorLink() {
        long none = Long.MAX_VALUE;
        String link = links.author(UserId.of(none));
        String plain = "?author=" + none;
        return KSES.escUrl(
                link.endsWith(plain) ? link.substring(0, link.length() - plain.length()) + "?author=0" : link);
    }

    /** The {@code post} root outside a loop: each member is the global post's at the moment it is printed. */
    private record GlobalPost(PagePosts posts) implements PostApi {

        @Override
        public RawString title() {
            return posts.global().title();
        }

        @Override
        public RawString titleAttribute() {
            return posts.global().titleAttribute();
        }

        @Override
        public RawString permalink() {
            return posts.global().permalink();
        }

        @Override
        public RawString content() {
            return posts.global().content();
        }

        @Override
        public RawString excerpt() {
            return posts.global().excerpt();
        }

        @Override
        public RawString classes() {
            return posts.global().classes();
        }

        @Override
        public RawString thumbnail() {
            return posts.global().thumbnail();
        }

        @Override
        public Long id() {
            return posts.global().id();
        }

        @Override
        public String type() {
            return posts.global().type();
        }

        @Override
        public String slug() {
            return posts.global().slug();
        }

        @Override
        public AuthorApi author() {
            return posts.global().author();
        }

        @Override
        public List<TermApi> terms(String taxonomy) {
            return posts.global().terms(taxonomy);
        }

        @Override
        public String toString() {
            return "";
        }
    }

    /** The post of a page without posts: WordPress's template tags print nothing without a global post. */
    private final class NoPost implements PostApi {
        private static final RawString NOTHING = new RawString("");

        @Override
        public RawString title() {
            return NOTHING;
        }

        @Override
        public RawString titleAttribute() {
            return NOTHING;
        }

        @Override
        public RawString permalink() {
            return NOTHING;
        }

        @Override
        public RawString content() {
            return NOTHING;
        }

        @Override
        public RawString excerpt() {
            return NOTHING;
        }

        @Override
        public RawString classes() {
            return NOTHING;
        }

        @Override
        public RawString thumbnail() {
            return NOTHING;
        }

        @Override
        public Long id() {
            return null;
        }

        @Override
        public String type() {
            return "";
        }

        @Override
        public String slug() {
            return "";
        }

        @Override
        public AuthorApi author() {
            return new PostAuthor("", noAuthorLink());
        }

        @Override
        public List<TermApi> terms(String taxonomy) {
            return List.of();
        }

        @Override
        public String toString() {
            return "";
        }
    }

    /**
     * The main query's posts as the loop sets them up: on a singular page the post it shows (the latest autosave's
     * title and content in a preview), else the posts of the list page.
     */
    private static List<PostSnapshot> items(FrontRequest request) {
        if (request.flags().singular() && request.shownPost().isPresent()) {
            return List.of(request.shownPost().get());
        }
        return request.posts().posts();
    }

    /** The found posts and list pages of the main query. */
    private record PostPageCounts(long found, long maxPages) {}

    /** What the posts of one page share: the request and the post classes' answers, read once for the page. */
    private final class Page {
        private final FrontRequest request;
        private PostClasses.Facts facts;

        Page(FrontRequest request) {
            this.request = request;
        }

        LoopPost post(PostSnapshot post) {
            return new LoopPost(post, this);
        }

        PostClasses.Facts facts() {
            if (facts == null) {
                facts = classFacts(request);
            }
            return facts;
        }
    }

    /** What the post classes read from the site, the theme and the request, the sticky posts read once per page. */
    private PostClasses.Facts classFacts(FrontRequest request) {
        FrontFlags flags = request.flags();
        Set<PostId> sticky = flags.home() && !flags.paged() ? new HashSet<>(posts.stickyPosts()) : Set.of();
        Optional<PostSnapshot> attachmentPage = flags.attachment() ? request.shownPost() : Optional.empty();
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

    /** The post's terms of a public taxonomy, as {@code get_the_terms} reads them; none when they cannot be read. */
    private List<TermSnapshot> publicTerms(PostId post, String taxonomy) {
        try {
            return terms.publicPostTerms(post, taxonomy);
        } catch (UnauthorizedException | ForbiddenException | IllegalArgumentException refused) {
            // a post or term refused (PostException, TermException), or a name that is no taxonomy
            return List.of();
        }
    }

    /**
     * The {@code posts} root of one page: the main query's posts and counts, and the loop's state. Not for use by more
     * than one thread.
     */
    public static final class PagePosts implements PostsApi {
        private final List<LoopPost> items;
        private final PostPageCounts counts;
        private final BlockRenders renders;
        private final PostApi none;
        private boolean running;
        private LoopPost last;

        private PagePosts(List<LoopPost> items, PostPageCounts counts, BlockRenders renders, PostApi none) {
            this.items = items;
            this.counts = counts;
            this.renders = renders;
            this.none = none;
        }

        /**
         * WordPress's global post now: the last item of the last loop that ran, else the first post (the post a
         * singular page shows, or the list's first), else, on a page without posts, a post whose members print what
         * the template tags print with no global post.
         */
        public PostApi global() {
            if (last != null) {
                return last;
            }
            return items.isEmpty() ? none : items.get(0);
        }

        @Override
        public boolean empty() {
            return items.isEmpty();
        }

        @Override
        public int size() {
            return items.size();
        }

        @Override
        public long found() {
            return counts.found();
        }

        @Override
        public long maxPages() {
            return counts.maxPages();
        }

        /** The posts the loop prints, in the main query's order. */
        public List<? extends PostApi> items() {
            return items;
        }

        /** Whether a loop over these posts is running: a loop inside it prints nothing. */
        public boolean running() {
            return running;
        }

        /**
         * Runs {@code work} once per post, in order, each as one item of the main query's loop (WordPress's
         * {@code the_post()}: the post is the global post and the post data, the scope is in the loop, the main query's
         * loop has started), with {@link #running()} true meanwhile; gives the results in order.
         */
        public <T> List<T> loop(Function<PostApi, T> work) {
            running = true;
            try {
                return items.stream()
                        .map(item -> {
                            // the_post(): the item stays the global post when the loop ends
                            last = item;
                            return renders.withLoopPost(
                                    item.post.renderPost(), LoopItem.mainLoop(), () -> work.apply(item));
                        })
                        .toList();
            } finally {
                running = false;
            }
        }

        /** Nothing a theme can read: the posts are printed through the loop and the members only. */
        @Override
        public String toString() {
            return "";
        }
    }

    /** The {@code post} root: one post of the page, each member read when it is printed. */
    final class LoopPost implements PostApi {
        private final PostSnapshot post;
        private final Page page;

        LoopPost(PostSnapshot post, Page page) {
            this.post = post;
            this.page = page;
        }

        @Override
        public RawString title() {
            return new RawString(chains.title(post));
        }

        @Override
        public RawString titleAttribute() {
            String title = chains.title(post);
            return new RawString(title.isEmpty() ? "" : Kses.escAttr(Kses.stripTags(title)));
        }

        @Override
        public RawString permalink() {
            return new RawString(KSES.escUrl(links.post(post)));
        }

        @Override
        public RawString content() {
            // the_content(): get_the_content() of the post data the item set up, through the content filters
            return new RawString(
                    item(() -> chains.contentFilters(chains.getTheContent().replace("]]>", "]]&gt;"))));
        }

        @Override
        public RawString excerpt() {
            return new RawString(chains.excerpt(post));
        }

        @Override
        public RawString classes() {
            List<String> classes =
                    PostClasses.classes(post, List.of(), taxonomy -> publicTerms(post.id(), taxonomy), page.facts());
            return new RawString(Kses.escAttr(String.join(" ", classes)));
        }

        @Override
        public RawString thumbnail() {
            return new RawString(item(() -> thumbnails.html(post.id(), THUMBNAIL_SIZE, Map.of())));
        }

        @Override
        public Long id() {
            return post.id().value();
        }

        @Override
        public String type() {
            return post.type();
        }

        @Override
        public String slug() {
            return post.slug();
        }

        @Override
        public AuthorApi author() {
            Optional<UserProfile> author = post.author().flatMap(users::find);
            return new PostAuthor(
                    author.map(UserProfile::displayName)
                            .map(Formatting::ent2ncr)
                            .map(Kses::escAttr)
                            .orElse(""),
                    author.map(UserProfile::id)
                            .map(id -> KSES.escUrl(links.author(id)))
                            .orElseGet(PostApis.this::noAuthorLink));
        }

        @Override
        public List<TermApi> terms(String taxonomy) {
            if (taxonomy == null) {
                return List.of();
            }
            return publicTerms(post.id(), taxonomy).stream()
                    .<TermApi>map(term -> new PostTerm(
                            Kses.escAttr(term.name()),
                            term.slug(),
                            KSES.escUrl(links.term(taxonomy, term.id(), term.slug()))))
                    .toList();
        }

        /**
         * {@code work} with the post set up as the main query sets it up: inside a running loop as its item, else
         * (the global post printed outside a loop) with the main query's page and flags but not in the loop, so its
         * images are counted as WordPress counts those printed before or after the loop.
         */
        private String item(Supplier<String> work) {
            return renders.withLoopPost(post.renderPost(), inTheLoop() ? LoopItem.mainLoop() : OUTSIDE, work);
        }

        private boolean inTheLoop() {
            try {
                return renders.scope().inTheLoop();
            } catch (IllegalStateException outsideARender) {
                return false;
            }
        }

        /** Nothing a theme can read: the post is printed through its members only. */
        @Override
        public String toString() {
            return "";
        }
    }

    /** A term of a post. */
    private record PostTerm(String escapedName, String slug, String escapedLink) implements TermApi {

        @Override
        public RawString name() {
            return new RawString(escapedName);
        }

        @Override
        public RawString link() {
            return new RawString(escapedLink);
        }

        @Override
        public String toString() {
            return "";
        }
    }

    /** The author of a post. */
    private record PostAuthor(String escapedName, String escapedLink) implements AuthorApi {

        @Override
        public RawString name() {
            return new RawString(escapedName);
        }

        @Override
        public RawString link() {
            return new RawString(escapedLink);
        }

        @Override
        public String toString() {
            return "";
        }
    }
}
