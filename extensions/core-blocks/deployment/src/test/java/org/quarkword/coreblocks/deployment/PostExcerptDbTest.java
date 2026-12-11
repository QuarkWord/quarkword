package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-excerpt} on both databases, with the values WordPress 7.1.3 gives for the same posts: the excerpt
 * of the context's post, asked for at 101 words and then cut to the block's length, with its more link.
 */
class PostExcerptDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostExcerptDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    static final String OPEN = "<div class=\"wp-block-post-excerpt\"><p class=\"wp-block-post-excerpt__excerpt\">";

    static final String LONG_CONTENT =
            "<!-- wp:paragraph -->\n<p>" + "word ".repeat(499) + "word</p>\n<!-- /wp:paragraph -->";

    static final String SELF_EXCERPT_CONTENT = "<!-- wp:paragraph -->\n<p>Lead words.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:post-excerpt /-->\n\n<!-- wp:post-content /-->\n\n"
            + "<!-- wp:quote -->\n<blockquote class=\"wp-block-quote\"><!-- wp:post-excerpt /--></blockquote>\n"
            + "<!-- /wp:quote -->\n\n<!-- wp:group -->\n<div class=\"wp-block-group\"><!-- wp:paragraph -->\n"
            + "<p>Grouped words.</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:post-excerpt {\"excerptLength\":1} /-->\n\n"
            + "<!-- wp:post-content /--></div>\n<!-- /wp:group -->\n\n<!-- wp:paragraph -->\n<p>Tail words.</p>\n"
            + "<!-- /wp:paragraph -->";

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

    @Inject
    RenderChains chains;

    @Inject
    LinkBuilder links;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    private PostSnapshot longPost() throws Exception {
        return fixtures.create(PostFixtures.post("Long", LONG_CONTENT));
    }

    private static String words(int count) {
        return "word ".repeat(count - 1) + "word";
    }

    @Test
    void generatedDefaultHasTheTrailingSpace() throws Exception {
        PostSnapshot main = fixtures.create(PostFixtures.post("Main", PostContentDbTest.MAIN_CONTENT));
        assertThat(on(main, "<!-- wp:post-excerpt /-->"))
                .isEqualTo(OPEN + "First paragraph with bold words. Second &amp; last &#8212; paragraph&nbsp;here."
                        + " </p></div>");
    }

    @Test
    void noContextRendersNothing() throws Exception {
        fixtures.create(PostFixtures.post("Main", PostContentDbTest.MAIN_CONTENT));
        String html = CoreRenders.inRequest(scope -> render("<!-- wp:post-excerpt /-->", OptionalLong.empty()))
                .html();
        assertThat(html).isEmpty();
    }

    @Test
    void moreTextInlineAndOnANewLine() throws Exception {
        PostSnapshot post = longPost();
        String link = "<a class=\"wp-block-post-excerpt__more-link\" href=\"" + permalink(post) + "\">";
        assertThat(on(
                        post,
                        "<!-- wp:post-excerpt {\"excerptLength\":5,\"moreText\":\"Read <b>on</b><script>x</script>\","
                                + "\"showMoreOnNewLine\":false} /-->"))
                .isEqualTo(OPEN + words(5) + "&hellip; " + link + "Read <b>on</b>x</a></p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"moreText\":\"More\"} /-->"))
                .isEqualTo(OPEN + words(55) + "&hellip;</p><p class=\"wp-block-post-excerpt__more-text\">" + link
                        + "More</a></p></div>");
    }

    @Test
    void moreTextValues() throws Exception {
        PostSnapshot post = longPost();
        String link = "<a class=\"wp-block-post-excerpt__more-link\" href=\"" + permalink(post) + "\">";
        String two = OPEN + "word word&hellip; ";
        // "0" and "" are empty as PHP reads them: no link, and the excerpt keeps its own more text
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":2,\"moreText\":\"0\"} /-->"))
                .isEqualTo(two + "</p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":2,\"moreText\":\"\"} /-->"))
                .isEqualTo(two + "</p></div>");
        // a text the filter empties still makes a link
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":2,\"moreText\":\"<script></script>\"} /-->"))
                .isEqualTo(OPEN + "word word&hellip;</p><p class=\"wp-block-post-excerpt__more-text\">" + link
                        + "</a></p></div>");
        // the schema takes 0 as a boolean, and PHP reads it as false: inline
        assertThat(on(
                        post,
                        "<!-- wp:post-excerpt {\"excerptLength\":2,\"moreText\":\"M\",\"showMoreOnNewLine\":0} /-->"))
                .isEqualTo(two + link + "M</a></p></div>");
        // the text "false" is truthy, and null is not set: a new line
        for (String flag : new String[] {"\"false\"", "null"}) {
            assertThat(on(
                            post,
                            "<!-- wp:post-excerpt {\"excerptLength\":2,\"moreText\":\"M\",\"showMoreOnNewLine\":" + flag
                                    + "} /-->"))
                    .as("showMoreOnNewLine %s", flag)
                    .isEqualTo(OPEN + "word word&hellip;</p><p class=\"wp-block-post-excerpt__more-text\">" + link
                            + "M</a></p></div>");
        }
    }

    @Test
    void lengthsAround101() throws Exception {
        PostSnapshot post = longPost();
        // the block asks for 101 words: a longer length shows the excerpt's own more text
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":101} /-->"))
                .isEqualTo(OPEN + words(101) + "&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":200} /-->"))
                .isEqualTo(OPEN + words(101) + " [&hellip;] </p></div>");
    }

    @Test
    void manualExcerptsAreTrimmedAndStripped() throws Exception {
        PostSnapshot manual = fixtures.create(PostFixtures.post("Manual", "<p>Body.</p>")
                .excerpt("Hand <b>written</b> excerpt with quite a few words in it to trim"));
        assertThat(on(manual, "<!-- wp:post-excerpt {\"excerptLength\":4} /-->"))
                .isEqualTo(OPEN + "Hand written excerpt with&hellip; </p></div>");
        assertThat(on(manual, "<!-- wp:post-excerpt /-->"))
                .isEqualTo(OPEN + "Hand written excerpt with quite a few words in it to trim </p></div>");
    }

    @Test
    void protectedLiteralWithTheMoreLink() throws Exception {
        PostSnapshot locked = fixtures.create(
                PostFixtures.post("Locked", "<p>Hidden words here.</p>").password("secret"));
        assertThat(on(locked, "<!-- wp:post-excerpt {\"moreText\":\"More\"} /-->"))
                .isEqualTo(OPEN + "There is no excerpt because this is a protected post.</p>"
                        + "<p class=\"wp-block-post-excerpt__more-text\"><a class=\"wp-block-post-excerpt__more-link\""
                        + " href=\"" + permalink(locked) + "\">More</a></p></div>");
    }

    @Test
    void contextPostNotGlobal() throws Exception {
        PostSnapshot main = fixtures.create(PostFixtures.post("Main", PostContentDbTest.MAIN_CONTENT));
        PostSnapshot post = longPost();
        String html = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(main));
                    ObjectNode context = JSON.objectNode();
                    context.put("postId", post.id().value());
                    context.put("postType", "post");
                    return scope.withPost(
                            Optional.of(main.renderPost()),
                            () -> renders.render(
                                    WpBlocks.parse("<!-- wp:post-excerpt {\"excerptLength\":3} /-->")
                                            .get(0),
                                    context,
                                    true));
                })
                .html();
        assertThat(html).isEqualTo(OPEN + "word word word&hellip; </p></div>");
    }

    @Test
    void lengths() throws Exception {
        PostSnapshot post = longPost();
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":\"3\"} /-->"))
                .isEqualTo(OPEN + "word word word&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":0} /-->")).isEqualTo(OPEN + "&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":-1} /-->"))
                .isEqualTo(OPEN + words(101) + "&hellip; </p></div>");
    }

    @Test
    void oddLengths() throws Exception {
        PostSnapshot post = longPost();
        // a fraction keeps the words below it
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":2.5} /-->"))
                .isEqualTo(OPEN + "word word&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":-2} /-->"))
                .isEqualTo(OPEN + words(101) + "&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":-2.5} /-->"))
                .isEqualTo(OPEN + words(101) + "&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":-3} /-->"))
                .isEqualTo(OPEN + "&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":-3.5} /-->"))
                .isEqualTo(OPEN + "&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":\" 4 \"} /-->"))
                .isEqualTo(OPEN + "word word word word&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":\"1e1\"} /-->"))
                .isEqualTo(OPEN + words(10) + "&hellip; </p></div>");
        // values the schema refuses give the default 55
        for (String length : new String[] {"\"abc\"", "true", "[3]"}) {
            assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":" + length + "} /-->"))
                    .as("excerptLength %s", length)
                    .isEqualTo(OPEN + words(55) + "&hellip; </p></div>");
        }
    }

    @Test
    void lengthsCastAsPhpCastsThem() throws Exception {
        PostSnapshot post = longPost();
        // PHP casts a float beyond the integer range modulo 2^64, infinity to 0, a fraction toward zero, and an
        // infinite
        // text to 0: no word, or none for a large negative result
        for (String length : new String[] {
            "1e300",
            "-1e300",
            "1e400",
            "-1e400",
            "92233720368547758070",
            "9.3e18",
            "\"1e400\"",
            "\"-1e400\"",
            "\"-1e300\"",
            "-0.9",
            "\"-0.5\"",
            "\"-0\"",
            "-9223372036854775808"
        }) {
            assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":" + length + "} /-->"))
                    .as("excerptLength %s", length)
                    .isEqualTo(OPEN + "&hellip; </p></div>");
        }
        // 2e19 wraps to a large positive number, and the largest ones PHP can add one to keep every word
        for (String length : new String[] {"2e19", "9223372036854775806", "\"9223372036854775806\"", "2147483647"}) {
            assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":" + length + "} /-->"))
                    .as("excerptLength %s", length)
                    .isEqualTo(OPEN + words(101) + " [&hellip;] </p></div>");
        }
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":\"3.7\"} /-->"))
                .isEqualTo(OPEN + "word word word&hellip; </p></div>");
        assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":\".5e1\"} /-->"))
                .isEqualTo(OPEN + words(5) + "&hellip; </p></div>");
    }

    @Test
    void lengthsCastToTheLargestIntegerCountAsAbsent() throws Exception {
        PostSnapshot post = longPost();
        // WordPress stops the page: one more than the largest integer is a float, which the word split refuses
        for (String length :
                new String[] {"9223372036854775807", "\"9223372036854775807\"", "\"9223372036854775808\"", "\"1e300\""
                }) {
            assertThat(on(post, "<!-- wp:post-excerpt {\"excerptLength\":" + length + "} /-->"))
                    .as("excerptLength %s", length)
                    .isEqualTo(OPEN + words(55) + "&hellip; </p></div>");
        }
    }

    @Test
    void selfReferenceAndMoreTag() throws Exception {
        PostSnapshot self = fixtures.create(PostFixtures.post("Self", PostContentDbTest.SELF_CONTENT));
        assertThat(on(self, "<!-- wp:post-excerpt /-->")).isEqualTo(OPEN + "Before. After. </p></div>");
        PostSnapshot more = fixtures.create(PostFixtures.post("More", PostContentDbTest.MORE_CONTENT));
        // on the post's own page the whole content
        assertThat(on(more, "<!-- wp:post-excerpt /-->")).isEqualTo(OPEN + "Teaser text. Rest text. </p></div>");
        // in a list the teaser
        String listed = CoreRenders.inRequest(scope -> {
                    queries.set(home(more));
                    return scope.withPost(
                            Optional.of(more.renderPost()),
                            () -> render(
                                    "<!-- wp:post-excerpt /-->",
                                    OptionalLong.of(more.id().value())));
                })
                .html();
        assertThat(listed).isEqualTo(OPEN + "Teaser text. </p></div>");
    }

    @Test
    void pagedPostShowsThePageTheRequestShows() throws Exception {
        PostSnapshot paged = fixtures.create(PostFixtures.post("Paged", PostContentDbTest.PAGED_CONTENT));
        assertThat(onPage(paged, 1, "<!-- wp:post-excerpt /-->")).isEqualTo(OPEN + "Page one. </p></div>");
        assertThat(onPage(paged, 2, "<!-- wp:post-excerpt /-->")).isEqualTo(OPEN + "Page two. </p></div>");
    }

    @Test
    void excerptsInsideTheirOwnPostContentLeaveTheBlocksOut() throws Exception {
        PostSnapshot self = fixtures.create(PostFixtures.post("Self excerpt", SELF_EXCERPT_CONTENT));
        // each excerpt is generated from the post's content without its post-excerpt and post-content blocks; the
        // inner post-content blocks are held by the outer one
        String excerpt = OPEN + "Lead words. Grouped words. Tail words. </p></div>";
        String html = on(self, "<!-- wp:post-content /-->");
        assertThat(html)
                .isEqualTo(
                        "<div" + PostContentDbTest.WRAPPER + "\n<p class=\"wp-block-paragraph\">Lead words.</p>\n\n\n"
                                + excerpt + "\n\n\n\n\n<blockquote class=\"wp-block-quote is-layout-flow"
                                + " wp-block-quote-is-layout-flow\">" + excerpt + "</blockquote>\n\n\n\n"
                                + "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                                + " wp-block-group-is-layout-flow\">\n<p class=\"wp-block-paragraph\">Grouped words.</p>\n\n\n"
                                + OPEN + "Lead&hellip; </p></div>\n\n</div></div>\n\n\n\n"
                                + "<p class=\"wp-block-paragraph\">Tail words.</p>\n</div>");
    }

    @Test
    void aClassicPassAfterAnInPassExcerptGetsItsParagraphs() throws Exception {
        PostSnapshot blocks = fixtures.create(PostFixtures.post(
                "In pass",
                "<!-- wp:paragraph -->\n<p>Lead \"text\".</p>\n<!-- /wp:paragraph -->\n\n"
                        + "<!-- wp:post-excerpt {\"excerptLength\":4} /-->"));
        PostSnapshot classic =
                fixtures.create(PostFixtures.post("Classic", "Line one\nLine two \"quoted\" -- [gallery ids=\"\"]"));
        String[] passes = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(blocks));
                    return chains.content(blocks) + "\u0000" + chains.content(classic);
                })
                .html()
                .split("\u0000", -1);
        assertThat(passes[0])
                .isEqualTo("\n<p class=\"wp-block-paragraph\">Lead &#8220;text&#8221;.</p>\n\n\n" + OPEN
                        + "Lead &#8220;text&#8221;. </p></div>");
        // the second pass, over a classic post, runs wpautop again
        assertThat(passes[1]).isEqualTo("<p>Line one<br />\nLine two &#8220;quoted&#8221; &#8212; </p>\n");
    }

    /** {@code markup} rendered on {@code post}'s own page: it is the global post and the top-level context post. */
    private String on(PostSnapshot post, String markup) {
        return onPage(post, 1, markup);
    }

    /** {@link #on} on content page {@code page} of the post's own page. */
    private String onPage(PostSnapshot post, int page, String markup) {
        return CoreRenders.inRequest(scope -> {
                    MainQuery query = singular(post, page);
                    queries.set(query);
                    return scope.withPost(
                            Optional.of(post.renderPost()),
                            () -> render(markup, OptionalLong.of(post.id().value())));
                })
                .html();
    }

    private String render(String markup, OptionalLong postId) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, postId));
        }
        return out.toString();
    }

    /** {@code post}'s permalink as the blocks write it, read in a request. */
    private String permalink(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html();
    }

    /** The singular main query of {@code post} on content page {@code page}. */
    static MainQuery singular(PostSnapshot post, int page) {
        return new MainQuery(
                List.of(post),
                1,
                1,
                0,
                page,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(post)),
                Map.of(),
                Optional.of(post),
                "/",
                Map.of());
    }

    /** The home page's main query, listing {@code post} as its global post. */
    static MainQuery home(PostSnapshot post) {
        return new MainQuery(
                List.of(post),
                1,
                1,
                0,
                0,
                Set.of("is_home"),
                Optional.empty(),
                Map.of(),
                Optional.of(post),
                "/",
                Map.of());
    }
}
