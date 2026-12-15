package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;

/**
 * The block hooks in synced patterns and patterns, on both databases, as WordPress 7.1.3 inserts them (its php run,
 * with the same hooked type): a type hooked as the first child of {@code core/block} opens every synced pattern
 * except one whose post lists it in {@code _wp_ignored_hooked_blocks}, and a type hooked after
 * {@code core/separator} follows a pattern's separator.
 */
class StructureHooksDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            StructureHooksDbTest.class,
            Hooked.class,
            HookedRenderer.class,
            CoreRenders.class,
            SitePatterns.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** {@code qw/hooked}: the first child of {@code core/block}, and after {@code core/separator}. */
    @ApplicationScoped
    public static class Hooked implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            try {
                ObjectNode hooks = (ObjectNode)
                        new ObjectMapper().readTree("{\"core/block\":\"first_child\",\"core/separator\":\"after\"}");
                return List.of(BlockType.builder("qw/hooked").blockHooks(hooks).build());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Writes {@code <i>hooked</i>}. */
    @ApplicationScoped
    public static class HookedRenderer implements BlockRenderer {
        @Override
        public String blockName() {
            return "qw/hooked";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<i>hooked</i>";
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    PostMeta meta;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void hookedBlocksInSyncedPatternsAndPatterns() throws Exception {
        PostSnapshot hooked = fixtures.syncedPattern(SitePatterns.paragraph("s"), "publish", "");
        PostSnapshot ignoring = fixtures.syncedPattern(SitePatterns.paragraph("i"), "publish", "");
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> {
                    meta.update(ignoring.id(), "_wp_ignored_hooked_blocks", TextNode.valueOf("[\"qw/hooked\"]"));
                    return null;
                }));
        CoreRenders.Rendered html = CoreRenders.doBlocks(
                rendering,
                "<!-- wp:block {\"ref\":" + hooked.id().value() + "} /-->[i]<!-- wp:block {\"ref\":"
                        + ignoring.id().value() + "} /-->[p]<!-- wp:pattern {\"slug\":\"qw-test/sep\"} /-->",
                Optional.empty());
        assertThat(html.html())
                .isEqualTo("<i>hooked</i><p class=\"wp-block-paragraph\">s</p>[i]<p class=\"wp-block-paragraph\">i</p>"
                        + "[p]<hr class=\"wp-block-separator has-alpha-channel-opacity\"/><i>hooked</i>");
        assertThat(html.styles())
                .containsExactly("wp-block-paragraph", "wp-block-block", "wp-block-separator", "wp-block-pattern");
    }
}
