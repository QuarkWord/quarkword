package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.BlockMetadata;
import org.quarkword.lib.wpthemejson.BlockTypeData;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Properties;

/**
 * A page's items, picked from the kept front styles by its queue, equal what the theme.json library writes for that
 * queue, for generated queues over the release's default theme (QuarkWord's own block theme without the release) with
 * a block that is not a core block styled by the user.
 */
class FrontStylesSelectionTest {

    static final int TRIES = 500;

    /** At least eight times the run measured on the development machine (0.8 s), rounded up to whole seconds. */
    static final int BOUND_SECONDS = 10;

    @Test
    void itemsEqualTheLibraryForEveryQueue() {
        ResolvedStyles styles = styles();
        ThemeJson merged = styles.mergedWithThemeFileUris(FrontStylesTest.SITE);
        FrontStyles front = styles.front(FrontStylesTest.SITE);
        List<String> handles = new ArrayList<>();
        for (BlockMetadata type : styles.environment().metadata()) {
            if (type.name().startsWith("core/")) {
                handles.add("wp-block-" + type.name().substring("core/".length()));
            }
        }
        assertThat(handles).isNotEmpty();
        // the non-core block's item is kept for every queue, the empty one included
        assertThat(front.items(handle -> false)).hasSize(2).last().asString().contains("#0a0b0c");
        Gen<Set<String>> queues = random -> {
            Set<String> queue = new HashSet<>();
            // a subset of the core block handles, from none to all
            int share = random.nextInt(101);
            for (String handle : handles) {
                if (random.nextInt(100) < share) {
                    queue.add(handle);
                }
            }
            // and a few handles that are no block's
            for (int i = random.nextInt(4); i > 0; i--) {
                queue.add(random.nextBoolean() ? "wp-block-qwgs-" + random.nextInt(9) : "qwgs-style-" + i);
            }
            return queue;
        };
        long start = System.nanoTime();
        assertTimeoutPreemptively(
                Duration.ofSeconds(BOUND_SECONDS),
                () -> Properties.check(
                        "front-styles-selection",
                        TRIES,
                        queues,
                        queue -> assertThat(front.items(queue::contains))
                                .isEqualTo(GlobalStylesheet.frontParts(
                                                merged, styles.callerFacts(), "", true, queue::contains)
                                        .parts())));
        System.out.println("front styles selection: " + TRIES + " queues in " + (System.nanoTime() - start) / 1_000_000
                + " ms (bound " + BOUND_SECONDS + " s)");
    }

    /** The release's default theme when the release is unpacked, else QuarkWord's own block theme. */
    static ResolvedStyles styles() {
        boolean release = Files.isDirectory(FrontStylesTest.RELEASE_THEMES.resolve("twentytwentyfive"));
        String theme = release ? "twentytwentyfive" : "qwgs-front";
        DirectoryThemeSourceFiles folders = release
                ? new DirectoryThemeSourceFiles(theme, List.of(FrontStylesTest.RELEASE_THEMES))
                : DirectoryThemeSourceFiles.own(theme);
        ThemeSourceSet sources = folders.sources(theme, FrontStylesTest.baseSupports(), Map.of());
        // a block that is not a core block, styled by the user, so that every queue also keeps a non-core item
        List<BlockTypeData> types = new ArrayList<>(CoreData.blockTypeData());
        types.add(new BlockTypeData(BOX, null, null, List.of()));
        ThemeBundle bundle = FrontStylesTest.bundle(sources, types, Optional.of(CoreData.themeJson()));
        return ResolvedSiteStyles.of(
                SiteResolution.of(
                        bundle,
                        SiteResolutionTest.post("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":"
                                + "{\"blocks\":{\"" + BOX + "\":{\"color\":{\"text\":\"#0a0b0c\"}}}}}"),
                        false),
                true,
                false,
                folders);
    }

    /** The test-only block type that is not a core block. */
    static final String BOX = "qwgs/box";
}
