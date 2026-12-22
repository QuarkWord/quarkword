package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * {@code wp_filter_content_tags} against WordPress 7.1.3's answers (the t9-* cases and the probed
 * quirks), recorded with the render driver's {@code content_tags} on the CC section 0 fixtures: in the loop of P4
 * unless a case says otherwise, each case on a fresh request scope. The attachments come from
 * {@link FixtureRenderMedia}.
 */
class ContentTagsTest {

    static final String U = "http://example.org/wp-content/uploads/2026/11/";

    static final String SRC_A1_300 = U + "photo-300x200.jpg 300w, " + U + "photo-1024x683.jpg 1024w, " + U
            + "photo-768x512.jpg 768w, " + U + "photo-1536x1024.jpg 1536w, " + U + "photo-2048x1365.jpg 2048w";

    static final String SRC_A1_1024 = U + "photo-1024x683.jpg 1024w, " + U + "photo-300x200.jpg 300w, " + U
            + "photo-768x512.jpg 768w, " + U + "photo-1536x1024.jpg 1536w, " + U + "photo-2048x1365.jpg 2048w";

    static final String SRC_A1_FULL = U + "photo-scaled.jpg 2560w, " + SRC_A1_300;

    /** One call: the content, the hook it runs on (or the context of a direct call), the loop, the threshold. */
    record Case(String content, String context, boolean loop, int threshold, boolean lazy) {

        static Case of(String content) {
            return new Case(content, "the_content", true, ScopeContentMedia.DEFAULT_THRESHOLD, true);
        }

        Case outsideTheLoop() {
            return new Case(content, context, false, threshold, lazy);
        }

        Case in(String hook) {
            return new Case(content, hook, loop, threshold, lazy);
        }

        Case directly(String givenContext) {
            return new Case(content, givenContext, loop, threshold, lazy);
        }

        Case threshold(int n) {
            return new Case(content, context, loop, n, lazy);
        }

        Case withoutLazyLoading() {
            return new Case(content, context, loop, threshold, false);
        }
    }

    /** A render context in the main loop or not, for post 7 (P4). */
    record Ctx(boolean mainLoop) implements RenderContext {

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }

        @Override
        public Optional<RenderPost> post() {
            return Optional.of(TestBlocks.post(7, "post"));
        }
    }

    static String run(Case c) {
        return run(new RequestRenderScope(false, c.threshold()), c, FixtureRenderMedia.standard());
    }

    static String run(RequestRenderScope scope, Case c, RenderMedia media) {
        ContentTags tags = new ContentTags(media, new LoadingOptimization(c.lazy()));
        return ScopeAccess.runIn(scope, () -> tags.filter(c.content(), c.context(), new Ctx(c.loop())));
    }

    @Test
    void attachmentImagesGetSrcsetAndSizes() {
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" />")))
                .as("t9-g161")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-1024x683.jpg\" alt=\"\" width=\"1024\" height=\"683\" class=\"wp-image-9\" />")))
                .as("t9-g162")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-1024x683.jpg\" alt=\"\" width=\"1024\" height=\"683\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-scaled.jpg\" alt=\"\" width=\"2560\" height=\"1707\" class=\"wp-image-9\" />")))
                .as("t9-g163")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-scaled.jpg\" alt=\"\" width=\"2560\" height=\"1707\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_FULL + "\" sizes=\"(max-width: 2560px) 100vw, 2560px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo.jpg\" alt=\"\" width=\"2560\" height=\"1707\" class=\"wp-image-9\" />")))
                .as("t9-g164")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo.jpg\" alt=\"\" width=\"2560\" height=\"1707\" class=\"wp-image-9\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-300x200.jpg?v=2\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" />")))
                .as("t9-g171")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg?v=2\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "other-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" />")))
                .as("t9-g172")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "other-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"300\" class=\"wp-image-9\" />")))
                .as("t9-g173")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"300\" class=\"wp-image-9\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-1024x683.jpg\" alt=\"\" width=\"600\" height=\"400\" class=\"wp-image-9\" />")))
                .as("t9-g174")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-1024x683.jpg\" alt=\"\" width=\"600\" height=\"400\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 600px) 100vw, 600px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "tall-200x300.png\" alt=\"\" width=\"200\" height=\"300\" class=\"wp-image-10\" />")))
                .as("t9-g175")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "tall-200x300.png\" alt=\"\" width=\"200\" height=\"300\" class=\"wp-image-10\" srcset=\"" + U
                        + "tall-200x300.png 200w, " + U + "tall-683x1024.png 683w, " + U + "tall-768x1152.png 768w, "
                        + U + "tall.png 800w\" sizes=\"(max-width: 200px) 100vw, 200px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "pic-768x512.webp\" alt=\"\" width=\"768\" height=\"512\" class=\"wp-image-11\" />")))
                .as("t9-g176")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "pic-768x512.webp\" alt=\"\" width=\"768\" height=\"512\" class=\"wp-image-11\" srcset=\"" + U
                        + "pic-768x512.webp 768w, " + U + "pic-300x200.webp 300w, " + U + "pic-1024x683.webp 1024w, "
                        + U + "pic.webp 1200w\" sizes=\"(max-width: 768px) 100vw, 768px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "anim.gif\" alt=\"\" width=\"600\" height=\"400\" class=\"wp-image-12\" />")))
                .as("t9-g177")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "anim.gif\" alt=\"\" width=\"600\" height=\"400\" class=\"wp-image-12\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "anim-300x200.gif\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-12\" />")))
                .as("t9-g177")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "anim-300x200.gif\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-12\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "edit-e1700000000000-300x150.jpg\" width=\"300\" height=\"150\" class=\"wp-image-15\">")))
                .as("t9-g178")
                .isEqualTo("<img decoding=\"async\" src=\"" + U
                        + "edit-e1700000000000-300x150.jpg\" width=\"300\" height=\"150\" class=\"wp-image-15\" srcset=\""
                        + U + "edit-e1700000000000-300x150.jpg 300w, " + U
                        + "edit-e1700000000000.jpg 1000w\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "edit-1000x500-old.jpg\" width=\"1000\" height=\"500\" class=\"wp-image-15\">")))
                .as("t9-g179")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "edit-1000x500-old.jpg\" width=\"1000\" height=\"500\" class=\"wp-image-15\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://example.org/wp-content/uploads/old/my image-1-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-18\">")))
                .as("t9-g181")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/wp-content/uploads/old/my image-1-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-18\" srcset=\"http://example.org/wp-content/uploads/old/my%20image-1-300x200.jpg 300w, http://example.org/wp-content/uploads/old/my%20image-1.jpg 900w\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "huge-1024x512.jpg\" alt=\"\" width=\"1024\" height=\"512\" class=\"wp-image-19\" />")))
                .as("t9-g182")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "huge-1024x512.jpg\" alt=\"\" width=\"1024\" height=\"512\" class=\"wp-image-19\" srcset=\""
                        + U + "huge-1024x512.jpg 1024w, " + U
                        + "huge-300x150.jpg 300w\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "huge-2560x1280.jpg\" alt=\"\" width=\"2560\" height=\"1280\" class=\"wp-image-19\" />")))
                .as("t9-g183")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "huge-2560x1280.jpg\" alt=\"\" width=\"2560\" height=\"1280\" class=\"wp-image-19\" srcset=\""
                        + U + "huge-2560x1280.jpg 2560w, " + U + "huge-300x150.jpg 300w, " + U
                        + "huge-1024x512.jpg 1024w\" sizes=\"(max-width: 2560px) 100vw, 2560px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" sizes=\"50vw\" class=\"wp-image-9\">")))
                .as("t9-g184")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" sizes=\"50vw\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_300 + "\" />");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"" + U
                                                + "photo-300x200.jpg\" width=\"300\" height=\"200\" srcset=\"a.jpg 1x\" class=\"wp-image-9\">")))
                .as("t9-g185")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" srcset=\"a.jpg 1x\" class=\"wp-image-9\">");
    }

    @Test
    void missingDimensionsComeFromTheFileName() {
        assertThat(run(Case.of("<img src=\"" + U + "photo-1024x683.jpg\" alt=\"\" class=\"wp-image-9\" />")))
                .as("t9-g165")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" width=\"1024\" height=\"683\" src=\"" + U
                        + "photo-1024x683.jpg\" alt=\"\" class=\"wp-image-9\" srcset=\"" + SRC_A1_1024
                        + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(run(Case.of("<img src=\"" + U + "photo-scaled.jpg\" alt=\"\" class=\"wp-image-9\" />")))
                .as("t9-g166")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" width=\"2560\" height=\"1707\" src=\"" + U
                        + "photo-scaled.jpg\" alt=\"\" class=\"wp-image-9\" srcset=\"" + SRC_A1_FULL
                        + "\" sizes=\"(max-width: 2560px) 100vw, 2560px\" />");
        assertThat(run(Case.of("<img src=\"" + U + "photo-1024x683.jpg\" width=\"512\" class=\"wp-image-9\">")))
                .as("t9-g167")
                .isEqualTo("<img decoding=\"async\" src=\"" + U
                        + "photo-1024x683.jpg\" width=\"512\" class=\"wp-image-9\" srcset=\"" + SRC_A1_1024
                        + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(run(Case.of("<img src=\"" + U + "photo-300x200.jpg\">")))
                .as("t9-g168")
                .isEqualTo("<img decoding=\"async\" src=\"" + U + "photo-300x200.jpg\">");
        assertThat(run(Case.of(
                        "<img src=\"" + U + "photo-1024x683.jpg\" style=\"width: 150px;\" class=\"wp-image-9\">")))
                .as("t9-g169")
                .isEqualTo("<img decoding=\"async\" width=\"150\" height=\"100\" src=\"" + U
                        + "photo-1024x683.jpg\" style=\"width: 150px;\" class=\"wp-image-9\" srcset=\"" + SRC_A1_1024
                        + "\" sizes=\"(max-width: 150px) 100vw, 150px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-1024x683.jpg\" style=\"width:150px; height:auto\" class=\"wp-image-9\">")))
                .as("t9-g170")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" width=\"1024\" height=\"683\" src=\"" + U
                        + "photo-1024x683.jpg\" style=\"width:150px; height:auto\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(run(Case.of("<img src=\"" + U + "tiny.jpg\" class=\"wp-image-16\">")))
                .as("t9-g180")
                .isEqualTo("<img decoding=\"async\" width=\"100\" height=\"80\" src=\"" + U
                        + "tiny.jpg\" class=\"wp-image-16\">");
    }

    @Test
    void attachmentIdsAreReadFromTheRawTag() {
        assertThat(run(Case.of("<img src=\"" + U + "photo-300x200.jpg\" width=\"300\" height=\"200\">")))
                .as("t9-g186")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\">");
        assertThat(run(Case.of(
                        "<img src=\"" + U + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"WP-IMAGE-9\">")))
                .as("t9-g187")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"WP-IMAGE-9\" srcset=\"" + SRC_A1_300
                        + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of(
                        "<img src=\"" + U + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-0\">")))
                .as("t9-g188")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-0\">");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-99999\">")))
                .as("t9-g188")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-99999\">");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-300x200.jpg\" alt=\"see wp-image-9\" width=\"300\" height=\"200\">")))
                .as("t9-g189")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" alt=\"see wp-image-9\" width=\"300\" height=\"200\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
    }

    @Test
    void probesNeedASpaceAndDoubleQuotes() {
        assertThat(run(Case.of("<img src='" + U + "photo-300x200.jpg' width='300' height='200' class='wp-image-9'>")))
                .as("t9-g190")
                .isEqualTo("<img src='" + U + "photo-300x200.jpg' width='300' height='200' class='wp-image-9'>");
        assertThat(run(Case.of(
                        "<img src=\"" + U + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-9\">")))
                .as("t9-g191")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\"" + SRC_A1_300
                        + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<IMG src=\"" + U + "photo-300x200.jpg\" width=\"300\" height=\"200\">")))
                .as("t9-g192")
                .isEqualTo("<IMG src=\"" + U + "photo-300x200.jpg\" width=\"300\" height=\"200\">");
        assertThat(run(Case.of("<img/src=\"x.jpg\" width=\"300\" height=\"200\">")))
                .as("t9-g193")
                .isEqualTo("<img/src=\"x.jpg\" width=\"300\" height=\"200\">");
        assertThat(run(Case.of("<img\nsrc=\"" + U
                        + "photo-300x200.jpg\"\nwidth=\"300\" height=\"200\" class=\"wp-image-9\">")))
                .as("t9-g194")
                .isEqualTo(
                        "<img\nsrc=\"" + U + "photo-300x200.jpg\"\nwidth=\"300\" height=\"200\" class=\"wp-image-9\">");
        assertThat(run(Case.of("<img data-src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g215")
                .isEqualTo("<img data-src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">");
    }

    @Test
    void loadingFollowsTheCountAndTheSlot() {
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">\n<img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">\n<img src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\">\n<img src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\">\n<img src=\"http://e.org/5.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g195")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">\n<img decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">\n<img decoding=\"async\" src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\">\n<img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\">\n<img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/5.jpg\" width=\"400\" height=\"300\">");
        assertThat(run(Case.of(
                                "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">")
                        .threshold(1)))
                .as("t9-g196")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/s.jpg\" width=\"100\" height=\"100\">\n<img src=\"http://e.org/b.jpg\" width=\"400\" height=\"300\">\n<img src=\"http://e.org/c.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g197")
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/s.jpg\" width=\"100\" height=\"100\">\n<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/b.jpg\" width=\"400\" height=\"300\">\n<img decoding=\"async\" src=\"http://e.org/c.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/s.jpg\" width=\"250\" height=\"200\"><img src=\"http://e.org/b.jpg\" width=\"249\" height=\"200\">")))
                .as("t9-g198")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/s.jpg\" width=\"250\" height=\"200\"><img decoding=\"async\" src=\"http://e.org/b.jpg\" width=\"249\" height=\"200\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" fetchpriority=\"low\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g199")
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" fetchpriority=\"low\"><img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" loading=\"lazy\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/5.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g200")
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" loading=\"lazy\"><img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\"><img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/5.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" loading=\"eager\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g201")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" loading=\"eager\"><img decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\" fetchpriority=\"high\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g202")
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\" fetchpriority=\"high\"><img decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" fetchpriority=\"auto\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g202")
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" fetchpriority=\"auto\"><img decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">");
        assertThat(run(Case.of("<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" decoding=\"sync\">")))
                .as("t9-g203")
                .isEqualTo(
                        "<img fetchpriority=\"high\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" decoding=\"sync\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g204")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\"><img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" loading=\"lazy\" fetchpriority=\"high\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">")))
                .as("t9-g216")
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\" loading=\"lazy\" fetchpriority=\"high\"><img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<p><img src=\"http://e.org/p1.jpg\" width=\"800\" height=\"600\"></p>\n<p><img src=\"http://e.org/p2.jpg\" width=\"800\" height=\"600\"></p>\n<p><img src=\"http://e.org/p3.jpg\" width=\"800\" height=\"600\"></p>\n<p><img src=\"http://e.org/p4.jpg\" width=\"800\" height=\"600\"></p>\n<p><img src=\"http://e.org/p5.jpg\" width=\"800\" height=\"600\"></p>\n")))
                .as("t9-g233")
                .isEqualTo(
                        "<p><img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/p1.jpg\" width=\"800\" height=\"600\"></p>\n<p><img decoding=\"async\" src=\"http://e.org/p2.jpg\" width=\"800\" height=\"600\"></p>\n<p><img decoding=\"async\" src=\"http://e.org/p3.jpg\" width=\"800\" height=\"600\"></p>\n<p><img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/p4.jpg\" width=\"800\" height=\"600\"></p>\n<p><img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/p5.jpg\" width=\"800\" height=\"600\"></p>\n");
    }

    @Test
    void iframesAndContexts() {
        assertThat(
                        run(
                                Case.of(
                                        "<iframe src=\"https://e.org/a\" width=\"560\" height=\"315\"></iframe><iframe src=\"https://e.org/b\" width=\"560\" height=\"315\"></iframe><img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><iframe src=\"https://e.org/c\" width=\"560\" height=\"315\"></iframe><iframe src=\"https://e.org/d\"></iframe>")))
                .as("t9-g205")
                .isEqualTo(
                        "<iframe src=\"https://e.org/a\" width=\"560\" height=\"315\"></iframe><iframe src=\"https://e.org/b\" width=\"560\" height=\"315\"></iframe><img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><iframe loading=\"lazy\" src=\"https://e.org/c\" width=\"560\" height=\"315\"></iframe><iframe src=\"https://e.org/d\"></iframe>");
        assertThat(run(Case.of(
                        "<iframe src=\"https://e.org/a\" width=\"560\" height=\"315\" loading=\"eager\"></iframe>")))
                .as("t9-g206")
                .isEqualTo("<iframe src=\"https://e.org/a\" width=\"560\" height=\"315\" loading=\"eager\"></iframe>");
        assertThat(run(Case.of(
                                "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><iframe src=\"https://e.org/a\" width=\"560\" height=\"315\"></iframe><img src=\""
                                        + U
                                        + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" />")
                        .outsideTheLoop()))
                .as("t9-g207")
                .isEqualTo(
                        "<img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><iframe loading=\"lazy\" src=\"https://e.org/a\" width=\"560\" height=\"315\"></iframe><img loading=\"lazy\" decoding=\"async\" src=\""
                                + U
                                + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\""
                                + SRC_A1_300 + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of(
                        "<img src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img src=\""
                                + U
                                + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" />")))
                .as("t9-g208")
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img decoding=\"async\" src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img decoding=\"async\" src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img fetchpriority=\"high\" decoding=\"async\" src=\""
                                + U
                                + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\""
                                + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">")
                        .outsideTheLoop()
                        .in("widget_block_content")))
                .as("t9-g209")
                .isEqualTo(
                        "<img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">");
        assertThat(run(Case.of(
                                "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><iframe src=\"https://e.org/a\" width=\"5\" height=\"5\"></iframe><img src=\""
                                        + U
                                        + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" />")
                        .outsideTheLoop()
                        .directly("template")))
                .as("t9-g210")
                .isEqualTo(
                        "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><iframe src=\"https://e.org/a\" width=\"5\" height=\"5\"></iframe><img src=\""
                                + U
                                + "photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\""
                                + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of(
                                "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\"><img src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\"><iframe src=\"https://e.org/a\" width=\"5\" height=\"5\"></iframe>")
                        .withoutLazyLoading()))
                .as("t9-g211")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\"><iframe src=\"https://e.org/a\" width=\"5\" height=\"5\"></iframe>");
    }

    @Test
    void theCountAndTheSlotLastForTheRequest() {
        // two the_content calls in one request, two images each: the 4th image overall is lazy
        RequestRenderScope scope = new RequestRenderScope();
        RenderMedia media = FixtureRenderMedia.standard();
        assertThat(run(
                        scope,
                        Case.of("<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">"
                                + "<img src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">"),
                        media))
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"http://e.org/2.jpg\" width=\"400\" height=\"300\">");
        assertThat(run(
                        scope,
                        Case.of("<img src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\">"
                                + "<img src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\">"),
                        media))
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\"><img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\">");
        assertThat(scope.contentMedia().count()).isEqualTo(4);
        assertThat(scope.contentMedia().prioritySlotUsed()).isTrue();
    }

    @Test
    void restIsOutsideTheLoop() {
        // REST's content.rendered: every image lazy, none with fetchpriority, no attachment 5
        TestChain chain =
                TestChain.builder().contentTags(FixtureRenderMedia.standard()).build();
        RenderContext rest = new Ctx(false);
        assertThat(ScopeAccess.run(() -> chain.run(
                        "<img src=\"http://example.test/wp-content/uploads/a.jpg\" width=\"300\" height=\"200\""
                                + " class=\"wp-image-5\">",
                        rest)))
                .isEqualTo(
                        "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.test/wp-content/uploads/a.jpg\" width=\"300\" height=\"200\" class=\"wp-image-5\"></p>\n");
        assertThat(run(Case.of("<p><img src=\"http://example.test/a.jpg\" width=\"300\" height=\"200\""
                                + " class=\"wp-image-5\"></p>\n<p><img src=\"http://example.test/b.jpg\" width=\"300\""
                                + " height=\"200\"></p>\n<p><img src=\"http://example.test/c.jpg\" width=\"300\""
                                + " height=\"200\"></p>\n<p><img src=\"http://example.test/d.jpg\" width=\"300\""
                                + " height=\"200\"></p>\n<p><img src=\"http://example.test/e.jpg\" width=\"1300\""
                                + " height=\"900\"></p>\n")
                        .outsideTheLoop()))
                .isEqualTo(
                        "<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.test/a.jpg\" width=\"300\" height=\"200\" class=\"wp-image-5\"></p>\n<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.test/b.jpg\" width=\"300\" height=\"200\"></p>\n<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.test/c.jpg\" width=\"300\" height=\"200\"></p>\n<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.test/d.jpg\" width=\"300\" height=\"200\"></p>\n<p><img loading=\"lazy\" decoding=\"async\" src=\"http://example.test/e.jpg\" width=\"1300\" height=\"900\"></p>\n");
    }

    @Test
    void nonBmpAltAndSrcKeepTheirBytes() {
        // an emoji in the src's query and the alt, a non-ASCII letter, a backslash escape and
        // character references come out as they went in
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"" + U
                                                + "photo-300x200.jpg?q=\uD83D\uDE00\" alt=\"\uD83D\uDE00 caf\u00E9 \\u00e9 &amp; &#x1F600;\" width=\"300\" height=\"200\" class=\"wp-image-9\">")))
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg?q=\uD83D\uDE00\" alt=\"\uD83D\uDE00 caf\u00E9 \\u00e9 &amp; &#x1F600;\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
    }

    @Test
    void theExcerptIsFilteredLikeTheContent() {
        assertThat(run(Case.of("<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">")
                        .in("the_excerpt")))
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">");
        // the_excerpt in the loop, with content tags at priority 12
        TestChain chain =
                TestChain.builder().contentTags(FixtureRenderMedia.standard()).build();
        TestExcerpts excerpts =
                TestExcerpts.of(chain, new ContentTags(FixtureRenderMedia.standard(), new LoadingOptimization(true)));
        String excerpt =
                "An excerpt with \"quotes\" & <img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"> :) [gallery]";
        assertThat(ScopeAccess.run(() -> excerpts.theExcerpt(excerpt, new Ctx(true))))
                .isEqualTo(
                        "<p>An excerpt with &#8220;quotes&#8221; &#038; <img fetchpriority=\"high\" decoding=\"async\""
                                + " src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\"> \uD83D\uDE42 [gallery]</p>\n");
    }

    @Test
    void quirksFollowWordPress() {
        assertThat(
                        run(
                                Case.of(
                                        "<img\u000B src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img\u000C src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img\r src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img\n src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img\t src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img\u00A0 src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">")))
                .isEqualTo(
                        "<img decoding=\"async\"\u000B src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img decoding=\"async\"\u000C src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img decoding=\"async\"\r src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img loading=\"lazy\" decoding=\"async\"\n src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img loading=\"lazy\" decoding=\"async\"\t src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">|<img\u00A0 src=\"http://e.org/1.jpg\" width=\"40\" height=\"30\">");
        assertThat(run(Case.of("<img alt=\"<img\" src=\"x\" width=\"400\" height=\"300\">")))
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" alt=\"<img fetchpriority=\"high\" decoding=\"async\"\" src=\"x\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img alt=\"<img src=x\" src=\"x\" width=\"400\" height=\"300\"><img src=x\" src=\"x\" width=\"400\" height=\"300\">")))
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" alt=\"<img fetchpriority=\"high\" decoding=\"async\" src=x\" src=\"x\" width=\"400\" height=\"300\"><img decoding=\"async\" src=x\" src=\"x\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=x\" src=\"x\" width=\"400\" height=\"300\"><img alt=\"<img src=x\" src=\"x\" width=\"400\" height=\"300\">")))
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=x\" src=\"x\" width=\"400\" height=\"300\"><img alt=\"<img fetchpriority=\"high\" decoding=\"async\" src=x\" src=\"x\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img data-src=\"x\" width=\"400\" height=\"300\"><img src=\"b\" width=\"400\" height=\"300\">")))
                .isEqualTo(
                        "<img data-src=\"x\" width=\"400\" height=\"300\"><img decoding=\"async\" src=\"b\" width=\"400\" height=\"300\">");
        assertThat(run(Case.of("<img src=\"a\" width='400' height='300'><img src=\"b\" width=\"400\" height=\"300\">")))
                .isEqualTo(
                        "<img decoding=\"async\" src=\"a\" width='400' height='300'><img decoding=\"async\" src=\"b\" width=\"400\" height=\"300\">");
        assertThat(run(Case.of(
                                "<img src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img src=\"1\" width=\"1\" height=\"1\" loading=\"lazy\" sizes=\"  Auto  ,x\">|<img src=\"2\" width=\"1\" height=\"1\" loading=\"lazy\" sizes=\"autox\">|<img src=\"3\" width=\"1\" height=\"1\" loading=\"lazy\" sizes>|<img src=\"4\" width=\"1\" height=\"1\" loading=\"lazy\" sizes=\"\">|<img src=\"5\" width=\"\" height=\"1\" loading=\"lazy\" sizes=\"x\">|<img src=\"6\" width=\"1\" height=\"1\" loading=\"&#108;azy\" sizes=\"x\">")
                        .outsideTheLoop()))
                .isEqualTo(
                        "<img loading=\"lazy\" decoding=\"async\" src=\"http://e.org/x.jpg\" width=\"40\" height=\"30\"><img decoding=\"async\" src=\"1\" width=\"1\" height=\"1\" loading=\"lazy\" sizes=\"  Auto  ,x\">|<img decoding=\"async\" src=\"2\" width=\"1\" height=\"1\" loading=\"lazy\" sizes=\"auto, autox\">|<img decoding=\"async\" src=\"3\" width=\"1\" height=\"1\" loading=\"lazy\" sizes>|<img decoding=\"async\" src=\"4\" width=\"1\" height=\"1\" loading=\"lazy\" sizes=\"auto, \">|<img decoding=\"async\" src=\"5\" width=\"\" height=\"1\" loading=\"lazy\" sizes=\"x\">|<img loading=\"lazy\" decoding=\"async\" src=\"6\" width=\"1\" height=\"1\" loading=\"&#108;azy\" sizes=\"auto, x\">");
        assertThat(run(Case.of("<img data-src=\"" + U + "photo-1024x683.jpg\" alt=\"\" class=\"wp-image-9\" />")))
                .isEqualTo("<img width=\"1024\" height=\"683\" data-src=\"" + U
                        + "photo-1024x683.jpg\" alt=\"\" class=\"wp-image-9\" srcset=\"" + SRC_A1_1024
                        + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"1\" width=\"400\" height=\"300\" loading=\"LAZY\"><img src=\"2\" width=\"400\" height=\"300\" loading='lazy'><img src=\"3\" width=\"400\" height=\"300\" loading=lazy><img src=\"4\" width=\"400\" height=\"300\" loading=\"la-zy\"><img src=\"5\" width=\"400\" height=\"300\" LOADING=\"lazy\"><img src=\"6\" width=\"400\" height=\"300\">")))
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"1\" width=\"400\" height=\"300\" loading=\"LAZY\"><img decoding=\"async\" src=\"2\" width=\"400\" height=\"300\" loading='lazy'><img decoding=\"async\" src=\"3\" width=\"400\" height=\"300\" loading=lazy><img decoding=\"async\" src=\"4\" width=\"400\" height=\"300\" loading=\"la-zy\"><img decoding=\"async\" src=\"5\" width=\"400\" height=\"300\" LOADING=\"lazy\"><img loading=\"lazy\" decoding=\"async\" src=\"6\" width=\"400\" height=\"300\">");
        assertThat(
                        run(
                                Case.of(
                                        "<img src=\"1\" width=\"400\" height=\"300\" fetchpriority=\"HIGH\"><img src=\"2\" width=\"400\" height=\"300\" fetchpriority=\"bogus\"><img src=\"3\" width=\"400\" height=\"300\"><img src=\"4\" width=\"400\" height=\"300\" decoding=\"ASYNC\">")))
                .isEqualTo(
                        "<img decoding=\"async\" src=\"1\" width=\"400\" height=\"300\" fetchpriority=\"HIGH\"><img decoding=\"async\" src=\"2\" width=\"400\" height=\"300\" fetchpriority=\"bogus\"><img fetchpriority=\"high\" decoding=\"async\" src=\"3\" width=\"400\" height=\"300\"><img loading=\"lazy\" src=\"4\" width=\"400\" height=\"300\" decoding=\"ASYNC\">");
        assertThat(run(Case.of(
                                "<iframe title=\"<iframe\" src=\"https://e.org/a\" width=\"560\" height=\"315\"></iframe><iframe data-src=\"q\" width=\"5\" height=\"5\"></iframe><iframe src=\"q\" width=\"5\" height=\"5\" LOADING=\"x\"></iframe>")
                        .outsideTheLoop()))
                .isEqualTo(
                        "<iframe loading=\"lazy\" title=\"<iframe loading=\"lazy\"\" src=\"https://e.org/a\" width=\"560\" height=\"315\"></iframe><iframe data-src=\"q\" width=\"5\" height=\"5\"></iframe><iframe loading=\"lazy\" src=\"q\" width=\"5\" height=\"5\" LOADING=\"x\"></iframe>");
        assertThat(run(Case.of("<img\nalt=\"<img y\" src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-9\" / / >|<img src=\"" + U
                        + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-9\"\t/>")))
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\"\nalt=\"<img fetchpriority=\"high\" decoding=\"async\" y\" src=\""
                                + U + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-9\" srcset=\""
                                + SRC_A1_300
                                + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />|<img decoding=\"async\" src=\"" + U
                                + "photo-300x200.jpg\" width=\"300\" height=\"200\" class=\"wp-image-9\"\t srcset=\""
                                + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-1024x683.jpg\" style=\"width:\t150px;\" class=\"wp-image-9\"><img src=\"" + U
                        + "photo-1024x683.jpg\" style=\"width: 0px;\" class=\"wp-image-9 a\"><img src=\"" + U
                        + "photo-1024x683.jpg\" style=\"x;width: 07px;\" class=\"wp-image-9 b\">")))
                .isEqualTo("<img decoding=\"async\" width=\"150\" height=\"100\" src=\"" + U
                        + "photo-1024x683.jpg\" style=\"width:\t150px;\" class=\"wp-image-9\" srcset=\"" + SRC_A1_1024
                        + "\" sizes=\"(max-width: 150px) 100vw, 150px\" /><img fetchpriority=\"high\" decoding=\"async\" width=\"1024\" height=\"683\" src=\""
                        + U + "photo-1024x683.jpg\" style=\"width: 0px;\" class=\"wp-image-9 a\" srcset=\""
                        + SRC_A1_1024
                        + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" /><img decoding=\"async\" width=\"1024\" height=\"683\" src=\""
                        + U + "photo-1024x683.jpg\" style=\"x;width: 07px;\" class=\"wp-image-9 b\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(run(Case.of("<img src=\"" + U + "photo-1024x683.jpg\" class=\"wp-image-009\"><img src=\"" + U
                        + "photo-1024x683.jpg\" class=\"wp-image-99999999999999999999999 wp-image-9\">")))
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" width=\"1024\" height=\"683\" src=\"" + U
                        + "photo-1024x683.jpg\" class=\"wp-image-009\" srcset=\"" + SRC_A1_1024
                        + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" /><img decoding=\"async\" src=\"" + U
                        + "photo-1024x683.jpg\" class=\"wp-image-99999999999999999999999 wp-image-9\">");
    }

    @Test
    void theFirstCallQueuesTheAutoSizesStyle() {
        RequestRenderScope scope = new RequestRenderScope();
        run(scope, Case.of("no media"), FixtureRenderMedia.standard());
        run(scope, Case.of("<img src=\"a\">"), FixtureRenderMedia.standard());
        assertThat(scope.assets().styles()).containsExactly(AssetCollector.AUTO_SIZES_HANDLE);
        assertThat(scope.assets().printStoredStyles())
                .isEqualTo("<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
                        + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
                        + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n</style>\n");
    }

    @Test
    void withoutMediaOnlyLoadingAttributesAreAdded() {
        // no media module: an attachment class finds nothing, the loading attributes still come
        assertThat(run(
                        new RequestRenderScope(),
                        Case.of("<img src=\"" + U + "photo-1024x683.jpg\" class=\"wp-image-9\">"
                                + "<img src=\"a\" width=\"400\" height=\"300\">"),
                        new NoRenderMedia()))
                .isEqualTo("<img decoding=\"async\" src=\"" + U + "photo-1024x683.jpg\" class=\"wp-image-9\">"
                        + "<img fetchpriority=\"high\" decoding=\"async\" src=\"a\" width=\"400\" height=\"300\">");
    }

    @Test
    void tagsAreFoundAsWordPressFindsThem() {
        assertThat(ContentTags.matches("<img >x<img  >y<img\tz>"))
                .extracting(m -> m.toString())
                .hasSize(2);
        assertThat(ContentTags.attachmentId("<img class=\"wp-image-x wp-IMAGE-12\">"))
                .isEqualTo(12);
        assertThat(ContentTags.attachmentId("<img class=\"wp-image-\u0661\">")).isZero();
        assertThat(ContentTags.attachmentId("<img class=\"wp-image-99999999999999999999\">"))
                .isEqualTo(Long.MAX_VALUE);
        assertThat(List.of(
                        ContentTags.startsWithAuto(" AUTO ,x"),
                        ContentTags.startsWithAuto("autox"),
                        ContentTags.startsWithAuto("\u000Bauto")))
                .containsExactly(true, false, false);
    }

    @Test
    void dimensionsAreReadAsWordPressReadsThem() {
        // a 0 width or height counts as missing, dimensions are 64-bit, and a style rescale to a 0 height still
        // writes the width (WordPress's answers)
        assertThat(
                        run(
                                new RequestRenderScope(),
                                Case.of("<img src=\"" + U
                                        + "flat-1000x10.jpg\" class=\"wp-image-9\" style=\"width:1px;\">"),
                                FixtureRenderMedia.standard()
                                        .withMetadata(
                                                Map.of(
                                                        9L,
                                                        json(
                                                                "{\"width\": 2560, \"height\": 1707, \"file\": \"2026/11/photo-scaled.jpg\", \"sizes\": {\"flat\": {\"file\": \"flat-1000x10.jpg\", \"width\": 1000, \"height\": 10, \"mime-type\": \"image/jpeg\"}, \"medium\": {\"file\": \"photo-300x200.jpg\", \"width\": 300, \"height\": 200, \"mime-type\": \"image/jpeg\"}}}")))))
                .as("p1-style-flat")
                .isEqualTo("<img decoding=\"async\" width=\"1\" src=\"" + U
                        + "flat-1000x10.jpg\" class=\"wp-image-9\" style=\"width:1px;\">");
        assertThat(run(Case.of(
                        "<img src=\"" + U + "photo-300x200.jpg\" class=\"wp-image-9\" width=\"0\" height=\"200\">")))
                .as("p2-width0")
                .isEqualTo("<img decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"wp-image-9\" width=\"0\" height=\"200\" srcset=\"" + SRC_A1_300
                        + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-1024x683.jpg\" class=\"wp-image-9\" width=\"99999999999\" height=\"66666666666\">")))
                .as("p3-hugedims")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-1024x683.jpg\" class=\"wp-image-9\" width=\"99999999999\" height=\"66666666666\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 99999999999px) 100vw, 99999999999px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-300x200.jpg\" class=\"wp-image-9\" style=\"width: 99999999999px;\">")))
                .as("p4-hugestyle")
                .isEqualTo(
                        "<img fetchpriority=\"high\" decoding=\"async\" width=\"99999999999\" height=\"66666666666\" src=\""
                                + U
                                + "photo-300x200.jpg\" class=\"wp-image-9\" style=\"width: 99999999999px;\" srcset=\""
                                + SRC_A1_300 + "\" sizes=\"(max-width: 99999999999px) 100vw, 99999999999px\" />");
        assertThat(run(Case.of(
                        "<img src=\"" + U + "photo-300x200.jpg\" class=\"wp-image-9\" width=\"300\" height=\"0\">")))
                .as("p6-height0")
                .isEqualTo("<img decoding=\"async\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"wp-image-9\" width=\"300\" height=\"0\" srcset=\"" + SRC_A1_300
                        + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(run(Case.of("<img src=\"" + U
                        + "photo-1024x683.jpg\" class=\"wp-image-9\" width=\"3000000000\" height=\"2000000000\">")))
                .as("p7-huge3billion")
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + U
                        + "photo-1024x683.jpg\" class=\"wp-image-9\" width=\"3000000000\" height=\"2000000000\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 3000000000px) 100vw, 3000000000px\" />");
    }

    private static JsonNode json(String text) {
        try {
            return OracleJson.MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
