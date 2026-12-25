package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.builder.BuildChainBuilder;
import io.quarkus.deployment.builditem.GeneratedResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.runtime.CoreStyleRegistry;
import org.quarkword.testing.wpcoreblocks.CoreAssets;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * With the WordPress core data on the class path, the core blocks module registers every core block type of the
 * release, before the block type registry reads its providers: a renderer for a core type is active, and no renderer is
 * left inactive. The style registry is the core one, and every data file is a native image resource.
 */
class CoreBlockTypesTest {

    /** Where the test's build step writes the native image resources of the WordPress core data, one per line. */
    private static final String NATIVE_RESOURCES = "core-blocks-test/native-resources.txt";

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(LegacyWidget.class)
            .addBuildChainCustomizer(CoreBlockTypesTest::recordNativeResources)
            .setLogRecordPredicate(record -> record.getLoggerName().equals(BlockTypeRegistry.class.getName()))
            .assertLogRecords(records -> assertThat(records)
                    .extracting(record -> record.getMessage())
                    .as("inactive renderer lines")
                    .isEmpty());

    /** A renderer for a core type, whose type the core data registers. */
    // core/legacy-widget because QuarkWord has no renderer of its own for it; move it if one is ever added
    @ApplicationScoped
    public static class LegacyWidget implements BlockRenderer {

        @Override
        public String blockName() {
            return "core/legacy-widget";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "[widget]";
        }
    }

    private static void recordNativeResources(BuildChainBuilder chain) {
        chain.addBuildStep(context -> {
                    List<String> resources = new ArrayList<>();
                    for (NativeImageResourceBuildItem item : context.consumeMulti(NativeImageResourceBuildItem.class)) {
                        for (String resource : item.getResources()) {
                            if (resource.startsWith(CoreAssets.RESOURCE_ROOT)) {
                                resources.add(resource);
                            }
                        }
                    }
                    context.produce(new GeneratedResourceBuildItem(
                            NATIVE_RESOURCES, String.join("\n", resources).getBytes(StandardCharsets.UTF_8)));
                })
                .consumes(NativeImageResourceBuildItem.class)
                .produces(GeneratedResourceBuildItem.class)
                .build();
    }

    @Inject
    BlockTypeRegistry registry;

    @Inject
    CoreAssetData data;

    @Inject
    StyleRegistry styles;

    @Test
    void theRegistryHoldsEveryCoreTypeOfTheRelease() {
        List<String> core = registry.all().stream()
                .map(BlockType::name)
                .filter(name -> name.startsWith("core/"))
                .toList();
        // 115 block.json files in WordPress 7.1.3 (php: the release's wp-includes/blocks)
        assertThat(core).hasSize(115).containsExactlyInAnyOrderElementsOf(CoreAssets.blockNames());
        assertThat(data.present()).isTrue();
        assertThat(data.wordPressVersion()).isEqualTo("7.1.3");
        assertThat(core).containsExactlyElementsOf(data.blockNames());
    }

    @Test
    void theCoreTypesRegisterInWordPresssOrder() throws IOException {
        List<String> php;
        try (InputStream in = getClass().getResourceAsStream("registration-order-7.1.3.txt")) {
            assertThat(in).isNotNull();
            php = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
        }
        // php: core/post-comments, which has no block.json, registers last; the others in this order
        assertThat(php).hasSize(116).last().isEqualTo("core/post-comments");
        List<String> core = registry.all().stream()
                .map(BlockType::name)
                .filter(name -> name.startsWith("core/"))
                .toList();
        assertThat(core).containsExactlyElementsOf(php.subList(0, 115));
        assertThat(core.subList(0, 5))
                .containsExactly(
                        "core/legacy-widget",
                        "core/widget-group",
                        "core/accordion",
                        "core/accordion-item",
                        "core/archives");
    }

    @Test
    void everyCoreTypeIsItsBlockJsonWithItsHandles() {
        for (String name : CoreAssets.blockNames()) {
            BlockType registered = registry.find(name).orElseThrow();
            BlockType expected = BlockType.fromBlockJson(CoreAssets.blockJson(name));
            assertThat(registered.declaredAttributes()).as(name).isEqualTo(expected.declaredAttributes());
            assertThat(registered.supports()).as(name).isEqualTo(expected.supports());
            assertThat(registered.usesContext()).as(name).isEqualTo(expected.usesContext());
            assertThat(registered.providesContext()).as(name).isEqualTo(expected.providesContext());
            assertThat(registered.styleHandles()).as(name).isEqualTo(expected.styleHandles());
            assertThat(registered.editorStyleHandles()).as(name).isEqualTo(expected.editorStyleHandles());
            assertThat(registered.viewStyleHandles()).as(name).isEqualTo(expected.viewStyleHandles());
            assertThat(registered.scriptHandles()).as(name).isEqualTo(expected.scriptHandles());
            assertThat(registered.editorScriptHandles()).as(name).isEqualTo(expected.editorScriptHandles());
            assertThat(registered.viewScriptHandles()).as(name).isEqualTo(expected.viewScriptHandles());
            assertThat(registered.viewScriptModuleIds()).as(name).isEqualTo(expected.viewScriptModuleIds());
        }
    }

    @Test
    void theParagraphHasTheAttributesOfItsBlockJson() {
        BlockType paragraph = registry.find("core/paragraph").orElseThrow();
        BlockType expected = BlockType.fromBlockJson(CoreAssets.blockJson("core/paragraph"));
        assertThat(paragraph.declaredAttributes()).isEqualTo(expected.declaredAttributes());
        assertThat(paragraph.declaredAttributes().has("content")).isTrue();
        assertThat(paragraph.styleHandles()).containsExactly("wp-block-paragraph");
        assertThat(paragraph.editorStyleHandles()).containsExactly("wp-block-paragraph-editor");
    }

    @Test
    void aRendererForACoreTypeIsActive() {
        assertThat(registry.isDynamic("core/legacy-widget")).isTrue();
        assertThat(registry.renderer("core/legacy-widget")).isPresent();
        assertThat(registry.renderer("core/latest-posts")).isPresent();
    }

    @Test
    void theStyleRegistryHoldsTheCoreHandlesOfAClassicTheme() {
        assertThat(styles).isInstanceOf(CoreStyleRegistry.class);
        CoreStyleRegistry core = (CoreStyleRegistry) styles;
        assertThat(core.handles().keySet())
                .containsExactlyInAnyOrderElementsOf(withWordPressStyles(CoreBlockFixtures.styleHandles(false)));
        assertThat(styles.registered("wp-block-query")).isTrue();
        assertThat(styles.registered("wp-block-paragraph-theme")).isFalse();
        assertThat(styles.registered("wp-mediaelement")).isTrue();
        assertThat(styles.registered("classic-theme-styles")).isTrue();
        assertThat(styles.registered("wp-empty-template-alert")).isTrue();
        assertThat(styles.registered("qw-unknown")).isFalse();
    }

    @Test
    void everyDataFileIsANativeImageResource() throws IOException {
        List<String> expected = new ArrayList<>();
        expected.add(CoreAssets.RESOURCE_ROOT + "index.txt");
        for (String path : CoreAssets.index()) {
            expected.add(CoreAssets.RESOURCE_ROOT + path);
        }
        // the index and its 212 files: 115 block.json, 88 icons, 7 data files and the core theme.json with its
        // translatable paths
        assertThat(expected).hasSize(213);
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(NATIVE_RESOURCES)) {
            assertThat(in).isNotNull();
            List<String> registered = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .toList();
            assertThat(registered).containsExactlyInAnyOrderElementsOf(expected);
        }
    }

    private static List<String> withWordPressStyles(Map<String, ?> handles) {
        List<String> all = new ArrayList<>(handles.keySet());
        all.addAll(List.of("mediaelement", "wp-mediaelement", "classic-theme-styles", "wp-empty-template-alert"));
        return all;
    }
}
