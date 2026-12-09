package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.CoreIcons;
import org.quarkword.coreblocks.PlaylistTemplates;
import org.quarkword.coreblocks.SocialServices;
import org.quarkword.coreblocks.runtime.ClasspathCoreAssetData;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * An application without the WordPress core data: it starts, registers no core block type, says so once, names the
 * core renderers left inactive in one line, and renders core blocks as WordPress renders blocks of unregistered types.
 */
@EnabledIfSystemProperty(named = "without.optional.modules", matches = "wp-core-assets")
class NoCoreDataTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.withoutCoreData(LatestPosts.class)
            .setLogRecordPredicate(record -> record.getLoggerName().equals(BlockTypeRegistry.class.getName())
                    || record.getLoggerName().equals(ClasspathCoreAssetData.class.getName()))
            .assertLogRecords(records -> assertThat(records)
                    .extracting(record -> record.getMessage())
                    .containsExactlyInAnyOrder(
                            "QuarkWord: the WordPress core data (org.quarkword:quarkword-wp-core-assets) is not on the"
                                    + " class path, so no core block type is registered",
                            "QuarkWord: 1 block renderers are inactive because their block types are not registered:"
                                    + " core/latest-posts"));

    /** A core block renderer, as the core blocks module's own renderers are; it must never be called. */
    @ApplicationScoped
    public static class LatestPosts implements BlockRenderer {

        static final AtomicInteger CALLS = new AtomicInteger();

        @Override
        public String blockName() {
            return "core/latest-posts";
        }

        @Override
        public String render(BlockRenderContext context) {
            CALLS.incrementAndGet();
            return "[latest]";
        }
    }

    @Inject
    BlockTypeRegistry registry;

    @Inject
    BlockRendering rendering;

    @Inject
    CoreAssetData data;

    @Inject
    CoreIcons icons;

    @Inject
    SocialServices social;

    @Inject
    PlaylistTemplates playlist;

    @Inject
    StyleRegistry styles;

    private String doBlocks(String content) {
        return ScopeAccess.run(() -> {
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(content)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }

    @Test
    void startsAndRendersCoreBlocksAsUnregistered() {
        assertThat(registry.all().stream().map(BlockType::name)).noneMatch(name -> name.startsWith("core/"));
        assertThat(registry.isDynamic("core/latest-posts")).isFalse();
        assertThat(registry.renderer("core/latest-posts")).isEmpty();
        // php: do_blocks of this content with core/heading and core/latest-posts unregistered
        assertThat(doBlocks("<!-- wp:heading --><h2>h</h2><!-- /wp:heading --><!-- wp:latest-posts /-->"))
                .isEqualTo("<h2>h</h2>");
        assertThat(LatestPosts.CALLS).hasValue(0);
    }

    @Test
    void theDataBeansAreEmpty() {
        assertThat(data.present()).isFalse();
        assertThat(data.wordPressVersion()).isEqualTo("7.1.3");
        assertThat(data.blockNames()).isEmpty();
        assertThat(data.blockJson("core/paragraph")).isEmpty();
        assertThat(icons.names()).isEmpty();
        assertThat(icons.svg("core/arrow-left")).isEmpty();
        assertThat(social.services()).isEmpty();
        assertThat(social.name("mail")).isEmpty();
        assertThat(playlist.html()).isEmpty();
    }

    @Test
    void everyStyleHandleCountsAsRegistered() {
        assertThat(styles.registered("wp-block-paragraph")).isTrue();
        assertThat(styles.registered("qw-unknown")).isTrue();
    }

    /** The WordPress core data and the test module that holds it, which the test class path must not hold either. */
    @Test
    void theDataIsNotOnTheClassPath() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        assertThat(loader.getResource(ClasspathCoreAssetData.ROOT + ClasspathCoreAssetData.INDEX))
                .isNull();
        assertThat(loader.getResource(ClasspathCoreAssetData.ROOT + "wp-includes/blocks/paragraph/block.json"))
                .isNull();
        for (String type : List.of(
                "org.quarkword.testing.wpcoreblocks.CoreAssets",
                "org.quarkword.testing.wpcoreblocks.CoreBlockFixtures")) {
            assertThatThrownBy(() -> Class.forName(type, false, loader))
                    .as(type)
                    .isInstanceOf(ClassNotFoundException.class);
        }
        assertThat(ClasspathCoreAssetData.indexedPaths(loader)).isEmpty();
    }
}
