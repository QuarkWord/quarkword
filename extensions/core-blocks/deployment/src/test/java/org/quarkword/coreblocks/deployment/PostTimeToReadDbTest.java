package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-time-to-read} on both databases, with the values WordPress 7.1.3 gives for the same posts: the
 * words of the global post's shown content, as minutes at a reading speed or as a word count.
 */
class PostTimeToReadDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostTimeToReadDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    static final String OPEN = "<div class=\"wp-block-post-time-to-read\">";

    static final String PAGED_CONTENT = "<!-- wp:paragraph -->\n<p>Page one.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->\n\n"
            + "<!-- wp:paragraph -->\n<p>Page two words.</p>\n<!-- /wp:paragraph -->";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    private static String paragraph(int words) {
        return "<!-- wp:paragraph -->\n<p>" + "word ".repeat(words - 1) + "word</p>\n<!-- /wp:paragraph -->";
    }

    private PostSnapshot words(int count) throws Exception {
        return fixtures.create(PostFixtures.post(count + " words", paragraph(count)));
    }

    private static String div(String text) {
        return OPEN + text + "</div>";
    }

    @Test
    void rangeAndSingleAndWords() throws Exception {
        PostSnapshot post = words(500);
        assertThat(on(post, "<!-- wp:post-time-to-read /-->")).isEqualTo(div("2–3 minutes"));
        assertThat(
                        on(
                                post,
                                "<!-- wp:post-time-to-read {\"displayAsRange\":false} /-->"
                                        + "<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->"
                                        + "<!-- wp:post-time-to-read {\"displayAsRange\":false,\"averageReadingSpeed\":100} /-->"))
                .isEqualTo(div("3 minutes") + div("500 words") + div("5 minutes"));
        // the words mode ignores the range and the speed
        assertThat(on(
                        post,
                        "<!-- wp:post-time-to-read {\"displayMode\":\"words\",\"displayAsRange\":false,"
                                + "\"averageReadingSpeed\":-1} /-->"))
                .isEqualTo(div("500 words"));
    }

    @Test
    void shortPost() throws Exception {
        PostSnapshot main = fixtures.create(PostFixtures.post("Main", PostContentDbTest.MAIN_CONTENT));
        assertThat(on(
                        main,
                        "<!-- wp:post-time-to-read /--><!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->"
                                + "<!-- wp:post-time-to-read {\"displayAsRange\":false} /-->"))
                .isEqualTo(div("1–2 minutes") + div("9 words") + div("1 minute"));
        // no words at all: one minute, bumped to a range of one to two
        PostSnapshot empty = fixtures.create(PostFixtures.post("Empty", ""));
        assertThat(on(
                        empty,
                        "<!-- wp:post-time-to-read /--><!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->"
                                + "<!-- wp:post-time-to-read {\"displayAsRange\":false} /-->"))
                .isEqualTo(div("1–2 minutes") + div("0 words") + div("1 minute"));
    }

    @Test
    void speedZeroUsesTheDefault() throws Exception {
        PostSnapshot post = words(500);
        // every speed PHP reads as zero: WordPress stops the page with a division by zero
        for (String speed :
                new String[] {"0", "0.0", "-0.0", "\"0\"", "\"0.0\"", "\" 0\"", "\"-0\"", "1e-400", "\"1e-400\""}) {
            assertThat(on(post, "<!-- wp:post-time-to-read {\"averageReadingSpeed\":" + speed + "} /-->"))
                    .as(speed)
                    .isEqualTo(div("2–3 minutes"));
            assertThat(on(
                            post,
                            "<!-- wp:post-time-to-read {\"displayAsRange\":false,\"averageReadingSpeed\":" + speed
                                    + "} /-->"))
                    .as(speed)
                    .isEqualTo(div("3 minutes"));
        }
    }

    @Test
    void speedsAsPhpReadsThem() throws Exception {
        PostSnapshot post = words(500);
        // numeric texts, with white space, a sign, an exponent or a fraction
        assertThat(single(post, "\" 100\"")).isEqualTo(div("5 minutes"));
        assertThat(single(post, "\"100 \"")).isEqualTo(div("5 minutes"));
        assertThat(single(post, "\"1e2\"")).isEqualTo(div("5 minutes"));
        assertThat(single(post, "\"+50\"")).isEqualTo(div("10 minutes"));
        assertThat(single(post, "\".5\"")).isEqualTo(div("1000 minutes"));
        assertThat(single(post, "2.5")).isEqualTo(div("200 minutes"));
        // negative minutes and minutes rounding to 0 are clamped to one
        assertThat(single(post, "-189")).isEqualTo(div("1 minute"));
        assertThat(range(post, "-189")).isEqualTo(div("1–2 minutes"));
        assertThat(single(post, "1e300")).isEqualTo(div("1 minute"));
        assertThat(range(post, "\"1e400\"")).isEqualTo(div("1–2 minutes"));
        // many minutes are printed without a thousands separator
        assertThat(single(post, "0.1")).isEqualTo(div("5000 minutes"));
        assertThat(range(post, "1e-10")).isEqualTo(div("4000000000000–6000000000000 minutes"));
        // minutes beyond the integer range: none, so one
        assertThat(single(post, "1e-300")).isEqualTo(div("1 minute"));
        assertThat(range(post, "5e-324")).isEqualTo(div("1–2 minutes"));
        // values the schema refuses take the default 189
        for (String speed : new String[] {"true", "false", "\"abc\"", "\"\"", "null", "[]", "{}", "\"0x1A\""}) {
            assertThat(single(post, speed)).as(speed).isEqualTo(div("3 minutes"));
        }
    }

    @Test
    void halvesRoundAwayFromZeroAfterTheFactor() throws Exception {
        PostSnapshot post = words(500);
        // 500 / 400 × 1.2 is 1.5, and 500 / 48 × 1.2 is 12.5 less a rounding error
        assertThat(range(post, "400")).isEqualTo(div("1–2 minutes"));
        assertThat(range(post, "48")).isEqualTo(div("8–12 minutes"));
        assertThat(range(post, "133.33333333333334")).isEqualTo(div("3–4 minutes"));
    }

    @Test
    void unknownModeEmptyDiv() throws Exception {
        PostSnapshot post = words(500);
        for (String mode : new String[] {"x", "", "Time", "words ", "0", "words\\u0000"}) {
            assertThat(on(post, "<!-- wp:post-time-to-read {\"displayMode\":\"" + mode + "\"} /-->"))
                    .as(mode)
                    .isEqualTo(div(""));
        }
        // a mode the schema refuses is the default
        assertThat(on(post, "<!-- wp:post-time-to-read {\"displayMode\":5} /-->"))
                .isEqualTo(div("2–3 minutes"));
    }

    @Test
    void displayAsRangeAsPhpReadsIt() throws Exception {
        PostSnapshot post = words(500);
        for (String flag : new String[] {"false", "0", "\"0\""}) {
            assertThat(on(
                            post,
                            "<!-- wp:post-time-to-read {\"averageReadingSpeed\":100,\"displayAsRange\":" + flag
                                    + "} /-->"))
                    .as(flag)
                    .isEqualTo(div("5 minutes"));
        }
        // "false" is a truthy text; "" and "x" fail the boolean schema, so the default range applies
        for (String flag : new String[] {"\"false\"", "\"\"", "\"x\"", "2", "null"}) {
            assertThat(on(
                            post,
                            "<!-- wp:post-time-to-read {\"averageReadingSpeed\":100,\"displayAsRange\":" + flag
                                    + "} /-->"))
                    .as(flag)
                    .isEqualTo(div("4–6 minutes"));
        }
    }

    @Test
    void legacyAlignment() throws Exception {
        PostSnapshot post = words(500);
        assertThat(on(post, "<!-- wp:post-time-to-read {\"textAlign\":\"center\\\" x=\\\"y\"} /-->"))
                .isEqualTo("<div class=\"has-text-align-center&quot; x=&quot;y wp-block-post-time-to-read\">2–3"
                        + " minutes</div>");
        for (String align : new String[] {"\"\"", "\"0\"", "0", "null"}) {
            assertThat(on(post, "<!-- wp:post-time-to-read {\"textAlign\":" + align + "} /-->"))
                    .as(align)
                    .isEqualTo(div("2–3 minutes"));
        }
    }

    @Test
    void protectedCountsTheForm() throws Exception {
        PostSnapshot locked = fixtures.create(
                PostFixtures.post("Locked", "<!-- wp:paragraph -->\n<p>Hidden words here.</p>\n<!-- /wp:paragraph -->")
                        .password("secret"));
        assertThat(on(locked, "<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->"))
                .isEqualTo(div("13 words"));
    }

    @Test
    void globalPostIsCounted() throws Exception {
        PostSnapshot global = words(500);
        PostSnapshot other = fixtures.create(PostFixtures.post("Main", PostContentDbTest.MAIN_CONTENT));
        // the context names another post, an id no post has, or junk: the global post's words are counted
        for (String id : new String[] {Long.toString(other.id().value()), "999999", "\"abc\"", "-3", "[1]"}) {
            JsonNode postId = JSON.readTree(id);
            String html = CoreRenders.inRequest(scope -> {
                        queries.set(singular(global, 1));
                        ObjectNode loopContext = JsonNodeFactory.instance.objectNode();
                        loopContext.set("postId", postId);
                        loopContext.put("postType", "post");
                        return scope.withPost(
                                Optional.of(global.renderPost()),
                                () -> renders.render(
                                        WpBlocks.parse("<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->")
                                                .get(0),
                                        loopContext,
                                        true));
                    })
                    .html();
            assertThat(html).as(id).isEqualTo(div("500 words"));
        }
    }

    @Test
    void noContextRendersNothing() throws Exception {
        PostSnapshot global = words(500);
        // no current post at all
        assertThat(CoreRenders.inRequest(scope -> render("<!-- wp:post-time-to-read /-->", OptionalLong.empty()))
                        .html())
                .isEmpty();
        // a global post, but a context without postId, or with a null one: nothing; 0 is set, so it counts
        assertThat(withContext(global, "{\"postType\":\"post\"}")).isEmpty();
        assertThat(withContext(global, "{\"postId\":null}")).isEmpty();
        assertThat(withContext(global, "{\"postId\":0}")).isEqualTo(div("500 words"));
    }

    /** The words block on {@code global}'s own page, in a block context given as JSON. */
    private String withContext(PostSnapshot global, String blockContext) throws Exception {
        ObjectNode context = (ObjectNode) JSON.readTree(blockContext);
        return CoreRenders.inRequest(scope -> {
                    queries.set(singular(global, 1));
                    return scope.withPost(
                            Optional.of(global.renderPost()),
                            () -> renders.render(
                                    WpBlocks.parse("<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->")
                                            .get(0),
                                    context,
                                    true));
                })
                .html();
    }

    @Test
    void pageOneOnly() throws Exception {
        PostSnapshot paged = fixtures.create(PostFixtures.post("Paged", PAGED_CONTENT));
        String markup = "<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->";
        assertThat(onPage(paged, 1, markup)).isEqualTo(div("2 words"));
        assertThat(onPage(paged, 2, markup)).isEqualTo(div("3 words"));
    }

    @Test
    void roundingBoundaries() throws Exception {
        String single = "<!-- wp:post-time-to-read {\"displayAsRange\":false} /-->";
        String both = single + "<!-- wp:post-time-to-read /-->";
        assertThat(on(words(94), both)).isEqualTo(div("1 minute") + div("1–2 minutes"));
        assertThat(on(words(283), both)).isEqualTo(div("1 minute") + div("1–2 minutes"));
        assertThat(on(words(284), both)).isEqualTo(div("2 minutes") + div("1–2 minutes"));
        assertThat(on(words(472), both)).isEqualTo(div("2 minutes") + div("2–3 minutes"));
        assertThat(on(words(473), both)).isEqualTo(div("3 minutes") + div("2–3 minutes"));
        // the word count takes a thousands separator; the minutes do not
        assertThat(on(
                        words(1234),
                        "<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->"
                                + "<!-- wp:post-time-to-read {\"averageReadingSpeed\":100} /-->"))
                .isEqualTo(div("1,234 words") + div("10–15 minutes"));
    }

    private String single(PostSnapshot post, String speed) {
        return on(
                post,
                "<!-- wp:post-time-to-read {\"displayAsRange\":false,\"averageReadingSpeed\":" + speed + "} /-->");
    }

    private String range(PostSnapshot post, String speed) {
        return on(post, "<!-- wp:post-time-to-read {\"averageReadingSpeed\":" + speed + "} /-->");
    }

    /** {@code markup} rendered on {@code post}'s own page, with the post as the current post and the context's. */
    private String on(PostSnapshot post, String markup) {
        return onPage(post, 1, markup);
    }

    /** {@link #on} on content page {@code page} of the post's own page. */
    private String onPage(PostSnapshot post, int page, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(singular(post, page));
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
}
