package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * The comment blocks, {@code core/post-comments-count}, {@code core/latest-comments} and {@code core/rss} on both
 * databases, as WordPress 7.1.3 writes them on a site whose posts are closed to comments and have none, with the html
 * and the queued styles its runs give for the same markup. QuarkWord counts every post as closed (README D71) and
 * fetches no feed (README D72).
 */
class CommentBlocksDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            CommentBlocksDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** The full tree as the editor saves it. */
    static final String TREE = "<!-- wp:comments --><div class=\"wp-block-comments\"><!-- wp:comments-title /-->"
            + "<!-- wp:comment-template --><!-- wp:comment-author-name /--><!-- wp:comment-date /-->"
            + "<!-- wp:comment-content /--><!-- wp:comment-reply-link /--><!-- wp:comment-edit-link /-->"
            + "<!-- /wp:comment-template --><!-- wp:comments-pagination --><!-- wp:comments-pagination-previous /-->"
            + "<!-- wp:comments-pagination-numbers /--><!-- wp:comments-pagination-next /-->"
            + "<!-- /wp:comments-pagination --><!-- wp:post-comments-form /--></div><!-- /wp:comments -->";

    /** Every block of the family outside a {@code core/comments}, and the count last. */
    static final String STANDALONE =
            "<!-- wp:comments-title /--><!-- wp:comment-template --><!-- wp:comment-content /-->"
                    + "<!-- /wp:comment-template --><!-- wp:comments-pagination --><!-- wp:comments-pagination-next /-->"
                    + "<!-- /wp:comments-pagination --><!-- wp:comments-pagination-previous /-->"
                    + "<!-- wp:comments-pagination-numbers /--><!-- wp:comment-author-name /--><!-- wp:comment-content /-->"
                    + "<!-- wp:comment-date /--><!-- wp:comment-edit-link /--><!-- wp:comment-reply-link /-->"
                    + "<!-- wp:post-comments-form /--><!-- wp:post-comments-link /--><!-- wp:post-comments-count /-->";

    /** The blocks that write nothing, whatever they hold. */
    static final List<String> EMPTY_SET = List.of(
            "comments",
            "comments-title",
            "comment-template",
            "comments-pagination-previous",
            "comments-pagination-next",
            "comments-pagination-numbers",
            "comment-author-name",
            "comment-content",
            "comment-date",
            "comment-edit-link",
            "comment-reply-link",
            "post-comments-form",
            "post-comments-link",
            "post-comments");

    static final String COUNT = "<div class=\"wp-block-post-comments-count\">0</div>";

    static final String NO_COMMENTS =
            "<div class=\"has-avatars has-dates has-excerpts no-comments wp-block-latest-comments\">"
                    + "No comments to show.</div>";

    static final String OWN_SITE = "<div class=\"components-placeholder\"><div class=\"notice notice-error\">Adding an"
            + " RSS feed to this site’s homepage is not supported, as it could lead to a loop that slows down your"
            + " site. Try using another block, like the <strong>Latest Posts</strong> block, to list posts from the"
            + " site.</div></div>";

    static final String SEARCH_1 = search(1);

    static final String SEARCH_2 = search(2);

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockTypeRegistry types;

    @Inject
    LinkBuilder links;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private String home;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void closedTreeIsEmpty() throws Exception {
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Hello \"x\"", "<p>body</p>").commentStatus("closed"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        // the full tree, and the legacy attribute
        assertEmpty(render(TREE, single, post));
        assertEmpty(render("<!-- wp:comments {\"legacy\":true} /--><!-- wp:post-comments /-->", single, post));
        // every block standalone: only the count writes something, and only its style is queued
        Rendered standalone = render(STANDALONE, single, post);
        assertThat(standalone.html()).isEqualTo(COUNT);
        assertThat(standalone.styles()).containsExactly("wp-block-post-comments-count");
        // each block of the empty set alone, bare and with attributes and saved content
        for (String block : EMPTY_SET) {
            assertEmpty(render("<!-- wp:" + block + " /-->", single, post));
            assertEmpty(render(
                    "<!-- wp:" + block + " {\"className\":\"k\",\"anchor\":\"a\",\"textAlign\":\"center\","
                            + "\"legacy\":true,\"style\":{\"color\":{\"text\":\"#f00\"}}} --><div class=\"wp-block-x\">"
                            + "<p>saved</p></div><!-- /wp:" + block + " -->",
                    single,
                    post));
        }
        // a protected post: the count only
        PostSnapshot locked = fixtures.create(PostFixtures.post("Locked", "<p>body</p>")
                .commentStatus("closed")
                .password("pw"));
        Rendered protectedPost = render(
                TREE + "<!-- wp:post-comments-count /--><!-- wp:post-comments-link /--><!-- wp:post-comments-form /-->",
                Optional.of(TestMainQueries.singular(locked)),
                locked);
        assertThat(protectedPost.html()).isEqualTo(COUNT);
        assertThat(protectedPost.styles()).containsExactly("wp-block-post-comments-count");
    }

    @Test
    void noPostContext() throws Exception {
        // no post at all (a 404, or a REST render): the tree, the count and the link write nothing
        assertEmpty(render(TREE + "<!-- wp:post-comments-count /--><!-- wp:post-comments-link /-->", none(), null));
        assertEmpty(render(
                TREE + "<!-- wp:post-comments-count /--><!-- wp:post-comments-link /-->",
                Optional.of(listing(Set.of("is_404"))),
                null));
    }

    @Test
    void countIsZero() throws Exception {
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Hello \"x\"", "<p>body</p>").commentStatus("closed"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        Rendered plain = render("<!-- wp:post-comments-count /-->", single, post);
        assertThat(plain.html()).isEqualTo(COUNT);
        assertThat(plain.styles()).containsExactly("wp-block-post-comments-count");
        // saved content is not written
        assertThat(html("<!-- wp:post-comments-count --><p>saved</p><!-- /wp:post-comments-count -->", single, post))
                .isEqualTo(COUNT);
        // textAlign, block supports
        assertThat(html(
                        "<!-- wp:post-comments-count {\"textAlign\":\"center\",\"className\":\"k l\",\"anchor\":\"a\","
                                + "\"fontSize\":\"large\",\"style\":{\"color\":{\"text\":\"#f00\",\"background\":"
                                + "\"#0f0\"},\"typography\":{\"fontSize\":\"12px\"},\"spacing\":{\"padding\":{\"top\":"
                                + "\"1px\"}}}} /--><!-- wp:post-comments-count {\"textAlign\":\"right\","
                                + "\"backgroundColor\":\"red\"} /-->",
                        single,
                        post))
                .isEqualTo("<div style=\"color:#f00;background-color:#0f0;padding-top:1px\" class=\"has-text-align-"
                        + "center k l wp-block-post-comments-count has-text-color has-background has-large-font-size\""
                        + " id=\"a\">0</div><div class=\"has-text-align-right wp-block-post-comments-count"
                        + " has-background has-red-background-color\">0</div>");
        // per item of a post template
        fixtures.create(PostFixtures.post("A", "<p>a</p>").commentStatus("closed"));
        fixtures.create(PostFixtures.post("B", "<p>b</p>").commentStatus("closed"));
        String loop = html(
                "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":2,\"postType\":\"post\",\"order\":\"asc\","
                        + "\"orderBy\":\"title\",\"inherit\":false}} --><div class=\"wp-block-query\">"
                        + "<!-- wp:post-template --><!-- wp:post-comments-count /--><!-- wp:post-comments-link /-->"
                        + "<!-- wp:post-comments-form /-->" + TREE
                        + "<!-- /wp:post-template --></div><!-- /wp:query -->",
                single,
                post);
        assertThat(loop.split(COUNT, -1)).hasSize(3);
        assertThat(loop.replace(COUNT, "").replaceAll("<li class=\"[^\"]*\">", "<li>"))
                .isEqualTo("<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\"><ul"
                        + " class=\"wp-block-post-template is-layout-flow wp-block-post-template-is-layout-flow\"><li>"
                        + "</li><li></li></ul></div>");
    }

    @Test
    void countTextAlignCasts() throws Exception {
        // PHP's string of each saved textAlign (the type does not check it); a list or an object is "Array", where
        // WordPress warns
        String[] values = {
            "\"3.7\"",
            "\"1e1\"",
            "\" 7\"",
            "\"7abc\"",
            "-0",
            "9223372036854775807",
            "9223372036854775808",
            "1e400",
            "true",
            "false",
            "null",
            "[1]",
            "{\"a\":1}",
            "[]",
            "\"a\\u0000b\"",
            "0",
            "\"0\"",
            "\"\"",
            "1",
            "\"1\"",
            "\"false\""
        };
        String[] classes = {
            "3.7",
            "1e1",
            " 7",
            "7abc",
            "0",
            "9223372036854775807",
            "9.2233720368548E+18",
            "INF",
            "1",
            "",
            null,
            "Array",
            "Array",
            "Array",
            "a\u0000b",
            "0",
            "0",
            "",
            "1",
            "1",
            "false"
        };
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Hello", "<p>body</p>").commentStatus("closed"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        for (int i = 0; i < values.length; i++) {
            String expected = classes[i] == null
                    ? COUNT
                    : "<div class=\"has-text-align-" + classes[i] + " wp-block-post-comments-count\">0</div>";
            assertThat(html("<!-- wp:post-comments-count {\"textAlign\":" + values[i] + "} /-->", single, post))
                    .as(values[i])
                    .isEqualTo(expected);
        }
        // a value that would close the attribute, white space, and a NUL in the class name
        assertThat(html(
                        "<!-- wp:post-comments-count {\"textAlign\":\"x\\\" onclick=\\\"y <b>\"} /-->"
                                + "<!-- wp:post-comments-count {\"textAlign\":\" \"} /-->"
                                + "<!-- wp:post-comments-count {\"className\":\"a\\u0000b\"} /-->",
                        single,
                        post))
                .isEqualTo("<div class=\"has-text-align-x&quot; onclick=&quot;y &lt;b&gt; wp-block-post-comments-count"
                        + "\">0</div><div class=\"has-text-align- wp-block-post-comments-count\">0</div><div"
                        + " class=\"a\u0000b wp-block-post-comments-count\">0</div>");
    }

    /**
     * {@code widget_comments_args} has no hook point here, so only the block's own attributes choose the
     * comments; with none to show, the block writes WordPress's notice, as WordPress writes it without a filter (php).
     */
    @Test
    void onlyTheBlocksOwnArgumentsApply() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello", "<p>body</p>"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        assertThat(html(
                        "<!-- wp:latest-comments /--><!-- wp:latest-comments {\"commentsToShow\":1} /-->",
                        single,
                        post))
                .isEqualTo(NO_COMMENTS + NO_COMMENTS);
    }

    @Test
    void latestComments() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello", "<p>body</p>"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        Rendered defaults = render("<!-- wp:latest-comments /-->", single, post);
        assertThat(defaults.html()).isEqualTo(NO_COMMENTS);
        assertThat(defaults.styles()).containsExactly("wp-block-latest-comments");
        // without any post, and with saved content
        assertThat(html("<!-- wp:latest-comments /-->", none(), null)).isEqualTo(NO_COMMENTS);
        assertThat(html("<!-- wp:latest-comments --><p>saved</p><!-- /wp:latest-comments -->", single, post))
                .isEqualTo(NO_COMMENTS);
        // each flag off, all off, and commentsToShow
        assertThat(html(
                        "<!-- wp:latest-comments {\"displayAvatar\":false} /--><!-- wp:latest-comments"
                                + " {\"displayDate\":false} /--><!-- wp:latest-comments {\"displayExcerpt\":false} /-->"
                                + "<!-- wp:latest-comments {\"displayAvatar\":false,\"displayDate\":false,"
                                + "\"displayExcerpt\":false} /--><!-- wp:latest-comments {\"commentsToShow\":1} /-->"
                                + "<!-- wp:latest-comments {\"commentsToShow\":100,\"displayExcerpt\":true} /-->",
                        single,
                        post))
                .isEqualTo("<div class=\"has-dates has-excerpts no-comments wp-block-latest-comments\">No comments to"
                        + " show.</div><div class=\"has-avatars has-excerpts no-comments wp-block-latest-comments\">No"
                        + " comments to show.</div><div class=\"has-avatars has-dates no-comments"
                        + " wp-block-latest-comments\">No comments to show.</div><div class=\"no-comments"
                        + " wp-block-latest-comments\">No comments to show.</div>" + NO_COMMENTS + NO_COMMENTS);
        // block supports
        assertThat(html(
                        "<!-- wp:latest-comments {\"className\":\"k l\",\"anchor\":\"a\",\"align\":\"wide\","
                                + "\"fontSize\":\"small\",\"style\":{\"color\":{\"text\":\"#f00\",\"background\":"
                                + "\"#0f0\"},\"spacing\":{\"padding\":{\"top\":\"1px\"},\"margin\":{\"top\":\"2px\"}},"
                                + "\"typography\":{\"fontSize\":\"13px\",\"lineHeight\":\"2\"}}} /--><!-- wp:latest-"
                                + "comments {\"textColor\":\"red\",\"backgroundColor\":\"blue\",\"align\":\"full\"} /-->",
                        single,
                        post))
                .isEqualTo(
                        "<div style=\"color:#f00;background-color:#0f0;line-height:2;padding-top:1px;margin-top:2px\""
                                + " class=\"has-avatars has-dates has-excerpts no-comments alignwide k l"
                                + " wp-block-latest-comments has-text-color has-background has-small-font-size\" id=\"a\">No"
                                + " comments to show.</div><div class=\"has-avatars has-dates has-excerpts no-comments alignfull"
                                + " wp-block-latest-comments has-text-color has-red-color has-background"
                                + " has-blue-background-color\">No comments to show.</div>");
        // a class name that would close the attribute, and a NUL
        assertThat(html(
                        "<!-- wp:latest-comments {\"className\":\"x\\\" onclick=\\\"y <b>\"} /-->"
                                + "<!-- wp:latest-comments {\"className\":\"a\\u0000b\"} /-->",
                        single,
                        post))
                .isEqualTo(
                        "<div class=\"has-avatars has-dates has-excerpts no-comments x&quot; onclick=&quot;y &lt;b&gt;"
                                + " wp-block-latest-comments\">No comments to show.</div><div class=\"has-avatars has-dates"
                                + " has-excerpts no-comments a\u0000b wp-block-latest-comments\">No comments to show.</div>");
    }

    @Test
    void latestCommentsFlagCasts() throws Exception {
        // the type keeps a boolean-like value as saved and drops the rest for the default (on); displayExcerpt is
        // not checked by the type, so PHP's truthiness of the saved value decides
        String[] values = {
            "\"3.7\"",
            "\"1e1\"",
            "\" 7\"",
            "\"7abc\"",
            "-0",
            "9223372036854775807",
            "9223372036854775808",
            "1e400",
            "true",
            "false",
            "null",
            "[1]",
            "{\"a\":1}",
            "[]",
            "\"a\\u0000b\"",
            "0",
            "\"0\"",
            "\"\"",
            "1",
            "\"1\"",
            "\"false\""
        };
        boolean[] avatarOrDate = {
            true, true, true, true, false, true, true, true, true, false, true, true, true, true, true, false, false,
            true, true, true, true
        };
        boolean[] excerpt = {
            true, true, true, true, false, true, true, true, true, false, true, true, true, false, true, false, false,
            false, true, true, true
        };
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello", "<p>body</p>"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        for (int i = 0; i < values.length; i++) {
            assertThat(html("<!-- wp:latest-comments {\"displayAvatar\":" + values[i] + "} /-->", single, post))
                    .as("displayAvatar " + values[i])
                    .isEqualTo(latest(avatarOrDate[i], true, true));
            assertThat(html("<!-- wp:latest-comments {\"displayDate\":" + values[i] + "} /-->", single, post))
                    .as("displayDate " + values[i])
                    .isEqualTo(latest(true, avatarOrDate[i], true));
            assertThat(html("<!-- wp:latest-comments {\"displayExcerpt\":" + values[i] + "} /-->", single, post))
                    .as("displayExcerpt " + values[i])
                    .isEqualTo(latest(true, true, excerpt[i]));
            assertThat(html("<!-- wp:latest-comments {\"commentsToShow\":" + values[i] + "} /-->", single, post))
                    .as("commentsToShow " + values[i])
                    .isEqualTo(NO_COMMENTS);
        }
    }

    @Test
    void latestCommentsText() throws Exception {
        // displayContent: only "none" drops has-excerpts ("full" keeps it, a value the type drops is "excerpt")
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello", "<p>body</p>"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        String[] contents = {
            "\"none\"", "\"excerpt\"", "\"full\"", "\"bogus\"", "\"\"", "1", "true", "null", "[1]", "\"FULL\""
        };
        for (int i = 0; i < contents.length; i++) {
            assertThat(html("<!-- wp:latest-comments {\"displayContent\":" + contents[i] + "} /-->", single, post))
                    .as(contents[i])
                    .isEqualTo(latest(true, true, i != 0));
        }
        // a set displayExcerpt decides over displayContent; null leaves it to displayContent
        String[] excerpts = {"true", "false", "null", "\"0\""};
        boolean[][] shown = {{true, false, false, false}, {true, false, true, false}, {true, false, true, false}};
        for (int c = 0; c < 3; c++) {
            for (int e = 0; e < excerpts.length; e++) {
                assertThat(html(
                                "<!-- wp:latest-comments {\"displayContent\":" + contents[c] + ",\"displayExcerpt\":"
                                        + excerpts[e] + "} /-->",
                                single,
                                post))
                        .as(contents[c] + " " + excerpts[e])
                        .isEqualTo(latest(true, true, shown[c][e]));
            }
        }
    }

    @Test
    void openCommentsCountAsClosed() throws Exception {
        // a post stored open to comments (the default) renders as a closed one: WordPress writes the comment form, a
        // "No comments" link and the legacy block's form there
        PostSnapshot open =
                fixtures.create(PostFixtures.post("Hello \"x\"", "<p>body</p>").commentStatus("open"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(open));
        assertEmpty(render(TREE, single, open));
        for (String block : EMPTY_SET) {
            assertEmpty(render("<!-- wp:" + block + " /-->", single, open));
        }
        assertEmpty(render("<!-- wp:comments {\"legacy\":true} /--><!-- wp:post-comments /-->", single, open));
        Rendered countAndLink = render("<!-- wp:post-comments-count /--><!-- wp:post-comments-link /-->", single, open);
        assertThat(countAndLink.html()).isEqualTo(COUNT);
        assertThat(countAndLink.styles()).containsExactly("wp-block-post-comments-count");
        assertThat(html("<!-- wp:latest-comments /-->", single, open)).isEqualTo(NO_COMMENTS);
    }

    @Test
    void rssEmpty() throws Exception {
        String home = home();
        // the site's own address, with any trailing slashes and backslashes: WordPress's notice, without a fetch
        for (String own : List.of(home, home + "/", home + "///", home + "\\\\", home + "/\\\\/")) {
            Rendered rendered = render("<!-- wp:rss {\"feedURL\":\"" + own + "\"} /-->", none(), null);
            assertThat(rendered.html()).as(own).isEqualTo(OWN_SITE);
            assertThat(rendered.styles()).containsExactly("wp-block-rss");
        }
        // with every attribute (none is written), saved content, twice around a paragraph
        assertThat(html(
                        "<!-- wp:rss {\"feedURL\":\"" + home + "/\",\"itemsToShow\":3,\"displayExcerpt\":true,"
                                + "\"displayAuthor\":true,\"displayDate\":true,\"blockLayout\":\"grid\",\"columns\":3,"
                                + "\"excerptLength\":10,\"openInNewTab\":true,\"rel\":\"nofollow\",\"className\":\"k\","
                                + "\"anchor\":\"a\",\"align\":\"wide\",\"style\":{\"color\":{\"text\":\"#f00\"}}} /-->"
                                + "<!-- wp:rss {\"feedURL\":\"" + home + "\"} --><p>saved</p><!-- /wp:rss -->"
                                + "<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->",
                        none(),
                        null))
                .isEqualTo(OWN_SITE + OWN_SITE + "<p class=\"wp-block-paragraph\">p</p>");
        // any other address, letter case, scheme, path, query or white space: nothing, as no feed is fetched
        String upper = home.toUpperCase(java.util.Locale.ROOT);
        String https = home.replaceFirst("^http:", "https:");
        for (String other : List.of(
                upper,
                https,
                home + "/?feed=rss2",
                home + "/feed",
                " " + home,
                home + " ",
                home + "\\u0000",
                "https://example.com/feed",
                "")) {
            Rendered rendered = render("<!-- wp:rss {\"feedURL\":\"" + other + "\"} /-->", none(), null);
            assertThat(rendered.html()).as(other).isEmpty();
            assertThat(rendered.styles()).as(other).isEmpty();
        }
        assertEmpty(render("<!-- wp:rss /-->", none(), null));
        // values the type drops for its default
        for (String cast : List.of("1", "true", "[1]", "{\"a\":1}", "null", "1e400")) {
            assertEmpty(render("<!-- wp:rss {\"feedURL\":" + cast + "} /-->", none(), null));
        }
    }

    @Test
    void rssOnASiteAddressApartFromItsHome() throws Exception {
        String home = home();
        String site = home + "/wp";
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = 'siteurl'");
        assertThat(row).as("the main site's siteurl").hasSize(1);
        siteUrl("\"" + site + "\"");
        try {
            assertThat(CoreRenders.inRequest(scope -> links.siteUrl()).html()).isEqualTo(site);
            // the site address, with trailing slashes and backslashes, and the home address: WordPress's notice
            for (String own : List.of(site, site + "/", site + "\\\\/", home)) {
                Rendered rendered = render("<!-- wp:rss {\"feedURL\":\"" + own + "\"} /-->", none(), null);
                assertThat(rendered.html()).as(own).isEqualTo(OWN_SITE);
                assertThat(rendered.styles()).as(own).containsExactly("wp-block-rss");
            }
            // another letter case, scheme or path: WordPress fetches it, QuarkWord writes nothing (README D72)
            for (String other : List.of(home + "/WP", site.replaceFirst("^http:", "https:"), site + "/feed")) {
                assertEmpty(render("<!-- wp:rss {\"feedURL\":\"" + other + "\"} /-->", none(), null));
            }
        } finally {
            siteUrl(row.get(0));
        }
    }

    private void siteUrl(String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource, "update qw_option set value = " + value + " where site_id = 1 and name = 'siteurl'", json);
    }

    @Test
    void postCommentsUnregistered() throws Exception {
        // the hidden legacy block is not registered; it writes nothing, bare or with saved markup, as WordPress writes
        // it for a closed post
        assertThat(types.find("core/post-comments")).isEmpty();
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Hello", "<p>body</p>").commentStatus("closed"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        assertEmpty(render("<!-- wp:post-comments /-->", single, post));
        assertEmpty(render(
                "<!-- wp:post-comments {\"className\":\"k\"} --><div class=\"wp-block-x\"><p>saved</p></div>"
                        + "<!-- /wp:post-comments -->",
                single,
                post));
        // as an unregistered block it renders what it holds first, so the search after it is the second (README D2;
        // WordPress never renders them, and its search after is the first)
        Rendered holding = render(holding("post-comments"), single, post);
        assertThat(holding.html()).isEqualTo(SEARCH_2);
        assertThat(holding.styles()).containsExactly("wp-block-search");
    }

    @Test
    void paginationWritesItsContent() throws Exception {
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Hello", "<p>body</p>").commentStatus("closed"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        String nav = "<nav class=\"wp-block-comments-pagination is-layout-flex"
                + " wp-block-comments-pagination-is-layout-flex\" aria-label=\"Comments pagination\">";
        Rendered text = render(pagination("free <b>text</b>", ""), single, post);
        assertThat(text.html()).isEqualTo(nav + "free <b>text</b></nav>");
        assertThat(text.styles()).containsExactly("wp-block-comments-pagination");
        Rendered paragraph =
                render(pagination("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", ""), single, post);
        assertThat(paragraph.html()).isEqualTo(nav + "<p class=\"wp-block-paragraph\">x</p></nav>");
        assertThat(paragraph.styles()).containsExactly("wp-block-paragraph", "wp-block-comments-pagination");
        Rendered count = render(pagination("<!-- wp:post-comments-count /-->", ""), single, post);
        assertThat(count.html()).isEqualTo(nav + COUNT + "</nav>");
        assertThat(count.styles()).containsExactly("wp-block-post-comments-count", "wp-block-comments-pagination");
        // white space, 0 and " 0 " write nothing
        assertEmpty(render(pagination(" \n\t ", "") + pagination("0", "") + pagination(" 0 ", ""), single, post));
        // without a post, and in a comments block (never rendered)
        assertThat(html(pagination("x", ""), none(), null)).isEqualTo(nav + "x</nav>");
        assertEmpty(render("<!-- wp:comments -->" + pagination("x", "") + "<!-- /wp:comments -->", single, post));
        // layouts, a link colour and the arrow
        Rendered layouts = render(
                pagination(
                                "x",
                                "{\"paginationArrow\":\"arrow\",\"layout\":{\"type\":\"flex\",\"justifyContent\":"
                                        + "\"space-between\",\"orientation\":\"vertical\"},\"style\":{\"elements\":"
                                        + "{\"link\":{\"color\":{\"text\":\"#f00\"}}},\"spacing\":{\"blockGap\":\"3px\"}},"
                                        + "\"fontSize\":\"small\"}")
                        + pagination(
                                "y",
                                "{\"layout\":{\"type\":\"flex\",\"justifyContent\":\"center\",\"flexWrap\":"
                                        + "\"nowrap\"}}"),
                single,
                post);
        assertThat(layouts.html())
                .isEqualTo("<nav class=\"has-link-color wp-elements-1 wp-block-comments-pagination has-small-font-size"
                        + " is-vertical is-content-justification-space-between is-layout-flex"
                        + " wp-container-core-comments-pagination-is-layout-2377c227"
                        + " wp-block-comments-pagination-is-layout-flex\" aria-label=\"Comments pagination\">x</nav>"
                        + "<nav class=\"wp-block-comments-pagination is-content-justification-center is-nowrap"
                        + " is-layout-flex wp-container-core-comments-pagination-is-layout-21295d6f"
                        + " wp-block-comments-pagination-is-layout-flex\" aria-label=\"Comments pagination\">y</nav>");
        assertThat(layouts.supportCss())
                .isEqualTo(".wp-elements-1 a:where(:not(.wp-element-button)){color:#f00;}"
                        + ".wp-container-core-comments-pagination-is-layout-2377c227{flex-direction:column;"
                        + "align-items:flex-start;}.wp-container-core-comments-pagination-is-layout-21295d6f{"
                        + "flex-wrap:nowrap;justify-content:center;}");
        // values that would close an attribute, and layouts that are not objects
        assertThat(html(
                        pagination("x", "{\"className\":\"a\\\" b\",\"anchor\":\"x\\\"y\",\"paginationArrow\":\"<b>\"}")
                                + pagination("x", "{\"layout\":\"flex\"}")
                                + pagination("x", "{\"layout\":[1]}"),
                        single,
                        post))
                .isEqualTo("<nav class=\"a&quot; b wp-block-comments-pagination is-layout-flex"
                        + " wp-block-comments-pagination-is-layout-flex\" id=\"x&quot;y\" aria-label=\"Comments"
                        + " pagination\">x</nav><nav class=\"wp-block-comments-pagination is-layout-flow"
                        + " wp-block-comments-pagination-is-layout-flow\" aria-label=\"Comments pagination\">x</nav>"
                        + "<nav class=\"wp-block-comments-pagination is-layout-flow"
                        + " wp-block-comments-pagination-is-layout-flow\" aria-label=\"Comments pagination\">x</nav>");
        // the global post's password is required: nothing
        PostSnapshot locked = fixtures.create(PostFixtures.post("Locked", "<p>body</p>")
                .commentStatus("closed")
                .password("pw"));
        assertEmpty(render(pagination("x", ""), Optional.of(TestMainQueries.singular(locked)), locked));
    }

    @Test
    void previousLinkWritesNothingOnAnyServedPage() throws Exception {
        // WordPress links back from comment page 2 or later (cpage), even without comments; the front end answers
        // such a request with 404, so on any page it renders the variable is absent and nothing is written
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Hello", "<p>body</p>").commentStatus("closed"));
        MainQuery cpage = new MainQuery(
                List.of(post),
                1,
                0,
                0,
                0,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(post)),
                Map.of("cpage", "2"),
                Optional.of(post),
                "/?cpage=2",
                Map.of("cpage", "2"));
        assertEmpty(render(
                "<!-- wp:comments-pagination-previous /--><!-- wp:comments-pagination-numbers /-->"
                        + "<!-- wp:comments-pagination-next /-->",
                Optional.of(cpage),
                post));
    }

    @Test
    void innerBlocks() throws Exception {
        // core/comments and core/comment-template never render their inner blocks, so the search after them is the
        // first; the other blocks render theirs and write nothing, so the inner search took the first id; what the
        // inner blocks queued is taken back with the empty output
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Hello", "<p>body</p>").commentStatus("closed"));
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        for (String block : List.of("comments", "comment-template")) {
            Rendered rendered = render(holding(block), single, post);
            assertThat(rendered.html()).as(block).isEqualTo(SEARCH_1);
            assertThat(rendered.styles()).as(block).containsExactly("wp-block-search");
        }
        for (String block : List.of(
                "comments-title",
                "comment-content",
                "comments-pagination-previous",
                "post-comments-form",
                "post-comments-link")) {
            Rendered rendered = render(holding(block), single, post);
            assertThat(rendered.html()).as(block).isEqualTo(SEARCH_2);
            assertThat(rendered.styles()).as(block).containsExactly("wp-block-search");
        }
        Rendered latest = render(
                "<!-- wp:latest-comments --><!-- wp:search /--><!-- /wp:latest-comments --><!-- wp:search /-->",
                single,
                post);
        assertThat(latest.html()).isEqualTo(NO_COMMENTS + SEARCH_2);
        assertThat(latest.styles()).containsExactly("wp-block-search", "wp-block-latest-comments");
        Rendered count = render(
                "<!-- wp:post-comments-count --><!-- wp:search /--><!-- /wp:post-comments-count --><!-- wp:search /-->",
                single,
                post);
        assertThat(count.html()).isEqualTo(COUNT + SEARCH_2);
        assertThat(count.styles()).containsExactly("wp-block-search", "wp-block-post-comments-count");
        Rendered rss = render(
                "<!-- wp:rss {\"feedURL\":\"" + home() + "\"} --><!-- wp:search /--><!-- /wp:rss -->"
                        + "<!-- wp:search /-->",
                none(),
                null);
        assertThat(rss.html()).isEqualTo(OWN_SITE + SEARCH_2);
        assertThat(rss.styles()).containsExactly("wp-block-search", "wp-block-rss");
    }

    private static String holding(String block) {
        return "<!-- wp:" + block + " --><!-- wp:post-comments-count /--><!-- wp:search /--><!-- /wp:" + block
                + " --><!-- wp:search /-->";
    }

    private static String pagination(String inner, String attributes) {
        return "<!-- wp:comments-pagination" + (attributes.isEmpty() ? "" : " " + attributes) + " -->" + inner
                + "<!-- /wp:comments-pagination -->";
    }

    private static String latest(boolean avatars, boolean dates, boolean excerpts) {
        return "<div class=\"" + (avatars ? "has-avatars " : "") + (dates ? "has-dates " : "")
                + (excerpts ? "has-excerpts " : "")
                + "no-comments wp-block-latest-comments\">No comments to show.</div>";
    }

    /** WordPress's search block with its defaults, the input numbered {@code n}, its action the site's home. */
    private static String search(int n) {
        return "<form role=\"search\" method=\"get\" action=\"{H}/\" class=\"wp-block-search__button-outside"
                + " wp-block-search__text-button wp-block-search\" ><label class=\"wp-block-search__label\""
                + " for=\"wp-block-search__input-" + n
                + "\" >Search</label><div class=\"wp-block-search__inside-wrapper\""
                + " ><input class=\"wp-block-search__input\" id=\"wp-block-search__input-" + n + "\" placeholder=\"\""
                + " value=\"\" type=\"search\" name=\"s\" required /><button aria-label=\"Search\""
                + " class=\"wp-block-search__button wp-element-button\" type=\"submit\" >Search</button></div></form>";
    }

    private static void assertEmpty(Rendered rendered) {
        assertThat(rendered.html()).isEmpty();
        assertThat(rendered.styles()).isEmpty();
    }

    private String html(String markup, Optional<MainQuery> query, PostSnapshot post) {
        return render(markup, query, post).html().replace(home() + "/", "{H}/");
    }

    /**
     * {@code markup}'s top-level blocks rendered in one request under {@code query}, each for {@code post}'s id as
     * WordPress's {@code do_blocks} renders them for the global post (none when null).
     */
    private Rendered render(String markup, Optional<MainQuery> query, PostSnapshot post) {
        OptionalLong postId =
                post == null ? OptionalLong.empty() : OptionalLong.of(post.id().value());
        Rendered rendered = CoreRenders.inRequest(scope -> {
            query.ifPresent(queries::set);
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, postId));
            }
            return out.toString();
        });
        return new Rendered(
                rendered.html().replace(home() + "/\"", "{H}/\""),
                rendered.styles(),
                rendered.scriptModules(),
                rendered.interactivityState(),
                rendered.interactivityConfig(),
                rendered.supportCss(),
                rendered.footer());
    }

    /** The test site's home address, as the blocks write it. */
    private String home() {
        if (home == null) {
            home = CoreRenders.inRequest(scope -> links.home()).html();
        }
        return home;
    }

    private static Optional<MainQuery> none() {
        return Optional.empty();
    }

    private static MainQuery listing(Set<String> conditionals) {
        return new MainQuery(
                List.of(), 0, 0, 0, 0, conditionals, Optional.empty(), Map.of(), Optional.empty(), "/", Map.of());
    }
}
