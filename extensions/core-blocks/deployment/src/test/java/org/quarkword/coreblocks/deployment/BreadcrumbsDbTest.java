package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostType;
import org.quarkword.posts.Posts;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * {@code core/breadcrumbs} on both databases, with the values WordPress 7.1.3 gives for the same request, posts and
 * attributes (ids and links are this test's own, on plain permalinks): the trail of a post, a page, the front page,
 * the posts page, a search, a request that found nothing and each kind of archive, as the viewer may read them.
 */
class BreadcrumbsDbTest {

    /** A post type with an archive, labelled with markup. */
    @PostType(
            key = "book",
            name = "Book <i>Archives</i>",
            publicly = true,
            hasArchive = true,
            archiveSlug = "books",
            restBase = "book")
    static class Book {}

    /** A hierarchical taxonomy of books, public and in REST. */
    @Taxonomy(key = "genre", objectTypes = "book", name = "genre", hierarchical = true, restBase = "genre")
    static class Genre {}

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            BreadcrumbsDbTest.class,
            Book.class,
            Genre.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final String B = "<!-- wp:breadcrumbs /-->";

    private static final String OPEN =
            "<nav style=\"--separator: &quot;/&quot;\" class=\"wp-block-breadcrumbs\" aria-label=\"Breadcrumbs\"><ol>";

    private static final String CLOSE = "</ol></nav>";

    private static final String MAIN_TITLE = "Hello &#8220;World&#8221; &#8212; it&#8217;s <em>here</em>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    Posts posts;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    String home;

    UserProfile bob;

    TermSnapshot news;

    TermSnapshot local;

    TermSnapshot other;

    PostSnapshot main;

    PostSnapshot grand;

    PostSnapshot parent;

    PostSnapshot child;

    @BeforeEach
    void setUp() throws Exception {
        home = CoreRenders.inRequest(scope -> links.home()).html();
        bob = fixtures.user("Bob <b>Writer</b> & \"Co\"", Optional.of("bob@example.test"));
        fixtures.member(PostFixtures.MAIN, bob.id(), "author");
        news = fixtures.category("News & Views", 0);
        local = fixtures.category("Local", news.id().value());
        other = fixtures.category("Other", 0);
        main = post("Hello \"World\" -- it's <em>here</em>", "2021-03-04T05:06:07Z");
        fixtures.terms(main, "category", local.id(), news.id());
        grand = fixtures.create(PostFixtures.page("Grand & Co", "<p>g</p>").author(bob.id()));
        parent = fixtures.create(
                PostFixtures.page("", "<p>p</p>").author(bob.id()).parent(grand.id()));
        child = fixtures.create(PostFixtures.page("Child <em>page</em>", "<p>c</p>")
                .author(bob.id())
                .parent(parent.id()));
    }

    @AfterEach
    void cleanUp() throws Exception {
        option("show_on_front", TextNode.valueOf("posts"));
        option("page_on_front", IntNode.valueOf(0));
        option("page_for_posts", IntNode.valueOf(0));
        fixtures.cleanUp();
    }

    private PostSnapshot post(String title, String date) throws Exception {
        return fixtures.create(
                PostFixtures.post(title, "<p>Body.</p>").author(bob.id()).dateGmt(Instant.parse(date)));
    }

    @Test
    void singlePostCategoryTrail() {
        // the first category by name (Local) after its ancestor, then the title
        assertThat(single(main, B))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current(MAIN_TITLE)
                        + CLOSE);
    }

    @Test
    void optionsHostileSeparator() {
        // a flat type ignores the preference; the separator's declaration is dropped, leaving an empty style
        assertThat(single(
                        main,
                        "<!-- wp:breadcrumbs {\"prefersTaxonomy\":true,\"separator\":\"\\\\\\\"><script>x</script>\","
                                + "\"showHomeItem\":false} /-->"))
                .isEqualTo("<nav style=\"\" class=\"wp-block-breadcrumbs\" aria-label=\"Breadcrumbs\"><ol>"
                        + a(cat(news), "News &amp; Views") + a(cat(local), "Local") + current(MAIN_TITLE) + CLOSE);
    }

    @Test
    void noCurrentItem() {
        assertThat(single(main, "<!-- wp:breadcrumbs {\"showCurrentItem\":false} /-->"))
                .isEqualTo(OPEN + home() + a(cat(news), "News &amp; Views") + a(cat(local), "Local") + CLOSE);
        // 0 and "0" read as false, the text "false" as true
        assertThat(single(main, "<!-- wp:breadcrumbs {\"showCurrentItem\":0} /-->"))
                .isEqualTo(OPEN + home() + a(cat(news), "News &amp; Views") + a(cat(local), "Local") + CLOSE);
        assertThat(single(main, "<!-- wp:breadcrumbs {\"showHomeItem\":\"0\"} /-->"))
                .isEqualTo(
                        OPEN + a(cat(news), "News &amp; Views") + a(cat(local), "Local") + current(MAIN_TITLE) + CLOSE);
        assertThat(single(main, "<!-- wp:breadcrumbs {\"showHomeItem\":\"false\"} /-->"))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current(MAIN_TITLE)
                        + CLOSE);
    }

    /**
     * The pages' titles are stored as an author's save stores them, an ampersand as {@code &amp;}, which texturizing
     * keeps (WordPress writes {@code &#038;} for a title stored with a bare ampersand).
     */
    @Test
    void pageAncestorsNoTitle() {
        String trail = OPEN
                + home()
                + a(pageUrl(grand), "Grand &amp; Co")
                + a(pageUrl(parent), "(no title)")
                + current("Child <em>page</em>")
                + CLOSE;
        assertThat(single(child, B)).isEqualTo(trail);
        // a page has no taxonomy, so the preference changes nothing
        assertThat(single(child, "<!-- wp:breadcrumbs {\"prefersTaxonomy\":true} /-->"))
                .isEqualTo(trail);
        assertThat(single(child, "<!-- wp:breadcrumbs {\"showHomeItem\":false,\"showCurrentItem\":false} /-->"))
                .isEqualTo(OPEN + a(pageUrl(grand), "Grand &amp; Co") + a(pageUrl(parent), "(no title)") + CLOSE);
    }

    @Test
    void pagedSingularAndCommentsPage() {
        MainQuery paged = new MainQuery(
                List.of(main),
                1,
                0,
                0,
                2,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(main)),
                Map.of(),
                Optional.of(main),
                "/",
                Map.of());
        assertThat(render(Optional.of(paged), "/", Optional.of(main), B, Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + a(postUrl(main), MAIN_TITLE)
                        + current("Page 2")
                        + CLOSE);
        MainQuery comments = new MainQuery(
                List.of(main),
                1,
                0,
                0,
                0,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(main)),
                Map.of("cpage", "2"),
                Optional.of(main),
                "/",
                Map.of());
        assertThat(render(Optional.of(comments), "/", Optional.of(main), B, Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + a(postUrl(main), MAIN_TITLE)
                        + current("Comments Page 2")
                        + CLOSE);
    }

    /** A singular main query for {@code post} at content page {@code page} with the query variables {@code vars}. */
    private static MainQuery singularAt(PostSnapshot post, int page, Map<String, String> vars) {
        return new MainQuery(
                List.of(post),
                1,
                0,
                0,
                page,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(post)),
                vars,
                Optional.of(post),
                "/",
                Map.of());
    }

    @Test
    void contentPageNumberHasThousandsSeparators() {
        assertThat(render(Optional.of(singularAt(main, 1234, Map.of())), "/", Optional.of(main), B, Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + a(postUrl(main), MAIN_TITLE)
                        + current("Page 1,234")
                        + CLOSE);
    }

    @Test
    void commentsPageNumberHasThousandsSeparators() {
        assertThat(render(
                        Optional.of(singularAt(main, 0, Map.of("cpage", "1000"))),
                        "/",
                        Optional.of(main),
                        B,
                        Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + a(postUrl(main), MAIN_TITLE)
                        + current("Comments Page 1,000")
                        + CLOSE);
    }

    @Test
    void listingPageNumberHasThousandsSeparators() {
        MainQuery category = listing(
                Set.of("is_archive", "is_category", "is_paged"),
                1234,
                Optional.of(new Queried.Term(news.id(), "category")),
                Map.of());
        assertThat(render(
                        Optional.of(category),
                        "/?cat=" + news.id().value() + "&paged=1234",
                        Optional.empty(),
                        B,
                        Optional.empty()))
                .isEqualTo(OPEN + home() + a(cat(news), "News &amp; Views") + current("Page 1,234") + CLOSE);
        MainQuery latest = listing(Set.of("is_home", "is_paged"), 1234, Optional.empty(), Map.of());
        assertThat(render(Optional.of(latest), "/?paged=1234", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + current("Page 1,234") + CLOSE);
    }

    @Test
    void staticFrontAndPostsPage() throws Exception {
        PostSnapshot front =
                fixtures.create(PostFixtures.page("Front", "<p>front</p>").author(bob.id()));
        PostSnapshot blog = fixtures.create(PostFixtures.page("Blog", "").author(bob.id()));
        staticFront(front, blog);
        String show = "<!-- wp:breadcrumbs {\"showOnHomePage\":true} /-->";
        // a post: the posts page is the post type's archive
        assertThat(single(main, B))
                .isEqualTo(OPEN
                        + home()
                        + a(pageUrl(blog), "Blog")
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current(MAIN_TITLE)
                        + CLOSE);
        // the static front page: nothing by default, a plain home item when shown
        MainQuery frontPage = new MainQuery(
                List.of(front),
                1,
                0,
                0,
                0,
                Set.of("is_front_page", "is_page", "is_singular"),
                Optional.of(new Queried.Post(front)),
                Map.of(),
                Optional.of(front),
                "/",
                Map.of());
        assertThat(render(Optional.of(frontPage), "/", Optional.of(front), B + show, Optional.empty()))
                .isEqualTo(OPEN + current("Home") + CLOSE);
        // its second content page: home linked, then the page
        MainQuery frontTwo = new MainQuery(
                List.of(front),
                1,
                0,
                0,
                2,
                Set.of("is_front_page", "is_page", "is_singular"),
                Optional.of(new Queried.Post(front)),
                Map.of(),
                Optional.of(front),
                "/",
                Map.of());
        assertThat(render(Optional.of(frontTwo), "/?page=2", Optional.of(front), show, Optional.empty()))
                .isEqualTo(OPEN + home() + current("Page 2") + CLOSE);
        // the posts page, then its second page: its title linked to its first page
        assertThat(render(
                        Optional.of(postsPage(blog, 0)),
                        "/?page_id=" + blog.id().value(),
                        Optional.empty(),
                        B,
                        Optional.empty()))
                .isEqualTo(OPEN + home() + current("Blog") + CLOSE);
        assertThat(render(
                        Optional.of(postsPage(blog, 2)),
                        "/?page_id=" + blog.id().value() + "&paged=2",
                        Optional.empty(),
                        B,
                        Optional.empty()))
                .isEqualTo(
                        OPEN + home() + a(home + "/?page_id=" + blog.id().value(), "Blog") + current("Page 2") + CLOSE);
    }

    @Test
    void postsPageTitlesAreEscaped() throws Exception {
        PostSnapshot front =
                fixtures.create(PostFixtures.page("Front", "<p>front</p>").author(bob.id()));
        PostSnapshot blog = fixtures.create(
                PostFixtures.page("Blog <em>x</em> & \"q\" -- 'r'", "").author(bob.id()));
        staticFront(front, blog);
        // the title as an author's save stores it, its ampersand an entity, which texturizing keeps
        String label = "Blog &lt;em&gt;x&lt;/em&gt; &amp; &#8220;q&#8221; &#8212; &#8216;r&#8217;";
        assertThat(render(Optional.of(postsPage(blog, 0)), "/", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + current(label) + CLOSE);
        assertThat(single(main, B))
                .isEqualTo(OPEN
                        + home()
                        + a(pageUrl(blog), label)
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current(MAIN_TITLE)
                        + CLOSE);
    }

    @Test
    void privatePostsPageIsLeftOutForOthers() throws Exception {
        PostSnapshot front =
                fixtures.create(PostFixtures.page("Front", "<p>front</p>").author(bob.id()));
        PostSnapshot blog =
                fixtures.create(PostFixtures.page("Blog", "").status("private").author(bob.id()));
        staticFront(front, blog);
        // WordPress lists "Private: Blog" with its plain address to anyone
        assertThat(single(main, B))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current(MAIN_TITLE)
                        + CLOSE);
        UserProfile admin = admin();
        assertThat(render(
                        Optional.of(TestMainQueries.singular(main)),
                        "/",
                        Optional.of(main),
                        B,
                        Optional.of(admin.id())))
                .isEqualTo(OPEN
                        + home()
                        + a(pageUrl(blog), "Private: Blog")
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current(MAIN_TITLE)
                        + CLOSE);
    }

    @Test
    void frontPageVariants() {
        String show = "<!-- wp:breadcrumbs {\"showOnHomePage\":true} /-->";
        MainQuery latest = listing(Set.of("is_front_page", "is_home"), 0, Optional.empty(), Map.of());
        assertThat(render(Optional.of(latest), "/", Optional.empty(), B + show, Optional.empty()))
                .isEqualTo(OPEN + current("Home") + CLOSE);
        // without the home item, or without the current item, nothing is left
        assertThat(render(
                        Optional.of(latest),
                        "/",
                        Optional.empty(),
                        "<!-- wp:breadcrumbs {\"showOnHomePage\":true,\"showHomeItem\":false} /-->"
                                + "<!-- wp:breadcrumbs {\"showOnHomePage\":true,\"showCurrentItem\":false} /-->",
                        Optional.empty()))
                .isEmpty();
        MainQuery second = listing(Set.of("is_front_page", "is_home", "is_paged"), 2, Optional.empty(), Map.of());
        assertThat(render(Optional.of(second), "/?paged=2", Optional.empty(), B + show, Optional.empty()))
                .isEqualTo(OPEN + home() + current("Page 2") + CLOSE);
    }

    @Test
    void searchAnd404() {
        MainQuery search = listing(Set.of("is_search"), 0, Optional.empty(), Map.of("s", "Hello"));
        assertThat(render(Optional.of(search), "/?s=Hello", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + current("Search results for: &quot;Hello&quot;") + CLOSE);
        MainQuery long_ = listing(
                Set.of("is_search"),
                0,
                Optional.empty(),
                Map.of("s", "one two three four five six seven eight nine ten eleven <b>x</b> \"q\" & a'b c\\d"));
        assertThat(render(Optional.of(long_), "/", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + current("Search results for: &quot;one two three four five six seven eight nine"
                                + " ten&hellip;&quot;")
                        + CLOSE);
        MainQuery markup =
                listing(Set.of("is_search"), 0, Optional.empty(), Map.of("s", "<b>x</b> \"q\" &amp; a'b c\\d"));
        assertThat(render(Optional.of(markup), "/", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + current("Search results for: &quot;&lt;b&gt;x&lt;/b&gt; &quot;q&quot; &amp; a&#039;b"
                                + " c\\d&quot;")
                        + CLOSE);
        MainQuery paged = listing(Set.of("is_search", "is_paged"), 2, Optional.empty(), Map.of("s", "Later"));
        assertThat(render(Optional.of(paged), "/?s=Later&paged=2", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + a(home + "/?s=Later", "Search results for: &quot;Later&quot;")
                        + current("Page 2")
                        + CLOSE);
        MainQuery missing = listing(Set.of("is_404"), 0, Optional.empty(), Map.of());
        assertThat(render(Optional.of(missing), "/?p=99999", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + current("Page not found") + CLOSE);
    }

    @Test
    void categoryPaged() {
        MainQuery child = listing(
                Set.of("is_archive", "is_category"),
                0,
                Optional.of(new Queried.Term(local.id(), "category")),
                Map.of());
        assertThat(render(Optional.of(child), "/", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + a(cat(news), "News &amp; Views") + current("Local") + CLOSE);
        MainQuery paged = listing(
                Set.of("is_archive", "is_category", "is_paged"),
                2,
                Optional.of(new Queried.Term(news.id(), "category")),
                Map.of());
        // the category is linked to the first page of the request's own address
        assertThat(render(
                        Optional.of(paged),
                        "/?cat=" + news.id().value() + "&paged=2",
                        Optional.empty(),
                        B,
                        Optional.empty()))
                .isEqualTo(OPEN + home() + a(cat(news), "News &amp; Views") + current("Page 2") + CLOSE);
    }

    @Test
    void author() {
        MainQuery query =
                listing(Set.of("is_archive", "is_author"), 0, Optional.of(new Queried.Author(bob.id())), Map.of());
        assertThat(render(Optional.of(query), "/", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + current("Bob Writer &amp; &quot;Co&quot;") + CLOSE);
        MainQuery paged = listing(
                Set.of("is_archive", "is_author", "is_paged"), 2, Optional.of(new Queried.Author(bob.id())), Map.of());
        assertThat(render(
                        Optional.of(paged),
                        "/?author=" + bob.id().value() + "&paged=2",
                        Optional.empty(),
                        B,
                        Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + a(home + "/?author=" + bob.id().value(), "Bob Writer &amp; &quot;Co&quot;")
                        + current("Page 2")
                        + CLOSE);
    }

    @Test
    void dates() {
        String year = home + "/?m=2026";
        String month = home + "/?m=202603";
        assertThat(date(Map.of("year", "2026"), 0, "/")).isEqualTo(OPEN + home() + current("2026") + CLOSE);
        assertThat(date(Map.of("year", "2026", "monthnum", "3"), 0, "/"))
                .isEqualTo(OPEN + home() + a(year, "2026") + current("March") + CLOSE);
        assertThat(date(Map.of("year", "2026", "monthnum", "03", "day", "04"), 0, "/"))
                .isEqualTo(OPEN + home() + a(year, "2026") + a(month, "March") + current("4") + CLOSE);
        assertThat(date(Map.of("m", "202603"), 0, "/"))
                .isEqualTo(OPEN + home() + a(year, "2026") + current("March") + CLOSE);
        assertThat(date(Map.of("m", "20260304"), 0, "/"))
                .isEqualTo(OPEN + home() + a(year, "2026") + a(month, "March") + current("4") + CLOSE);
        assertThat(date(Map.of("year", "2026", "monthnum", "3"), 2, "/?m=202603&paged=2"))
                .isEqualTo(OPEN + home() + a(year, "2026") + a(month, "March") + current("Page 2") + CLOSE);
    }

    private String date(Map<String, String> vars, int paged, String uri) {
        MainQuery query = listing(Set.of("is_archive", "is_date"), paged, Optional.empty(), vars);
        return render(Optional.of(query), uri, Optional.empty(), B, Optional.empty());
    }

    @Test
    void customTypeAndTaxonomy() throws Exception {
        TermSnapshot fiction = fixtures.term("genre", "Fiction", 0);
        TermSnapshot scifi = fixtures.term("genre", "Sci & Fi", fiction.id().value());
        PostSnapshot dune = fixtures.create(PostFixtures.post("Dune", "<p>Spice.</p>")
                .type("book")
                .slug("dune")
                .author(bob.id()));
        fixtures.terms(dune, "genre", scifi.id());
        PostSnapshot none = fixtures.create(PostFixtures.post("No genre", "<p>Plain.</p>")
                .type("book")
                .slug("nogenre")
                .author(bob.id()));
        String archive = a(home + "/?post_type=book", "Book &lt;i&gt;Archives&lt;/i&gt;");
        String genreFiction = a(home + "/?genre=fiction", "Fiction");
        assertThat(single(dune, B))
                .isEqualTo(OPEN
                        + home()
                        + archive
                        + genreFiction
                        + a(home + "/?genre=sci-fi", "Sci &amp; Fi")
                        + current("Dune")
                        + CLOSE);
        assertThat(single(none, B)).isEqualTo(OPEN + home() + archive + current("No genre") + CLOSE);
        MainQuery books = listing(
                Set.of("is_archive", "is_post_type_archive"), 0, Optional.of(new Queried.PostType("book")), Map.of());
        assertThat(render(Optional.of(books), "/", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + current("Book &lt;i&gt;Archives&lt;/i&gt;") + CLOSE);
        MainQuery genre = listing(
                Set.of("is_archive", "is_tax"), 0, Optional.of(new Queried.Term(scifi.id(), "genre")), Map.of());
        assertThat(render(Optional.of(genre), "/", Optional.empty(), B, Optional.empty()))
                .isEqualTo(OPEN + home() + genreFiction + current("Sci &amp; Fi") + CLOSE);
    }

    @Test
    void attachmentUsesItsParent() throws Exception {
        MediaSnapshot attached = fixtures.image(PostFixtures.MAIN, "attached.jpg", 120, 80, "", Optional.of(main.id()));
        PostSnapshot attachment = attached.post();
        // its parent's terms, without the parent itself, then the attachment
        assertThat(single(attachment, B))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current("attached")
                        + CLOSE);
    }

    @Test
    void postUnderAPageTakesThePageTrail() throws Exception {
        PostSnapshot under = post("Under a page", "2021-03-05T00:00:00Z");
        fixtures.terms(under, "category", other.id());
        Jdbc.update(
                dataSource,
                "update qw_post set parent_id = ? where id = ?",
                child.id().value(),
                under.id().value());
        PostSnapshot reread = reread(under);
        // the child page's ancestors, not the child page itself, and none of the post's own terms
        assertThat(single(reread, B))
                .isEqualTo(OPEN
                        + home()
                        + a(pageUrl(grand), "Grand &amp; Co")
                        + a(pageUrl(parent), "(no title)")
                        + current("Under a page")
                        + CLOSE);
    }

    @Test
    void attachmentOfAPostUnderAPageListsThePostsAncestors() throws Exception {
        PostSnapshot under = post("Under a page", "2021-03-05T00:00:00Z");
        fixtures.terms(under, "category", other.id());
        Jdbc.update(
                dataSource,
                "update qw_post set parent_id = ? where id = ?",
                grand.id().value(),
                under.id().value());
        MediaSnapshot attached = fixtures.image(PostFixtures.MAIN, "nested.jpg", 120, 80, "", Optional.of(under.id()));
        // the post has a parent, so its ancestors, not its terms; with the preference, its terms
        assertThat(single(attached.post(), B))
                .isEqualTo(OPEN + home() + a(pageUrl(grand), "Grand &amp; Co") + current("nested") + CLOSE);
        assertThat(single(attached.post(), "<!-- wp:breadcrumbs {\"prefersTaxonomy\":true} /-->"))
                .isEqualTo(OPEN + home() + a(cat(other), "Other") + current("nested") + CLOSE);
    }

    @Test
    void privateAsItsReader() throws Exception {
        PostSnapshot mine = fixtures.create(
                PostFixtures.post("Mine", "<p>Private.</p>").status("private").author(bob.id()));
        fixtures.terms(mine, "category", other.id());
        UserProfile admin = admin();
        assertThat(render(
                        Optional.of(TestMainQueries.singular(mine)),
                        "/",
                        Optional.of(mine),
                        B,
                        Optional.of(admin.id())))
                .isEqualTo(OPEN + home() + a(cat(other), "Other") + current("Private: Mine") + CLOSE);
        // a protected post's title is prefixed for anyone
        PostSnapshot locked = fixtures.create(
                PostFixtures.post("Locked", "<p>Hidden.</p>").password("secret").author(bob.id()));
        fixtures.terms(locked, "category", other.id());
        assertThat(single(locked, B))
                .isEqualTo(OPEN + home() + a(cat(other), "Other") + current("Protected: Locked") + CLOSE);
    }

    @Test
    void privateAncestorIsLeftOutForOthers() throws Exception {
        PostSnapshot root = fixtures.create(
                PostFixtures.page("Grand & Co", "<p>l</p>").status("private").author(bob.id()));
        PostSnapshot under = fixtures.create(
                PostFixtures.page("Under locked", "<p>u</p>").author(bob.id()).parent(root.id()));
        // WordPress lists "Private: Grand &amp; Co" with its plain address to a visitor
        assertThat(single(under, B)).isEqualTo(OPEN + home() + current("Under locked") + CLOSE);
        UserProfile admin = admin();
        assertThat(render(Optional.of(pageQuery(under)), "/", Optional.of(under), B, Optional.of(admin.id())))
                .isEqualTo(
                        OPEN + home() + a(pageUrl(root), "Private: Grand &amp; Co") + current("Under locked") + CLOSE);
        // a readable page between the private one and the page is still listed
        PostSnapshot middle = fixtures.create(
                PostFixtures.page("Middle", "<p>m</p>").author(bob.id()).parent(root.id()));
        PostSnapshot lower = fixtures.create(
                PostFixtures.page("Lower", "<p>w</p>").author(bob.id()).parent(middle.id()));
        assertThat(single(lower, B)).isEqualTo(OPEN + home() + a(pageUrl(middle), "Middle") + current("Lower") + CLOSE);
        // a public page above the private one is still listed
        Jdbc.update(
                dataSource,
                "update qw_post set parent_id = ? where id = ?",
                grand.id().value(),
                root.id().value());
        assertThat(single(reread(under), B))
                .isEqualTo(OPEN + home() + a(pageUrl(grand), "Grand &amp; Co") + current("Under locked") + CLOSE);
    }

    @Test
    void unreadableParentIsLeftOut() throws Exception {
        PostSnapshot mine = fixtures.create(
                PostFixtures.post("Mine", "<p>Private.</p>").status("private").author(bob.id()));
        fixtures.terms(mine, "category", other.id());
        PostSnapshot under = post("Under mine", "2021-03-05T00:00:00Z");
        Jdbc.update(
                dataSource,
                "update qw_post set parent_id = ? where id = ?",
                mine.id().value(),
                under.id().value());
        // nothing of the private post: neither its terms nor its title
        assertThat(single(reread(under), B)).isEqualTo(OPEN + home() + current("Under mine") + CLOSE);
    }

    @Test
    void defaultCategory() throws Exception {
        PostSnapshot long_ = post("Long", "2021-02-12T10:00:00Z");
        String uncategorized = Jdbc.firstRow(
                        dataSource,
                        "select id from qw_term where site_id = 1 and taxonomy = 'category' and slug = 'uncategorized'")
                .get(0);
        assertThat(single(long_, B))
                .isEqualTo(
                        OPEN + home() + a(home + "/?cat=" + uncategorized, "Uncategorized") + current("Long") + CLOSE);
    }

    @Test
    void separators() {
        String trail = home() + a(cat(news), "News &amp; Views") + a(cat(local), "Local") + current(MAIN_TITLE) + CLOSE;
        String padding = ",\"style\":{\"spacing\":{\"padding\":{\"top\":\"1px\"}}}";
        String[][] cases = {
            {"\\u203a", "padding-top:1px;--separator: &quot;›&quot;"},
            {"a;b", "padding-top:1px;--separator: &quot;a;b&quot;"},
            {"\\\\", "padding-top:1px"},
            {"\\\"", "padding-top:1px"},
            {"url(x)", "padding-top:1px"},
            {"", "padding-top:1px;--separator: &quot;&quot;"},
        };
        for (String[] c : cases) {
            assertThat(single(main, "<!-- wp:breadcrumbs {\"separator\":\"" + c[0] + "\"" + padding + "} /-->"))
                    .as("separator %s", c[0])
                    .isEqualTo("<nav style=\"" + c[1]
                            + "\" class=\"wp-block-breadcrumbs\" aria-label=\"Breadcrumbs\"><ol>" + trail);
        }
        // without another style: an empty one; markup and quotes escaped; a NUL and a line break removed
        String[][] alone = {
            {"&", ""},
            {"a(b", ""},
            {"/*", ""},
            {"<", "--separator: &quot;&lt;&quot;"},
            {"'", "--separator: &quot;&#039;&quot;"},
            {"\\n", "--separator: &quot;&quot;"},
            {"a\\u0000b", "--separator: &quot;ab&quot;"},
            {"</style>", "--separator: &quot;&lt;/style&gt;&quot;"},
        };
        for (String[] c : alone) {
            assertThat(single(main, "<!-- wp:breadcrumbs {\"separator\":\"" + c[0] + "\"} /-->"))
                    .as("separator %s", c[0])
                    .isEqualTo("<nav style=\"" + c[1]
                            + "\" class=\"wp-block-breadcrumbs\" aria-label=\"Breadcrumbs\"><ol>" + trail);
        }
    }

    @Test
    void noContextOrNoRequest() {
        // no main query, no current post, no context
        assertThat(render(Optional.empty(), "/", Optional.empty(), B, Optional.empty()))
                .isEmpty();
        // a singular request whose block is given no post
        assertThat(render(Optional.of(TestMainQueries.singular(main)), "/", Optional.empty(), B, Optional.empty()))
                .isEmpty();
        // with a post but no main query, the post's trail
        assertThat(render(Optional.empty(), "/", Optional.of(main), B, Optional.empty()))
                .isEqualTo(OPEN
                        + home()
                        + a(cat(news), "News &amp; Views")
                        + a(cat(local), "Local")
                        + current(MAIN_TITLE)
                        + CLOSE);
    }

    // ---- items

    private String home() {
        return a(home + "/", "Home");
    }

    private static String a(String url, String label) {
        return "<li><a href=\"" + url + "\">" + label + "</a></li>";
    }

    private static String current(String label) {
        return "<li><span aria-current=\"page\">" + label + "</span></li>";
    }

    private String cat(TermSnapshot term) {
        return home + "/?cat=" + term.id().value();
    }

    private String pageUrl(PostSnapshot page) {
        return home + "/?page_id=" + page.id().value();
    }

    private String postUrl(PostSnapshot post) {
        return home + "/?p=" + post.id().value();
    }

    // ---- fixtures

    private PostSnapshot reread(PostSnapshot post) throws Exception {
        return system.call(() -> posts.find(post.id()).orElseThrow());
    }

    private UserProfile admin() throws Exception {
        UserProfile admin = fixtures.user("Ada Admin", Optional.of("ada@example.test"));
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        return admin;
    }

    private void staticFront(PostSnapshot front, PostSnapshot blog) throws Exception {
        option("show_on_front", TextNode.valueOf("page"));
        option("page_on_front", IntNode.valueOf((int) front.id().value()));
        option("page_for_posts", IntNode.valueOf((int) blog.id().value()));
    }

    private void option(String name, JsonNode value) throws Exception {
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    // ---- main queries

    private static MainQuery listing(
            Set<String> conditionals, int paged, Optional<Queried> queried, Map<String, String> vars) {
        return new MainQuery(List.of(), 0, 0, paged, 0, conditionals, queried, vars, Optional.empty(), "/", Map.of());
    }

    private static MainQuery postsPage(PostSnapshot blog, int paged) {
        return new MainQuery(
                List.of(),
                0,
                0,
                paged,
                0,
                Set.of("is_home"),
                Optional.of(new Queried.Post(blog)),
                Map.of(),
                Optional.empty(),
                "/",
                Map.of());
    }

    private static MainQuery pageQuery(PostSnapshot page) {
        return new MainQuery(
                List.of(page),
                1,
                0,
                0,
                0,
                Set.of("is_page", "is_singular"),
                Optional.of(new Queried.Post(page)),
                Map.of(),
                Optional.of(page),
                "/",
                Map.of());
    }

    // ---- rendering

    /** {@code markup} on {@code post}'s own page, for a visitor. */
    private String single(PostSnapshot post, String markup) {
        MainQuery query = post.type().equals("page") ? pageQuery(post) : TestMainQueries.singular(post);
        return render(Optional.of(query), "/", Optional.of(post), markup, Optional.empty());
    }

    /**
     * {@code markup} rendered in a request of its own at {@code uri}, with {@code query} as its main query and
     * {@code global} as the current post and the blocks' {@code postId}.
     */
    private String render(
            Optional<MainQuery> query,
            String uri,
            Optional<PostSnapshot> global,
            String markup,
            Optional<UserId> user) {
        return CoreRenders.inRequest(scope -> {
                    user.ifPresent(id -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(id)));
                    query.ifPresent(queries::set);
                    queries.requestUri(uri);
                    return scope.withPost(global.map(PostSnapshot::renderPost), () -> {
                        StringBuilder out = new StringBuilder();
                        OptionalLong id =
                                global.map(p -> OptionalLong.of(p.id().value())).orElse(OptionalLong.empty());
                        for (Block block : WpBlocks.parse(markup)) {
                            out.append(rendering.render(block, id));
                        }
                        return out.toString();
                    });
                })
                .html();
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }
}
