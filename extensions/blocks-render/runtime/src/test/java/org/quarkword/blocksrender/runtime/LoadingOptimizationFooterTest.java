package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;

/**
 * The loading attributes of media once a classic theme's page has started its footer, and those of the
 * {@code get_header_image_tag} context, as WordPress 7.1.3 answers {@code wp_get_loading_optimization_attributes} on
 * a page whose template calls {@code get_header}, maybe runs the main loop, then calls {@code get_footer}. Once the
 * footer has started, a medium outside the loop is lazy and not counted again, whether a loop ran or not (a missing
 * page runs none). The header image context takes a medium as in the viewport wherever it renders (before the header,
 * in the loop, after the footer) and counts it only at the priority pixel count, as a header template part does. Each
 * step shows the attributes, then the request's count.
 */
class LoadingOptimizationFooterTest {

    private static final String HEADER_IMAGE = "get_header_image_tag";

    private static final String ATTACHMENT = "wp_get_attachment_image";

    private final LoadingOptimization optimization = new LoadingOptimization(true);

    private static final RenderPost POST =
            new RenderPost(PostId.of(6), "post", "publish", Optional.empty(), "", "", "", Map.of());

    private static Map<String, String> size(int width, int height) {
        Map<String, String> attr = new LinkedHashMap<>();
        attr.put("width", Integer.toString(width));
        attr.put("height", Integer.toString(height));
        return attr;
    }

    /** One call in {@code scope}: the attributes, then the request's count. */
    private String call(RequestRenderScope scope, String tag, Map<String, String> attr, String context) {
        return ScopeAccess.runIn(scope, () -> {
            Map<String, String> attributes = optimization.attributes(tag, attr, context, scope.inTheLoop());
            return attributes + " " + scope.contentMedia().count();
        });
    }

    private String call(RequestRenderScope scope, String tag, int width, int height, String context) {
        return call(scope, tag, size(width, height), context);
    }

    /** The calls a page makes after {@code get_footer} has run: the header image, then five media, in order. */
    private List<String> afterTheFooter(RequestRenderScope scope) {
        scope.startFooter();
        scope.startFooter();
        return List.of(
                call(scope, "img", 1200, 300, HEADER_IMAGE),
                call(scope, "img", 800, 600, ATTACHMENT),
                call(scope, "img", 100, 100, ATTACHMENT),
                call(scope, "iframe", 800, 600, ATTACHMENT),
                call(scope, "img", 800, 600, "the_content"),
                call(scope, "img", 800, 600, "template_part_header"));
    }

    @Test
    void afterTheFooterStarts() {
        // a missing page: the header image before the header, the header's own, no loop, then the footer
        RequestRenderScope missing = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        List<String> out = new ArrayList<>();
        out.add(call(missing, "img", 1200, 300, HEADER_IMAGE));
        missing.startHeader();
        out.add(call(missing, "img", 1200, 300, HEADER_IMAGE));
        out.addAll(afterTheFooter(missing));
        assertThat(out)
                .containsExactly(
                        "{decoding=async, fetchpriority=high} 1",
                        "{decoding=async} 2",
                        "{decoding=async} 3",
                        "{decoding=async, loading=lazy} 3",
                        "{decoding=async, loading=lazy} 3",
                        "{loading=lazy} 3",
                        "{decoding=async, loading=lazy} 3",
                        "{decoding=async} 4");
        assertThat(missing.footerStarted()).isTrue();
        assertThat(missing.mainLoopStarted()).isFalse();

        // a single post: the same, with the main loop's featured image and content image before the footer
        RequestRenderScope single = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        List<String> page = new ArrayList<>();
        page.add(call(single, "img", 1200, 300, HEADER_IMAGE));
        single.startHeader();
        page.add(call(single, "img", 1200, 300, HEADER_IMAGE));
        single.withLoopPost(POST, LoopItem.mainLoop(), () -> {
            page.add(call(single, "img", 1200, 800, "the_post_thumbnail"));
            page.add(call(single, "img", 1024, 683, "the_content"));
            return null;
        });
        page.addAll(afterTheFooter(single));
        assertThat(page)
                .containsExactly(
                        "{decoding=async, fetchpriority=high} 1",
                        "{decoding=async} 2",
                        "{decoding=async} 3",
                        "{decoding=async, loading=lazy} 4",
                        "{decoding=async} 5",
                        "{decoding=async, loading=lazy} 5",
                        "{decoding=async, loading=lazy} 5",
                        "{loading=lazy} 5",
                        "{decoding=async, loading=lazy} 5",
                        "{decoding=async} 6");
    }

    @Test
    void headerImageContext() {
        // before the header has started
        RequestRenderScope before = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        assertThat(List.of(call(before, "img", 1200, 300, HEADER_IMAGE), call(before, "img", 100, 100, HEADER_IMAGE)))
                .containsExactly("{decoding=async, fetchpriority=high} 1", "{decoding=async} 1");

        // once the header has started on a missing page: an iframe counts by the same pixel rule
        RequestRenderScope missing = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        missing.startHeader();
        assertThat(List.of(
                        call(missing, "img", 1200, 300, HEADER_IMAGE),
                        call(missing, "img", 100, 100, HEADER_IMAGE),
                        call(missing, "iframe", 800, 600, HEADER_IMAGE)))
                .containsExactly("{decoding=async, fetchpriority=high} 1", "{decoding=async} 1", "{} 2");

        // in the main loop and at its end: still in the viewport and counted
        RequestRenderScope single = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        single.startHeader();
        List<String> out = new ArrayList<>();
        out.add(call(single, "img", 1200, 300, HEADER_IMAGE));
        single.withLoopPost(POST, LoopItem.mainLoop(), () -> {
            out.add(call(single, "img", 1200, 300, HEADER_IMAGE));
            out.add(call(single, "img", 1200, 800, "the_post_thumbnail"));
            out.add(call(single, "img", 1024, 683, "the_content"));
            return null;
        });
        out.add(call(single, "img", 1200, 300, HEADER_IMAGE));
        assertThat(out)
                .containsExactly(
                        "{decoding=async, fetchpriority=high} 1",
                        "{decoding=async} 2",
                        "{decoding=async} 3",
                        "{decoding=async, loading=lazy} 4",
                        "{decoding=async} 5");
    }

    @Test
    void headerImageContextWithGivenValues() {
        RequestRenderScope scope = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        scope.startHeader();
        assertThat(List.of(
                        call(scope, "img", given("loading", "lazy"), HEADER_IMAGE),
                        call(scope, "img", given("loading", "eager"), HEADER_IMAGE),
                        call(scope, "img", given("fetchpriority", "low"), HEADER_IMAGE),
                        call(scope, "img", given("fetchpriority", "auto"), HEADER_IMAGE)))
                .containsExactly(
                        "{decoding=async, loading=lazy} 0",
                        "{decoding=async, fetchpriority=high} 0",
                        "{decoding=async, fetchpriority=low} 0",
                        "{decoding=async, fetchpriority=auto} 0");

        // empty texts: an empty decoding is kept as given; an empty fetchpriority still counts the image
        RequestRenderScope texts = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        texts.startHeader();
        assertThat(List.of(
                        call(texts, "img", given("decoding", ""), HEADER_IMAGE),
                        call(texts, "img", given("loading", ""), HEADER_IMAGE),
                        call(texts, "img", given("fetchpriority", ""), HEADER_IMAGE),
                        call(texts, "img", given("decoding", "sync"), HEADER_IMAGE)))
                .containsExactly(
                        "{decoding=, fetchpriority=high} 1",
                        "{decoding=async} 1",
                        "{decoding=async} 2",
                        "{decoding=sync} 3");
    }

    /** A 1200 by 300 image with one attribute given. */
    private static Map<String, String> given(String name, String value) {
        Map<String, String> attr = size(1200, 300);
        attr.put(name, value);
        return attr;
    }
}
