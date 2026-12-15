package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * The loading attributes of the template part contexts ({@code template_part_<area>}), as WordPress 7.1.3 gives them
 * when the template-part block filters a database part's content on a classic theme: a header part's media are taken
 * as in the viewport wherever it renders, and a large header image counts towards the threshold; every other area
 * follows the loop. Each case is one request: the calls run in order on one scope, and the request's content-media
 * count follows each.
 */
class ContentTagsContextTest {

    private static final String H1 = img("h1", 800, 600);
    private static final String H2 = img("h2", 800, 600);

    private static String img(String name, int width, int height) {
        return "<img src=\"http://example.org/" + name + ".jpg\" width=\"" + width + "\" height=\"" + height
                + "\" alt=\"" + name + "\">";
    }

    /**
     * One filter call: the content, its context, whether it runs in the loop of the main query, and whether it runs
     * while {@code the_content}'s {@code do_blocks} step renders (a block filtering content of its own).
     */
    private record Call(String content, String context, boolean loop, boolean inTheContent) {

        Call(String content, String context, boolean loop) {
            this(content, context, loop, false);
        }

        Call duringTheContent() {
            return new Call(content, context, loop, true);
        }
    }

    private static Call header(String content, boolean loop) {
        return new Call("<p>" + content + "</p>", "template_part_header", loop);
    }

    private static Call part(String area, String content, boolean loop) {
        return new Call("<p>" + content + "</p>", "template_part_" + area, loop);
    }

    /** Each call's output, then the request's count. */
    private static List<String> request(Call... calls) {
        RequestRenderScope scope = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        ContentTags tags = new ContentTags(FixtureRenderMedia.standard(), new LoadingOptimization(true));
        List<String> out = new ArrayList<>();
        for (Call call : calls) {
            out.add(ScopeAccess.runIn(scope, () -> {
                Supplier<String> work =
                        () -> tags.filter(call.content(), call.context(), new ContentTagsTest.Ctx(call.loop()));
                return call.inTheContent() ? ContentPass.inTheContent(work) : work.get();
            }));
        }
        out.add("count " + scope.contentMedia().count());
        return out;
    }

    @Test
    void headerBeforeTheLoopAndTheOtherAreasOutsideIt() {
        // rendered before the main query, and again after it on the front page (not in the loop): the same output
        for (boolean ignored : new boolean[] {false, true}) {
            assertThat(request(
                            header(H1 + H2, false),
                            part("footer", img("f1", 800, 600), false),
                            part("uncategorized", img("u1", 800, 600), false),
                            part("navigation-overlay", img("o1", 800, 600), false)))
                    .containsExactly(
                            "<p><img fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/h1.jpg\""
                                    + " width=\"800\" height=\"600\" alt=\"h1\"><img decoding=\"async\""
                                    + " src=\"http://example.org/h2.jpg\" width=\"800\" height=\"600\" alt=\"h2\"></p>",
                            "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.org/f1.jpg\""
                                    + " width=\"800\" height=\"600\" alt=\"f1\"></p>",
                            "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.org/u1.jpg\""
                                    + " width=\"800\" height=\"600\" alt=\"u1\"></p>",
                            "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.org/o1.jpg\""
                                    + " width=\"800\" height=\"600\" alt=\"o1\"></p>",
                            "count 2");
        }
    }

    @Test
    void inTheLoopEveryAreaCounts() {
        // a single post, after the_post(): the header first, then the footer, the uncategorized and the overlay parts
        assertThat(request(
                        header(H1 + H2, true),
                        part("footer", img("f1", 800, 600), true),
                        part("uncategorized", img("u1", 800, 600), true),
                        part("navigation-overlay", img("o1", 800, 600), true)))
                .containsExactly(
                        "<p><img fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/h1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"h1\"><img decoding=\"async\""
                                + " src=\"http://example.org/h2.jpg\" width=\"800\" height=\"600\" alt=\"h2\"></p>",
                        "<p><img decoding=\"async\" src=\"http://example.org/f1.jpg\" width=\"800\" height=\"600\""
                                + " alt=\"f1\"></p>",
                        "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.org/u1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"u1\"></p>",
                        "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.org/o1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"o1\"></p>",
                        "count 5");
        // in the loop too, a small header image is not counted, so the footer's two images stay in the viewport
        assertThat(request(
                        header(img("s", 100, 100) + img("l", 800, 600), true),
                        part("footer", img("f1", 800, 600) + img("f2", 800, 600), true)))
                .containsExactly(
                        "<p><img decoding=\"async\" src=\"http://example.org/s.jpg\" width=\"100\" height=\"100\""
                                + " alt=\"s\"><img fetchpriority=\"high\" decoding=\"async\""
                                + " src=\"http://example.org/l.jpg\" width=\"800\" height=\"600\" alt=\"l\"></p>",
                        "<p><img decoding=\"async\" src=\"http://example.org/f1.jpg\" width=\"800\" height=\"600\""
                                + " alt=\"f1\"><img decoding=\"async\" src=\"http://example.org/f2.jpg\" width=\"800\""
                                + " height=\"600\" alt=\"f2\"></p>",
                        "count 3");
    }

    @Test
    void everyHeaderImageIsInTheViewportAndOnlyLargeOnesCount() {
        // four large images and a small one, then the footer, before the main query
        assertThat(request(
                        header(
                                img("m1", 800, 600)
                                        + img("m2", 800, 600)
                                        + img("m3", 800, 600)
                                        + img("m4", 800, 600)
                                        + img("m5", 100, 100),
                                false),
                        part("footer", img("f1", 800, 600), false)))
                .containsExactly(
                        "<p><img fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/m1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"m1\"><img decoding=\"async\""
                                + " src=\"http://example.org/m2.jpg\" width=\"800\" height=\"600\" alt=\"m2\"><img"
                                + " decoding=\"async\" src=\"http://example.org/m3.jpg\" width=\"800\" height=\"600\""
                                + " alt=\"m3\"><img decoding=\"async\" src=\"http://example.org/m4.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"m4\"><img decoding=\"async\""
                                + " src=\"http://example.org/m5.jpg\" width=\"100\" height=\"100\" alt=\"m5\"></p>",
                        "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.org/f1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"f1\"></p>",
                        "count 4");
        // a small image first leaves the slot to the next large one, and is not counted
        assertThat(request(header(img("s", 100, 100) + img("l", 800, 600) + img("l2", 800, 600), false)))
                .containsExactly(
                        "<p><img decoding=\"async\" src=\"http://example.org/s.jpg\" width=\"100\" height=\"100\""
                                + " alt=\"s\"><img fetchpriority=\"high\" decoding=\"async\""
                                + " src=\"http://example.org/l.jpg\" width=\"800\" height=\"600\" alt=\"l\"><img"
                                + " decoding=\"async\" src=\"http://example.org/l2.jpg\" width=\"800\" height=\"600\""
                                + " alt=\"l2\"></p>",
                        "count 2");
    }

    @Test
    void theHeaderAfterTheLoopsImagesStaysInTheViewport() {
        // a single post: the content's four images in the loop take the slot and the threshold, then the header
        // part's two are still in the viewport, without the slot, and count
        assertThat(request(
                        new Call(
                                "<p class=\"wp-block-paragraph\">" + img("c1", 800, 600) + img("c2", 800, 600)
                                        + img("c3", 800, 600) + img("c4", 800, 600) + "</p>",
                                "the_content",
                                true),
                        header(H1 + H2, true)))
                .containsExactly(
                        "<p class=\"wp-block-paragraph\"><img fetchpriority=\"high\" decoding=\"async\""
                                + " src=\"http://example.org/c1.jpg\" width=\"800\" height=\"600\" alt=\"c1\"><img"
                                + " decoding=\"async\" src=\"http://example.org/c2.jpg\" width=\"800\" height=\"600\""
                                + " alt=\"c2\"><img decoding=\"async\" src=\"http://example.org/c3.jpg\" width=\"800\""
                                + " height=\"600\" alt=\"c3\"><img loading=\"lazy\" decoding=\"async\""
                                + " src=\"http://example.org/c4.jpg\" width=\"800\" height=\"600\" alt=\"c4\"></p>",
                        "<p><img decoding=\"async\" src=\"http://example.org/h1.jpg\" width=\"800\" height=\"600\""
                                + " alt=\"h1\"><img decoding=\"async\" src=\"http://example.org/h2.jpg\" width=\"800\""
                                + " height=\"600\" alt=\"h2\"></p>",
                        "count 6");
    }

    @Test
    void givenAttributesIframesAndMissingDimensionsInTheHeader() {
        // an existing lazy and low decide and are not counted; the next image takes the slot; an iframe in the
        // header gets nothing and is not counted
        assertThat(request(header(
                        "<img src=\"http://example.org/a.jpg\" width=\"800\" height=\"600\" loading=\"lazy\""
                                + " alt=\"a\"><img src=\"http://example.org/b.jpg\" width=\"800\" height=\"600\""
                                + " fetchpriority=\"low\" alt=\"b\">" + img("c", 800, 600)
                                + "<iframe src=\"http://example.org/f\" width=\"800\" height=\"600\"></iframe>",
                        false)))
                .containsExactly(
                        "<p><img decoding=\"async\" src=\"http://example.org/a.jpg\" width=\"800\" height=\"600\""
                                + " loading=\"lazy\" alt=\"a\"><img decoding=\"async\""
                                + " src=\"http://example.org/b.jpg\" width=\"800\" height=\"600\" fetchpriority=\"low\""
                                + " alt=\"b\"><img fetchpriority=\"high\" decoding=\"async\""
                                + " src=\"http://example.org/c.jpg\" width=\"800\" height=\"600\" alt=\"c\"><iframe"
                                + " src=\"http://example.org/f\" width=\"800\" height=\"600\"></iframe></p>",
                        "count 1");
        // an iframe first, then an image, then a small iframe; a footer part's iframe outside the loop is lazy
        assertThat(request(
                        header(
                                "<iframe src=\"http://example.org/f\" width=\"800\" height=\"600\"></iframe>" + H1
                                        + "<iframe src=\"http://example.org/g\" width=\"10\" height=\"10\"></iframe>",
                                false),
                        part(
                                "footer",
                                "<iframe src=\"http://example.org/f\" width=\"800\" height=\"600\"></iframe>",
                                false)))
                .containsExactly(
                        "<p><iframe src=\"http://example.org/f\" width=\"800\" height=\"600\"></iframe><img"
                                + " fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/h1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"h1\"><iframe src=\"http://example.org/g\""
                                + " width=\"10\" height=\"10\"></iframe></p>",
                        "<p><iframe loading=\"lazy\" src=\"http://example.org/f\" width=\"800\" height=\"600\">"
                                + "</iframe></p>",
                        "count 1");
        // an image without dimensions gets only its decoding and is not counted
        assertThat(request(header("<img src=\"http://example.org/a.jpg\" alt=\"a\">" + img("b", 800, 600), false)))
                .containsExactly(
                        "<p><img decoding=\"async\" src=\"http://example.org/a.jpg\" alt=\"a\"><img"
                                + " fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/b.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"b\"></p>",
                        "count 1");
    }

    @Test
    void contentFilteredInAnotherContextWhileTheContentRunsIsLeftToTheContent() {
        // a single post: header, footer and uncategorized parts rendered by the content's blocks get nothing from their
        // own pass; the content's pass then decides every image in the loop, the small one counted too
        String header =
                "<header class=\"wp-block-template-part\"><p>" + H1 + H2 + img("h3", 100, 100) + "</p></header>";
        String footer = "<footer class=\"wp-block-template-part\"><p>" + img("f1", 800, 600) + "</p></footer>";
        String plain = "<div class=\"wp-block-template-part\"><p>" + img("u1", 800, 600) + "</p></div>";
        List<String> parts = request(
                new Call(header, "template_part_header", true).duringTheContent(),
                new Call(footer, "template_part_footer", true).duringTheContent(),
                new Call(plain, "template_part_uncategorized", true).duringTheContent());
        assertThat(parts).containsExactly(header, footer, plain, "count 0");
        assertThat(request(new Call(header + "[f]" + footer + "[u]" + plain, "the_content", true)))
                .containsExactly(
                        "<header class=\"wp-block-template-part\"><p><img fetchpriority=\"high\" decoding=\"async\""
                                + " src=\"http://example.org/h1.jpg\" width=\"800\" height=\"600\" alt=\"h1\"><img"
                                + " decoding=\"async\" src=\"http://example.org/h2.jpg\" width=\"800\" height=\"600\""
                                + " alt=\"h2\"><img decoding=\"async\" src=\"http://example.org/h3.jpg\" width=\"100\""
                                + " height=\"100\" alt=\"h3\"></p></header>[f]<footer class=\"wp-block-template-part\"><p><img"
                                + " loading=\"lazy\" decoding=\"async\" src=\"http://example.org/f1.jpg\" width=\"800\""
                                + " height=\"600\" alt=\"f1\"></p></footer>[u]<div class=\"wp-block-template-part\"><p><img"
                                + " loading=\"lazy\" decoding=\"async\" src=\"http://example.org/u1.jpg\" width=\"800\""
                                + " height=\"600\" alt=\"u1\"></p></div>",
                        "count 5");
        // an excerpt a block filters through the_excerpt: nothing while the content renders, its own attributes
        // (in the loop) outside it
        String excerpt = "<p>" + img("e1", 800, 600) + img("e2", 800, 600) + "</p>";
        assertThat(request(new Call(excerpt, "the_excerpt", true).duringTheContent()))
                .containsExactly(excerpt, "count 0");
        assertThat(request(new Call(excerpt, "the_excerpt", true)))
                .containsExactly(
                        "<p><img fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/e1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"e1\"><img decoding=\"async\""
                                + " src=\"http://example.org/e2.jpg\" width=\"800\" height=\"600\" alt=\"e2\"></p>",
                        "count 2");
        // the content's own pass, which runs after its do_blocks step, decides the excerpt's images and its own
        assertThat(request(new Call(
                        excerpt + "\n<p class=\"wp-block-paragraph\">" + img("c1", 800, 600) + "</p>",
                        "the_content",
                        true)))
                .containsExactly(
                        "<p><img fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/e1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"e1\"><img decoding=\"async\""
                                + " src=\"http://example.org/e2.jpg\" width=\"800\" height=\"600\" alt=\"e2\"></p>\n<p"
                                + " class=\"wp-block-paragraph\"><img decoding=\"async\" src=\"http://example.org/c1.jpg\""
                                + " width=\"800\" height=\"600\" alt=\"c1\"></p>",
                        "count 3");
        // the_content itself, nested in a block of the content (another post's content), is never another context
        assertThat(request(new Call(excerpt, "the_content", true).duringTheContent())
                        .get(1))
                .isEqualTo("count 2");
    }
}
