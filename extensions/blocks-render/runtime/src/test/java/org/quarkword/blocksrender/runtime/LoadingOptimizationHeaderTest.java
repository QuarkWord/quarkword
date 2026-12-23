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
 * The loading attributes of media given them around a classic theme's header, as WordPress 7.1.3 answers
 * {@code wp_get_loading_optimization_attributes} on a page whose template calls {@code get_header}, then runs the main
 * loop: before the header a medium outside the loop is lazy; once the header has started and before the main loop
 * starts it is taken as in the viewport (a large image takes the high-priority slot and counts, a small one does not
 * count, an iframe counts by the same pixel rule, so one the content tags filter, handed over as 100 by 100, never
 * counts); in the loop the first media of the request are in the viewport; after the loop a medium
 * outside it is lazy again and is not counted. Each step shows the attributes, then the request's count.
 */
class LoadingOptimizationHeaderTest {

    private final LoadingOptimization optimization = new LoadingOptimization(true);

    private static Map<String, String> size(int width, int height) {
        Map<String, String> attr = new LinkedHashMap<>();
        attr.put("width", Integer.toString(width));
        attr.put("height", Integer.toString(height));
        return attr;
    }

    private static final RenderPost POST =
            new RenderPost(PostId.of(6), "post", "publish", Optional.empty(), "", "", "", Map.of());

    /** One call in {@code scope}: the attributes, then the request's count. */
    private String call(RequestRenderScope scope, String tag, int width, int height, String context) {
        return ScopeAccess.runIn(scope, () -> {
            Map<String, String> attributes =
                    optimization.attributes(tag, size(width, height), context, scope.inTheLoop());
            return attributes + " " + scope.contentMedia().count();
        });
    }

    @Test
    void aroundTheHeaderAndTheMainLoop() {
        RequestRenderScope scope = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        List<String> out = new ArrayList<>();
        out.add(call(scope, "img", 800, 600, "wp_get_attachment_image"));
        scope.startHeader();
        scope.startHeader();
        out.add(call(scope, "img", 800, 600, "wp_get_attachment_image"));
        scope.withLoopPost(POST, LoopItem.mainLoop(), () -> {
            out.add(call(scope, "img", 800, 600, "wp_get_attachment_image"));
            // the featured image, then the content's image, then the call at the end of the loop
            out.add(call(scope, "img", 1200, 800, "wp_get_attachment_image"));
            out.add(call(scope, "img", 1024, 683, "the_content"));
            out.add(call(scope, "img", 800, 600, "wp_get_attachment_image"));
            return null;
        });
        out.add(call(scope, "img", 800, 600, "wp_get_attachment_image"));
        assertThat(out)
                .containsExactly(
                        "{decoding=async, loading=lazy} 0",
                        "{decoding=async, fetchpriority=high} 1",
                        "{decoding=async} 2",
                        "{decoding=async} 3",
                        "{decoding=async, loading=lazy} 4",
                        "{decoding=async, loading=lazy} 5",
                        "{decoding=async, loading=lazy} 5");
        assertThat(scope.headerStarted()).isTrue();
        assertThat(scope.mainLoopStarted()).isTrue();
    }

    @Test
    void smallImagesAndIframesOnceTheHeaderStarted() {
        RequestRenderScope scope = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        scope.startHeader();
        assertThat(List.of(
                        call(scope, "img", 100, 100, "wp_get_attachment_image"),
                        call(scope, "iframe", 800, 600, "wp_get_attachment_image"),
                        call(scope, "img", 800, 600, "the_content")))
                .containsExactly("{decoding=async} 0", "{} 1", "{decoding=async, fetchpriority=high} 2");
    }

    @Test
    void theContentTagsOnceTheHeaderStarted() {
        // an iframe goes through the content tags as 100 by 100 pixels: in the viewport, untouched, never counted
        RequestRenderScope scope = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        scope.startHeader();
        ContentTags tags = new ContentTags(FixtureRenderMedia.standard(), optimization);
        String u = "http://example.org/wp-content/uploads/2026/01/";
        List<String> out = new ArrayList<>();
        for (String tag : List.of(
                "<iframe src=\"https://example.org/embed/1\" width=\"800\" height=\"600\"></iframe>",
                "<img src=\"" + u + "sunset-300x200.png\" width=\"300\" height=\"200\" alt=\"\">",
                "<img src=\"" + u + "sunset-150x150.png\" width=\"200\" height=\"200\" alt=\"\">",
                "<img src=\"" + u + "sunset-1024x683.png\" width=\"1024\" height=\"683\" alt=\"\">")) {
            out.add(ScopeAccess.runIn(
                    scope,
                    () -> tags.filter(tag, "widget_block_content", new ContentTagsTest.Ctx(false)) + " "
                            + scope.contentMedia().count()));
        }
        assertThat(out)
                .containsExactly(
                        "<iframe src=\"https://example.org/embed/1\" width=\"800\" height=\"600\"></iframe> 0",
                        "<img fetchpriority=\"high\" decoding=\"async\" src=\"" + u
                                + "sunset-300x200.png\" width=\"300\" height=\"200\" alt=\"\"> 1",
                        "<img decoding=\"async\" src=\"" + u
                                + "sunset-150x150.png\" width=\"200\" height=\"200\" alt=\"\"> 1",
                        "<img decoding=\"async\" src=\"" + u
                                + "sunset-1024x683.png\" width=\"1024\" height=\"683\" alt=\"\"> 2");
    }

    @Test
    void aHeaderPartCountsByPixels() {
        // a direct call in a header part's context: an iframe of 800 by 600 counts as a large image does
        RequestRenderScope scope = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        assertThat(List.of(
                        call(scope, "iframe", 800, 600, "template_part_header"),
                        call(scope, "img", 100, 100, "template_part_header"),
                        call(scope, "img", 800, 600, "template_part_header")))
                .containsExactly("{} 1", "{decoding=async} 1", "{decoding=async, fetchpriority=high} 2");
    }

    @Test
    void outsideARenderScopeTheHeaderHasNotStarted() {
        ScopeContentMedia media = new ScopeContentMedia(3);
        assertThat(optimization.attributes(media, "img", size(800, 600), "wp_get_attachment_image", false, false))
                .containsExactly(Map.entry("decoding", "async"), Map.entry("loading", "lazy"));
        assertThat(media.count()).isZero();
    }
}
