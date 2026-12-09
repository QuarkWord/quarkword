package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The test kit's renders: each one a request of its own, with what it queued. The values are WordPress 7.1.3's for
 * the same markup, each rendered in a fresh process on a classic theme.
 */
class CoreRendersTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(CoreRendersTest.class, CoreRenders.class);

    @Inject
    BlockRendering rendering;

    @Test
    void paragraphRendersWithItsClassAndHandle() {
        Rendered first = CoreRenders.doBlocks(
                rendering, "<!-- wp:paragraph --><p class=\"x\">a</p><p>b</p><!-- /wp:paragraph -->", Optional.empty());
        assertThat(first)
                .isEqualTo(new Rendered(
                        "<p class=\"x wp-block-paragraph\">a</p><p>b</p>",
                        List.of("wp-block-paragraph"),
                        List.of(),
                        Map.of(),
                        Map.of(),
                        "",
                        List.of()));

        // no p: the content as it is, the handle still queued
        Rendered noP = CoreRenders.doBlocks(
                rendering, "<!-- wp:paragraph --><div>a</div><!-- /wp:paragraph -->", Optional.empty());
        assertThat(noP.html()).isEqualTo("<div>a</div>");
        assertThat(noP.styles()).containsExactly("wp-block-paragraph");

        // empty output: what the block queued is dequeued again
        Rendered empty = CoreRenders.doBlocks(rendering, "<!-- wp:paragraph /-->", Optional.empty());
        assertThat(empty.html()).isEmpty();
        assertThat(empty.styles()).isEmpty();
    }
}
