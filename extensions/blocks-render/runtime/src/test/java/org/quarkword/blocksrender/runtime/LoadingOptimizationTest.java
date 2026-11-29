package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * {@code wp_get_loading_optimization_attributes} as count and slot sequences (CC-G195–G204, G233; CC63, CC64), from
 * WordPress 7.1.3's answers: each call's attributes, then the request's count and whether the high-priority slot is
 * taken.
 */
class LoadingOptimizationTest {

    private final LoadingOptimization optimization = new LoadingOptimization(true);

    private static Map<String, String> img(String width, String height, String... more) {
        Map<String, String> attr = new LinkedHashMap<>();
        if (width != null) {
            attr.put("width", width);
        }
        if (height != null) {
            attr.put("height", height);
        }
        for (int i = 0; i < more.length; i += 2) {
            attr.put(more[i], more[i + 1]);
        }
        return attr;
    }

    private List<String> sequence(ScopeContentMedia media, List<Map<String, String>> images) {
        List<String> out = new ArrayList<>();
        for (Map<String, String> attr : images) {
            out.add(optimization.attributes(media, "img", attr, "the_content", false, true) + " " + media.count()
                    + (media.prioritySlotUsed() ? " used" : ""));
        }
        return out;
    }

    @Test
    void theFirstThreeAreInTheViewport() {
        // CC-G195, G233
        ScopeContentMedia media = new ScopeContentMedia(3);
        Map<String, String> big = img("400", "300");
        assertThat(sequence(media, List.of(big, big, big, big, big)))
                .containsExactly(
                        "{decoding=async, fetchpriority=high} 1 used",
                        "{decoding=async} 2 used",
                        "{decoding=async} 3 used",
                        "{decoding=async, loading=lazy} 4 used",
                        "{decoding=async, loading=lazy} 5 used");
    }

    @Test
    void theThresholdAndThePixelFloor() {
        // CC-G196: threshold 1
        assertThat(sequence(new ScopeContentMedia(1), List.of(img("400", "300"), img("400", "300"))))
                .containsExactly(
                        "{decoding=async, fetchpriority=high} 1 used", "{decoding=async, loading=lazy} 2 used");
        // CC-G197: a small first image leaves the slot to the second
        assertThat(sequence(new ScopeContentMedia(3), List.of(img("100", "100"), img("400", "300"), img("400", "300"))))
                .containsExactly(
                        "{decoding=async} 1", "{decoding=async, fetchpriority=high} 2 used", "{decoding=async} 3 used");
        // CC-G198: exactly 50,000 pixels takes it
        assertThat(sequence(new ScopeContentMedia(3), List.of(img("250", "200"), img("249", "200"))))
                .containsExactly("{decoding=async, fetchpriority=high} 1 used", "{decoding=async} 2 used");
    }

    @Test
    void existingAttributesDecideAndAreNotCounted() {
        // CC-G199: low is kept, not counted, and the next image takes the slot
        assertThat(sequence(
                        new ScopeContentMedia(3),
                        List.of(img("400", "300", "fetchpriority", "low"), img("400", "300"))))
                .containsExactly(
                        "{decoding=async, fetchpriority=low} 0", "{decoding=async, fetchpriority=high} 1 used");
        // CC-G200: an existing lazy is not counted
        assertThat(sequence(new ScopeContentMedia(3), List.of(img("400", "300", "loading", "lazy"), img("400", "300"))))
                .containsExactly("{decoding=async, loading=lazy} 0", "{decoding=async, fetchpriority=high} 1 used");
        // CC-G201: eager is in the viewport, not counted, and takes the slot
        assertThat(sequence(new ScopeContentMedia(3), List.of(img("400", "300", "loading", "eager"))))
                .containsExactly("{decoding=async, fetchpriority=high} 0 used");
        // CC-G202: high uses the slot whatever the size; auto uses it without writing high, and counts
        assertThat(sequence(
                        new ScopeContentMedia(3), List.of(img("40", "30", "fetchpriority", "high"), img("400", "300"))))
                .containsExactly("{decoding=async, fetchpriority=high} 0 used", "{decoding=async} 1 used");
        assertThat(sequence(
                        new ScopeContentMedia(3),
                        List.of(img("400", "300", "fetchpriority", "auto"), img("400", "300"))))
                .containsExactly("{decoding=async, fetchpriority=auto} 0 used", "{decoding=async} 1 used");
        // CC-G203: an existing decoding is the answer's
        assertThat(sequence(new ScopeContentMedia(3), List.of(img("400", "300", "decoding", "sync"))))
                .containsExactly("{decoding=sync, fetchpriority=high} 1 used");
        // CC-G216: lazy and high together: high is answered, the slot stays free
        assertThat(sequence(
                        new ScopeContentMedia(3),
                        List.of(img("400", "300", "loading", "lazy", "fetchpriority", "high"), img("400", "300"))))
                .containsExactly(
                        "{decoding=async, fetchpriority=high, loading=lazy} 0",
                        "{decoding=async, fetchpriority=high} 1 used");
        // an unknown value decides nothing: the loop counts the image and the slot stays free
        assertThat(sequence(
                        new ScopeContentMedia(3),
                        List.of(img("400", "300", "fetchpriority", "HIGH"), img("400", "300"))))
                .containsExactly("{decoding=async} 1", "{decoding=async, fetchpriority=high} 2 used");
    }

    @Test
    void withoutBothDimensionsOnlyDecoding() {
        // CC63 step 6: nothing counted
        ScopeContentMedia media = new ScopeContentMedia(3);
        assertThat(sequence(media, List.of(img("400", null), img(null, null))))
                .containsExactly("{decoding=async} 0", "{decoding=async} 0");
        assertThat(optimization.attributes(media, "iframe", img(null, null), "the_content", false, true))
                .isEmpty();
    }

    @Test
    void contextsAndTheLoop() {
        ScopeContentMedia media = new ScopeContentMedia(3);
        // CC-G210: the template context gets nothing
        assertThat(optimization.attributes(media, "img", img("400", "300"), "template", false, true))
                .isEmpty();
        // CC63 step 4: inside another content filter, nothing
        assertThat(optimization.attributes(media, "img", img("400", "300"), "wp_get_attachment_image", true, true))
                .isEmpty();
        assertThat(optimization.attributes(media, "video", img("400", "300"), "the_content", false, true))
                .isEmpty();
        // CC-G207: outside the loop every medium is lazy and nothing is counted
        assertThat(optimization.attributes(media, "img", img("400", "300"), "the_content", false, false))
                .containsExactly(Map.entry("decoding", "async"), Map.entry("loading", "lazy"));
        assertThat(optimization.attributes(media, "iframe", img("100", "100"), "the_content", false, false))
                .containsExactly(Map.entry("loading", "lazy"));
        assertThat(media.count()).isZero();
        // an iframe in the viewport gets nothing, but counts
        assertThat(optimization.attributes(media, "iframe", img("100", "100"), "the_content", false, true))
                .isEmpty();
        assertThat(media.count()).isEqualTo(1);
        // CC-G211: lazy loading off: no loading attribute
        LoadingOptimization off = new LoadingOptimization(false);
        assertThat(off.attributes(media, "img", img("400", "300"), "the_content", false, false))
                .containsExactly(Map.entry("decoding", "async"));
        assertThat(off.lazyLoadingEnabled("img", "the_content")).isFalse();
    }
}
