package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderChains.ContentState;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * {@code get_the_content}, {@code wp_link_pages}, {@code the_content} over a given text and the {@code the_title}
 * filters as the shared chains give them to renderers, on stored posts and a block theme, on both databases. The
 * page and more state follows {@code generate_postdata} for the request's main query, which a test view sets per
 * request. Expected values are the output of php runs of WordPress 7.1.3 on the same shapes (a block theme for the
 * password form), with the addresses and post ids of this application put in.
 */
class RenderChainsContentDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
                    RenderChainsContentDbTest.class, Queries.class, LoopProbe.class)
            .overrideConfigKey("quarkword.blocks-render.theme.block-theme", "true");

    /** Two content pages, as the block editor saves them. */
    static final String PAGED = "<!-- wp:paragraph -->\n<p>Page one.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->\n\n"
            + "<!-- wp:paragraph -->\n<p>Page two.</p>\n<!-- /wp:paragraph -->";

    @Inject
    RenderChains chains;

    @Inject
    RenderScope scope;

    @Inject
    BlockRenders renders;

    @Inject
    Pipeline pipeline;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    LinkBuilder links;

    @Inject
    Queries queries;

    /** The request's main query, as a test sets it for each request. */
    @Alternative
    @Priority(1)
    @RequestScoped
    public static class Queries implements MainQueryView {

        @Inject
        LinkBuilder links;

        private Optional<MainQuery> query = Optional.empty();

        /** Sets the main query of the current request. */
        public void set(MainQuery value) {
            query = Optional.of(value);
        }

        @Override
        public Optional<MainQuery> mainQuery() {
            return query;
        }

        @Override
        public String pagenumLink(long page) {
            return links.home() + "/?paged=" + page;
        }

        @Override
        public String loginUrl() {
            return links.siteUrl() + "/wp-login.php";
        }

        @Override
        public String logoutUrl(String redirect) {
            return loginUrl() + "?action=logout";
        }

        @Override
        public boolean passwordFormInvalid(PostId post) {
            return false;
        }
    }

    /** Writes the scope's current post and loop state where a text asks for them. */
    @ApplicationScoped
    public static class LoopProbe implements ContentFilter {

        @Inject
        RenderScope scope;

        @Override
        public String apply(String html, RenderContext ctx) {
            return html.replace("%STATE%", state(scope));
        }
    }

    /** The scope's current post id ({@code none} without one) and whether it is in the loop. */
    static String state(RenderScope scope) {
        return scope.currentPost().map(p -> Long.toString(p.id().value())).orElse("none") + "/" + scope.inTheLoop();
    }

    /** A front-end request whose visitor's cookie gives the password of {@code given} only (0 for none). */
    record Visitor(SiteId site, long given) implements RenderContext {
        @Override
        public boolean passwordGiven(PostId post) {
            return post.value() == given;
        }
    }

    private PostSnapshot create(PostChanges.Builder changes) throws Exception {
        return system.call(() -> posts.create(changes.build()));
    }

    private static PostChanges.Builder post(String title, String content) {
        return PostChanges.builder().type("post").status("publish").title(title).content(content);
    }

    /** A main query whose global post and only post is {@code post}. */
    private static MainQuery query(
            PostSnapshot post, Set<String> conditionals, boolean queried, int page, Map<String, Object> get) {
        return new MainQuery(
                List.of(post),
                1,
                queried ? 0 : 1,
                0,
                page,
                conditionals,
                queried ? Optional.of(new Queried.Post(post)) : Optional.empty(),
                Map.of(),
                Optional.of(post),
                "/",
                get);
    }

    private static MainQuery single(PostSnapshot post, int page) {
        return query(post, Set.of("is_single", "is_singular"), true, page, Map.of());
    }

    private static MainQuery home(PostSnapshot post, int page) {
        return query(post, Set.of("is_home"), false, page, Map.of());
    }

    @Test
    void contentStateOfTheQueriedSingularPost() throws Exception {
        PostSnapshot paged = create(post("Paged", PAGED));
        PostSnapshot other = create(post("Other", PAGED));
        PostSnapshot one = create(post("One", "single page"));
        assertThat(stateIn(single(paged, 2), paged)).isEqualTo(new ContentState(2, 2, true, true));
        // the same post as an item of a list that queries no object
        assertThat(stateIn(home(paged, 0), paged)).isEqualTo(new ContentState(1, 2, false, true));
        // a multipage post shown beyond its first page is shown in full, queried or not
        assertThat(stateIn(home(paged, 2), paged)).isEqualTo(new ContentState(2, 2, true, true));
        // the page is not clamped here; get_the_content and the page links do their own clamping
        assertThat(stateIn(single(paged, 9), paged)).isEqualTo(new ContentState(9, 2, true, true));
        assertThat(stateIn(single(one, 3), one)).isEqualTo(new ContentState(3, 1, true, false));
        assertThat(stateIn(query(paged, Set.of("is_page", "is_singular"), true, 0, Map.of()), paged))
                .isEqualTo(new ContentState(1, 2, true, true));
        // a post the main loop did not set up starts at its first page, not queried
        assertThat(stateIn(single(paged, 2), other)).isEqualTo(new ContentState(1, 2, false, true));
        // a REST render has no main query
        assertThat(inRequest(() -> chains.contentState(paged))).isEqualTo(new ContentState(1, 2, false, true));
    }

    /**
     * The main query's multipage post as an item of a secondary query on its own second page: without a post,
     * {@code get_the_content()} shows the item's first page with its more link, while the content and the excerpt
     * given the post take the main query's second page, wherever they are called.
     */
    @Test
    void excerptAndContentOfASecondaryItem() throws Exception {
        PostSnapshot paged = create(post("Paged", PAGED));
        String[] out = inRequest(() -> {
            queries.set(single(paged, 2));
            return renders.withLoopPost(paged.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> new String[] {
                chains.getTheContent(),
                chains.contentState().orElseThrow().toString(),
                chains.getTheContent(paged),
                chains.getExcerpt(paged, RenderChains.ExcerptOverrides.NONE)
            });
        });
        assertThat(out)
                .containsExactly(
                        "<!-- wp:paragraph -->\n<p>Page one.</p>\n<!-- /wp:paragraph -->\n\n",
                        new ContentState(1, 2, false, true).toString(),
                        "\n\n<!-- wp:paragraph -->\n<p>Page two.</p>\n<!-- /wp:paragraph -->",
                        "Page two.");
    }

    private ContentState stateIn(MainQuery query, PostSnapshot post) throws Exception {
        return inRequest(() -> {
            queries.set(query);
            return chains.contentState(post);
        });
    }

    /**
     * A generated excerpt starts from {@code get_the_content('')} with the main query setting the post up, whether the
     * main query lists the post or not: the whole content on the post's own page, the page the request shows, and
     * otherwise (a list, or no main query) the teaser of the first page.
     */
    @Test
    void getExcerptGeneratesFromTheContentTheMainQueryShows() throws Exception {
        PostSnapshot more = create(post(
                "More",
                "<!-- wp:paragraph -->\n<p>Teaser text.</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:more -->\n<!--more-->\n"
                        + "<!-- /wp:more -->\n\n<!-- wp:paragraph -->\n<p>Rest text.</p>\n<!-- /wp:paragraph -->"));
        PostSnapshot paged = create(post("Paged", PAGED));
        PostSnapshot other =
                create(post("Other", PAGED.replace("Page one.", "Other one.").replace("Page two.", "Other two.")));
        assertThat(excerptIn(Optional.of(single(more, 0)), more)).isEqualTo("Teaser text. Rest text.");
        // another post with a more tag on a post's own page is not the queried object: its teaser
        assertThat(excerptIn(Optional.of(single(paged, 0)), more)).isEqualTo("Teaser text.");
        // a post the main query does not list takes the main query's page all the same
        assertThat(excerptIn(Optional.of(single(paged, 2)), other)).isEqualTo("Other two.");
        assertThat(excerptIn(Optional.of(home(paged, 2)), other)).isEqualTo("Other two.");
        assertThat(excerptIn(Optional.of(single(paged, 1)), other)).isEqualTo("Other one.");
        assertThat(excerptIn(Optional.of(home(more, 0)), more)).isEqualTo("Teaser text.");
        assertThat(excerptIn(Optional.empty(), more)).isEqualTo("Teaser text.");
        assertThat(excerptIn(Optional.of(single(paged, 2)), paged)).isEqualTo("Page two.");
        assertThat(excerptIn(Optional.of(home(paged, 2)), paged)).isEqualTo("Page two.");
        assertThat(excerptIn(Optional.of(single(paged, 9)), paged)).isEqualTo("Page two.");
        assertThat(excerptIn(Optional.of(single(paged, 0)), paged)).isEqualTo("Page one.");
        assertThat(excerptIn(Optional.empty(), paged)).isEqualTo("Page one.");
    }

    private String excerptIn(Optional<MainQuery> query, PostSnapshot post) throws Exception {
        return inRequest(() -> {
            query.ifPresent(queries::set);
            return chains.getExcerpt(post, RenderChains.ExcerptOverrides.NONE);
        });
    }

    @Test
    void getTheContentPasswordFormUnderABlockTheme() throws Exception {
        PostSnapshot locked = create(post("Locked", "A<!--more-->B").password("s3"));
        long id = locked.id().value();
        String[] out = inRequest(() -> {
            queries.set(single(locked, 0));
            String form = chains.getTheContent(locked);
            return new String[] {form, String.join(",", scope.assets().styles())};
        });
        assertThat(out[0])
                .isEqualTo("<form action=\"" + link(() -> links.siteUrl()) + "/wp-login.php?action=postpass\""
                        + " class=\"post-password-form\" method=\"post\"><input type=\"hidden\" name=\"redirect_to\""
                        + " value=\"" + permalink(locked) + "\" />\n\t<p>This content is password-protected. To view"
                        + " it, please enter the password below.</p>\n\t<p><label for=\"pwbox-" + id + "\">Password:"
                        + " <input name=\"post_password\" id=\"pwbox-" + id
                        + "\" type=\"password\" spellcheck=\"false\""
                        + " required size=\"20\" /></label> <span class=\"wp-block-button\"><input type=\"submit\""
                        + " name=\"Submit\" class=\"wp-block-button__link wp-element-button\" value=\"Enter\" />"
                        + "</span></p></form>\n\t");
        assertThat(out[1]).isEqualTo("wp-block-button");
        // with the password given: the full view, and no form, so no stylesheet
        String[] unlocked = inRequest(() -> {
            pipeline.doBlocks("", new Visitor(locked.site(), id));
            queries.set(single(locked, 0));
            return new String[] {
                chains.getTheContent(locked), String.join(",", scope.assets().styles())
            };
        });
        assertThat(unlocked).containsExactly("A<span id=\"more-" + id + "\"></span>B", "");
    }

    @Test
    void getTheContentShowsThePageAndTheMoreLink() throws Exception {
        PostSnapshot paged = create(post("Paged", PAGED));
        String second = inRequest(() -> {
            queries.set(single(paged, 2));
            return chains.getTheContent(paged);
        });
        assertThat(second).isEqualTo("\n\n<!-- wp:paragraph -->\n<p>Page two.</p>\n<!-- /wp:paragraph -->");

        PostSnapshot locked = create(post("Locked \"x\"", "A<!--more-->B").password("s3"));
        PostSnapshot mine = create(post("Mine", "A<!--more-->B").status("private"));
        PostSnapshot marked = create(post("A <b>\"x\"</b> & y's", "A<!--more-->B"));
        // the title save filter stores the ampersand as a reference, as WordPress's does
        assertThat(marked.title()).isEqualTo("A <b>\"x\"</b> &amp; y's");
        PostSnapshot spaces = create(post("  ", "A<!--more-->B"));
        PostSnapshot zero = create(post("0", "A<!--more-->B"));
        String[] teasers = inRequest(() -> {
            pipeline.doBlocks("", new Visitor(locked.site(), locked.id().value()));
            queries.set(home(locked, 0));
            return new String[] {
                chains.getTheContent(locked),
                chains.getTheContent(mine),
                chains.getTheContent(marked),
                chains.getTheContent(spaces),
                chains.getTheContent(zero)
            };
        });
        assertThat(teasers)
                .containsExactly(
                        teaser(locked, "Protected: Locked &#8220;x&#8221;"),
                        teaser(mine, "Private: Mine"),
                        teaser(marked, "A &#8220;x&#8221; &amp; y&#8217;s"),
                        teaser(spaces, ""),
                        teaser(zero, "0"));
    }

    /** {@code A} and WordPress's default more link, its label {@code Continue reading {label}}. */
    private String teaser(PostSnapshot post, String label) throws Exception {
        return "A <a href=\"" + permalink(post) + "#more-" + post.id().value() + "\" class=\"more-link\">"
                + "<span aria-label=\"Continue reading " + label + "\">(more&hellip;)</span></a>";
    }

    @Test
    void linkPagesOnPageOneAndTwo() throws Exception {
        PostSnapshot paged = create(post("Paged", PAGED));
        PostSnapshot three = create(post("Three", "a<!--nextpage-->b<!--nextpage-->c"));
        PostSnapshot one = create(post("One", "single page"));
        String first = permalink(paged);
        String secondLink = page(paged, 2);
        assertThat(linksIn(single(paged, 0), paged))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + current(1) + " " + link(secondLink, 2) + "</p>");
        assertThat(linksIn(single(paged, 2), paged))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + link(first, 1) + " " + current(2) + "</p>");
        // a list item on its first page, not shown in full: every page is a link
        assertThat(linksIn(home(paged, 0), paged))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + link(first, 1) + " " + link(secondLink, 2) + "</p>");
        // beyond the last page: no current page
        assertThat(linksIn(single(paged, 9), paged))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + link(first, 1) + " " + link(secondLink, 2) + "</p>");
        assertThat(linksIn(single(three, 2), three))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + link(permalink(three), 1) + " " + current(2) + " "
                        + link(page(three, 3), 3) + "</p>");
        assertThat(linksIn(single(one, 0), one)).isEmpty();
    }

    @Test
    void linkPagesInAPreviewKeepThePreview() throws Exception {
        PostSnapshot paged = create(post("Paged", PAGED));
        PostSnapshot draft = create(post("Draft", PAGED).status("draft"));
        long id = paged.id().value();
        Set<String> preview = Set.of("is_single", "is_singular", "is_preview");
        Map<String, Object> get = new LinkedHashMap<>();
        get.put("p", Long.toString(id));
        get.put("preview_id", Long.toString(id));
        // slashed, as the request's parameters are
        get.put("preview_nonce", "ab\\'c");
        assertThat(linksIn(query(paged, preview, true, 0, get), paged))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + current(1) + " "
                        + link(
                                page(paged, 2) + "&#038;preview_id=" + id + "&#038;preview_nonce=ab&#039;c"
                                        + "&#038;preview=true",
                                2)
                        + "</p>");
        // a draft takes no preview pair
        assertThat(linksIn(query(draft, preview, true, 0, get), draft))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + current(1) + " "
                        + link(page(draft, 2) + "&#038;preview=true", 2) + "</p>");
        // without the nonce, no pair
        Map<String, Object> idOnly = Map.of("preview_id", Long.toString(id));
        assertThat(linksIn(query(paged, preview, true, 0, idOnly), paged))
                .isEqualTo("<p class=\"post-nav-links\">Pages: " + current(1) + " "
                        + link(page(paged, 2) + "&#038;preview=true", 2) + "</p>");
        // an array parameter is passed on as an array
        Map<String, Object> array = new LinkedHashMap<>();
        array.put("preview_id", Map.of("x", "1"));
        array.put("preview_nonce", "n");
        assertThat(linksIn(query(paged, preview, true, 2, array), paged))
                .isEqualTo("<p class=\"post-nav-links\">Pages: "
                        + link(permalink(paged) + "&#038;preview_id%5Bx%5D=1&#038;preview_nonce=n&#038;preview=true", 1)
                        + " " + current(2) + "</p>");
    }

    /** The escaped plain link to page {@code n} of {@code post}. */
    private String page(PostSnapshot post, int n) throws Exception {
        return permalink(post) + "&#038;page=" + n;
    }

    /** The permalink of {@code post}, read in a request (the addresses are the current site's). */
    private String permalink(PostSnapshot post) throws Exception {
        return link(() -> links.post(post));
    }

    /** {@code address} read in a request. */
    private static String link(Callable<String> address) throws Exception {
        return inRequest(address);
    }

    private static String link(String href, int n) {
        return "<a href=\"" + href + "\" class=\"post-page-numbers\">" + n + "</a>";
    }

    private static String current(int n) {
        return "<span class=\"post-page-numbers current\" aria-current=\"page\">" + n + "</span>";
    }

    private String linksIn(MainQuery query, PostSnapshot post) throws Exception {
        return inRequest(() -> {
            queries.set(query);
            return chains.linkPages(post);
        });
    }

    @Test
    void contentFiltersPushNoPost() throws Exception {
        PostSnapshot item = create(post("Item", "x"));
        String[] out = inRequest(() -> {
            String outside = state(scope) + "|" + chains.contentFilters("%STATE%");
            String inside = renders.withLoopPost(
                    item.renderPost(), () -> state(scope) + "|" + chains.contentFilters("%STATE%"));
            return new String[] {outside, inside, chains.contentFilters("a ]]> b")};
        });
        long id = item.id().value();
        assertThat(out[0]).isEqualTo("none/false|<p>none/false</p>\n");
        assertThat(out[1]).isEqualTo(id + "/true|<p>" + id + "/true</p>\n");
        // nothing is replaced after the filters
        assertThat(out[2]).isEqualTo("<p>a ]]> b</p>\n");
    }

    @Test
    void filterTitleHasNoPrefix() throws Exception {
        PostSnapshot locked = create(post("Locked", "x").password("s3"));
        String[] out = inRequest(() -> new String[] {
            chains.filterTitle("Locked", locked), chains.title(locked), chains.filterTitle(" it's ", locked)
        });
        assertThat(out).containsExactly("Locked", "Protected: Locked", "it&#8217;s");
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.call());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
