package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.arc.All;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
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
    static final QuarkusExtensionTest app = CoreBlocksApp.withoutCoreData(LegacyWidget.class)
            .setLogRecordPredicate(record -> record.getLoggerName().equals(BlockTypeRegistry.class.getName())
                    || record.getLoggerName().equals(ClasspathCoreAssetData.class.getName()))
            .assertLogRecords(records -> assertThat(records)
                    .extracting(record -> record.getMessage())
                    .containsExactlyInAnyOrder(
                            "QuarkWord: the WordPress core data (org.quarkword:quarkword-wp-core-assets) is not on the"
                                    + " class path, so no core block type is registered",
                            inactiveLine()));

    /**
     * The system property {@link #everyRendererIsInactive} records the application's renderer names in, sorted and
     * comma-separated: the start-up line is checked against them once the application has stopped. The test runs in
     * the application's class loader and the check in this class's, so a static field would not be shared.
     */
    private static final String RENDERERS = "quarkword.test.no-core-data.renderers";

    /** The start-up line naming every renderer of the application, as inactive; the property is read once. */
    private static String inactiveLine() {
        String names = System.getProperty(RENDERERS);
        System.clearProperty(RENDERERS);
        assertThat(names)
                .as("renderer names, recorded by everyRendererIsInactive")
                .isNotNull();
        return "QuarkWord: " + (names.chars().filter(c -> c == ',').count() + 1)
                + " block renderers are inactive because their block types are not registered: " + names;
    }

    /** A core block renderer, as the core blocks module's own renderers are; it must never be called. */
    // core/legacy-widget because QuarkWord has no renderer of its own for it; move it if one is ever added
    @ApplicationScoped
    public static class LegacyWidget implements BlockRenderer {

        static final AtomicInteger CALLS = new AtomicInteger();

        @Override
        public String blockName() {
            return "core/legacy-widget";
        }

        @Override
        public String render(BlockRenderContext context) {
            CALLS.incrementAndGet();
            return "[widget]";
        }
    }

    @Inject
    BlockTypeRegistry registry;

    @Inject
    @All
    List<BlockRenderer> renderers;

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
        assertThat(registry.renderer("core/legacy-widget")).isEmpty();
        // php: do_blocks of this content with core/heading, core/latest-posts and core/legacy-widget unregistered
        assertThat(doBlocks("<!-- wp:heading --><h2>h</h2><!-- /wp:heading --><!-- wp:latest-posts /-->"
                        + "<!-- wp:legacy-widget /-->"))
                .isEqualTo("<h2>h</h2>");
        assertThat(LegacyWidget.CALLS).hasValue(0);
    }

    /** Every renderer of the application, the core blocks module's own and this test's, is left inactive. */
    @Test
    void everyRendererIsInactive() {
        List<String> names = new ArrayList<>();
        for (BlockRenderer renderer : renderers) {
            names.add(renderer.blockName());
        }
        names.sort(null);
        assertThat(names)
                .contains("core/latest-posts", "core/legacy-widget", "core/heading", "core/list", "core/shortcode");
        for (String name : names) {
            assertThat(registry.renderer(name)).as(name).isEmpty();
        }
        System.setProperty(RENDERERS, String.join(", ", names));
    }

    /**
     * The details filter runs for the unregistered type, as WordPress runs {@code render_block_core/details}: php
     * gives this output with {@code core/details} unregistered.
     */
    @Test
    void detailsFilterRunsWithoutTheDataJar() {
        assertThat(doBlocks("<!-- wp:details --><details class=\"wp-block-details\"><summary>s</summary><img src=\"x\">"
                        + "</details><!-- /wp:details -->"))
                .isEqualTo("<details class=\"wp-block-details\"><summary>s</summary><img fetchpriority=\"low\""
                        + " src=\"x\"></details>");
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
