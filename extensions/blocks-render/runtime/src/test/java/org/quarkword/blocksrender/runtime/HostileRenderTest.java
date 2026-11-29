package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.RenderPost;

/**
 * Hostile inputs (R14): each piece of the module stays linear in time and allocation. Each task adds its own
 * methods; the bound is 10 seconds and {@code 200 * size + 10 MB} of allocation.
 */
class HostileRenderTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d units)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    // Task 3: the scope's counters and post stack, and the settings lookups
    @Test
    void countersAndPostStackAreLinear() {
        RequestRenderScope scope = new RequestRenderScope();
        int calls = 200_000;
        String last = bounded("unique ids", calls, () -> {
            String id = "";
            for (int i = 0; i < calls; i++) {
                id = scope.uniqueId("wp-container-");
                scope.uniquePrefixedId("wp-elements-");
            }
            return id;
        });
        assertThat(last).isEqualTo("wp-container-" + calls);
        assertThat(scope.uniquePrefixedId("wp-elements-")).isEqualTo("wp-elements-" + (calls + 1));
        // many distinct prefixes: one counter each
        bounded("prefixed ids", calls, () -> {
            for (int i = 0; i < calls; i++) {
                scope.uniquePrefixedId("p" + i + "-");
            }
            return null;
        });
        RenderPost post = RenderScopeTest.post(1);
        int depth = 300;
        int seen = bounded("nested posts", depth, () -> nest(scope, post, depth));
        assertThat(seen).isEqualTo(depth);
        assertThat(scope.currentPost()).isEmpty();
    }

    private static int nest(RequestRenderScope scope, RenderPost post, int left) {
        if (left == 0) {
            return 0;
        }
        return scope.withPost(Optional.of(post), () -> 1 + nest(scope, post, left - 1));
    }

    @Test
    void settingLookupsCopyOnlyWhatTheyFind() {
        GlobalSettings settings = new ClassicGlobalSettings();
        int calls = 100_000;
        long found = bounded("setting lookups", calls, () -> {
            long n = 0;
            for (int i = 0; i < calls; i++) {
                if (settings.style("spacing", "blockGap").isPresent()) {
                    n++;
                }
                if (settings.setting("color", "palette", "default", "nope").isPresent()) {
                    n++;
                }
            }
            return n;
        });
        assertThat(found).isEqualTo(calls);
    }

    // Task 4: the pipeline on deep, wide and heavy block trees; the size unit is one input character

    /** The parser bounds nesting at 1024 levels (the paragraph is the last), and that many render on the default stack. */
    @Test
    void deepNestingRenders() {
        int depth = 1023;
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            in.append("<!-- wp:group --><div>");
        }
        in.append("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
        for (int i = 0; i < depth; i++) {
            in.append("</div><!-- /wp:group -->");
        }
        String content = in.toString();
        // each level's output filters see that level's whole HTML, so the work is the sum of the nested outputs
        long copied = (long) content.length() * depth / 2;
        String out = bounded("deep nesting", copied, () -> PipelineTest.doBlocks(content));
        assertThat(out)
                .startsWith("<div>".repeat(depth) + "<p class=\"wp-block-paragraph\">x</p>")
                .endsWith("</div>".repeat(depth));
        assertThat(out).hasSize(depth * 11 + "<p class=\"wp-block-paragraph\">x</p>".length());
    }

    @Test
    void tenThousandSiblingsRender() {
        int count = 10_000;
        String content = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->\n".repeat(count);
        List<String> queued = new java.util.ArrayList<>();
        String out = bounded(
                "10k paragraphs",
                content.length(),
                () -> ScopeAccess.run(() -> {
                    String html = TestBlocks.pipeline().doBlocks(content, TestBlocks.Context.NONE);
                    queued.addAll(ScopeAccess.current().assets().styles());
                    return html;
                }));
        assertThat(out).isEqualTo("<p class=\"wp-block-paragraph\">a</p>\n".repeat(count));
        assertThat(queued).containsExactly("wp-block-paragraph");
    }

    @Test
    void aMegabyteAttributeRenders() {
        String label = "L".repeat(1_000_000);
        String content = "<!-- wp:test/dyn {\"label\":\"" + label + "\"} /-->";
        String out = bounded("1 MB attribute", content.length(), () -> PipelineTest.doBlocks(content));
        assertThat(out)
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;" + label + "&quot;}\"></div>");
    }

    /** Free text and empty paragraphs by turns: each paragraph rolls its style back again. */
    @Test
    void nullChunkAlternationsRender() {
        int count = 100_000;
        String content = "x<!-- wp:paragraph /-->".repeat(count);
        List<String> queued = new java.util.ArrayList<>();
        String out = bounded(
                "100k alternations",
                content.length(),
                () -> ScopeAccess.run(() -> {
                    String html = TestBlocks.pipeline().doBlocks(content, TestBlocks.Context.NONE);
                    RenderScope scope = ScopeAccess.current();
                    queued.addAll(scope.assets().styles());
                    return html;
                }));
        assertThat(out).isEqualTo("x".repeat(count));
        assertThat(queued).isEmpty();
    }
    // Task 5: the block-hooks pass re-serialises a whole post; the size unit is one input character

    /** A 1 MB post of 10,000 paragraphs comes back with a hooked block after each, within the bound. */
    @Test
    void aMegabytePostReserialisesWithHooks() {
        int count = 10_000;
        String text = "a".repeat(60);
        String paragraph = "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->\n";
        String content = paragraph.repeat(count);
        assertThat(content.length()).isGreaterThan(1_000_000);
        BlockHooks hooks = TestBlocks.blockHooks(List.of("hooked", "single", "first"));
        Optional<RenderPost> post = Optional.of(TestBlocks.post(5, "post"));
        String out = bounded("1 MB post with hooks", content.length(), () -> hooks.apply(content, post, "qwclassic"));
        String hooked = "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph --><!-- wp:test/hooked /-->\n";
        assertThat(out).isEqualTo("<!-- wp:test/first /--><!-- wp:test/single /-->" + hooked.repeat(count));
        // and the same post without hooked types comes back unchanged
        BlockHooks plain = TestBlocks.blockHooks(List.of());
        assertThat(bounded("1 MB post plain", content.length(), () -> plain.apply(content, post, "qwclassic")))
                .isEqualTo(content);
    }

    /** The pass recurses once per nesting level, like the serialiser; the parser's 1024-level cap bounds it. */
    @Test
    void deepNestingReserialises() {
        int depth = 1023;
        String content = "<!-- wp:group --><div>".repeat(depth) + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"
                + "</div><!-- /wp:group -->".repeat(depth);
        BlockHooks hooks = TestBlocks.blockHooks(List.of("hooked"));
        // the library serialiser builds each level's content in a buffer of its own, as WordPress's
        // traverse_and_serialize_block does, so the work is the sum of the nested outputs
        long copied = (long) content.length() * depth / 2;
        String out = bounded("deep nesting hooks", copied, () -> hooks.apply(content, Optional.empty(), "qwclassic"));
        assertThat(out)
                .startsWith(
                        "<!-- wp:group --><div>".repeat(depth) + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"
                                + "<!-- wp:test/hooked /--><!-- wp:test/hooked /--></div><!-- /wp:group -->")
                .endsWith("<!-- wp:test/hooked /--></div><!-- /wp:group -->".repeat(depth - 1));
        assertThat(out).hasSize(content.length() + "<!-- wp:test/hooked /-->".length() * (depth + 1));
    }
}
