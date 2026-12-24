package org.quarkword.blocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * How the registries merge the patterns and categories of the current site's sources with those of the provider beans,
 * as WordPress's registries hold them after {@code init}: core patterns, then the active theme's (a name already taken
 * skipped), then a plugin's registered on {@code init} (a taken name replaced where it stood, a new one at the end);
 * core categories, a plugin's, then the theme's. The orders are those WordPress 7.1.3 gave for a theme, its child and a
 * plugin registering on {@code init}.
 */
class SitePatternMergeTest {

    /**
     * A site source answering whatever its list holds when asked, and looking a name up in an index of that list, made
     * once per list, as a source holding its patterns by name does.
     */
    private record Source(
            int order,
            AtomicReference<List<BlockPattern>> answer,
            AtomicReference<Map<String, BlockPattern>> index,
            List<BlockPatternCategory> categories)
            implements SitePatternSource {

        Source(int order, List<BlockPattern> patterns, List<BlockPatternCategory> categories) {
            this(order, new AtomicReference<>(patterns), new AtomicReference<>(indexOf(patterns)), categories);
        }

        void answer(List<BlockPattern> patterns) {
            answer.set(patterns);
            index.set(indexOf(patterns));
        }

        private static Map<String, BlockPattern> indexOf(List<BlockPattern> patterns) {
            Map<String, BlockPattern> byName = new HashMap<>();
            patterns.forEach(pattern -> byName.putIfAbsent(pattern.name(), pattern));
            return byName;
        }

        @Override
        public List<BlockPattern> patterns() {
            return answer.get();
        }

        @Override
        public Optional<BlockPattern> find(String name) {
            return Optional.ofNullable(index.get().get(name));
        }
    }

    private static BlockPattern pattern(String name, String title) {
        return BlockPattern.builder(name, title, "<p>" + title + "</p>").build();
    }

    private static BlockPatternCategory category(String name, String label) {
        return new BlockPatternCategory(name, Optional.of(label), Optional.empty());
    }

    private static List<String> names(List<BlockPattern> patterns) {
        return patterns.stream().map(p -> p.name() + " | " + p.title()).toList();
    }

    @Test
    void coreThenThemeThenProvidersReplacingInPlace() {
        Source core = new Source(
                0,
                List.of(pattern("core/query-standard-posts", "Standard"), pattern("core/query-medium-posts", "Image")),
                List.of());
        Source theme = new Source(
                100,
                List.of(
                        pattern("qwpatterns/full", "Full Fields"),
                        pattern("qwpatterns/vw-abc", "VW abc"),
                        pattern("qwpatterns/vw-0", "VW zero"),
                        pattern("qwpatterns/dup", "Dup First"),
                        pattern("core/query-standard-posts", "Core Collide"),
                        pattern("qwpatterns/asset", "Asset")),
                List.of());
        BlockPatternRegistry registry = new BlockPatternRegistry(
                List.of(
                        pattern("qwpatterns/vw-0", "Plugin VW"),
                        pattern("qwplug/extra", "Plugin Extra first"),
                        pattern("qwplug/extra", "Plugin Extra")),
                // given out of order: the registry asks them by their order
                List.of(theme, core));

        List<String> expected = List.of(
                "core/query-standard-posts | Standard",
                "core/query-medium-posts | Image",
                "qwpatterns/full | Full Fields",
                "qwpatterns/vw-abc | VW abc",
                "qwpatterns/vw-0 | Plugin VW",
                "qwpatterns/dup | Dup First",
                "qwpatterns/asset | Asset",
                "qwplug/extra | Plugin Extra");
        assertThat(names(registry.all())).containsExactlyElementsOf(expected);
        for (BlockPattern pattern : registry.all()) {
            assertThat(registry.find(pattern.name())).containsSame(pattern);
        }
        assertThat(registry.find("core/query-standard-posts").orElseThrow().title())
                .isEqualTo("Standard");
        assertThat(registry.find("qwpatterns/missing")).isEmpty();
        assertThat(registry.find(null)).isEmpty();
    }

    @Test
    void sourcesAreAskedOnEveryCall() {
        Source site = new Source(100, List.of(pattern("qwpatterns/full", "Full Fields")), List.of());
        BlockPatternRegistry registry = new BlockPatternRegistry(List.of(), List.of(site));
        assertThat(names(registry.all())).containsExactly("qwpatterns/full | Full Fields");

        // another site's theme answers next
        site.answer(List.of(pattern("qwapiq/other", "Other")));
        assertThat(names(registry.all())).containsExactly("qwapiq/other | Other");
        assertThat(registry.find("qwpatterns/full")).isEmpty();
        assertThat(registry.find("qwapiq/other")).isPresent();
    }

    @Test
    void lookupsAskEachSourcesOwnFind() {
        BlockPattern hidden = pattern("x/hidden", "Found by the source");
        SitePatternSource source = new SitePatternSource() {
            @Override
            public List<BlockPattern> patterns() {
                return List.of(pattern("x/listed", "Listed"));
            }

            @Override
            public Optional<BlockPattern> find(String name) {
                return "x/hidden".equals(name) ? Optional.of(hidden) : SitePatternSource.super.find(name);
            }

            @Override
            public List<BlockPatternCategory> categories() {
                return List.of();
            }

            @Override
            public int order() {
                return 100;
            }
        };
        BlockPatternRegistry registry = new BlockPatternRegistry(List.of(), List.of(source));
        assertThat(registry.find("x/hidden")).containsSame(hidden);
        assertThat(registry.find("x/listed").map(BlockPattern::title)).contains("Listed");
        assertThat(names(registry.all())).containsExactly("x/listed | Listed");
        // the default lookup scans the list
        assertThat(new SourceA().find("x/two").map(BlockPattern::title)).contains("from A");
        assertThat(new SourceA().find("x/none")).isEmpty();
        assertThat(new SourceA().find(null)).isEmpty();
    }

    @Test
    void sameOrderSourcesByClassName() {
        SitePatternSource b = new SourceB();
        SitePatternSource a = new SourceA();
        BlockPatternRegistry registry = new BlockPatternRegistry(List.of(), List.of(b, a));
        assertThat(names(registry.all())).containsExactly("x/one | from A", "x/two | from A");
    }

    @Test
    void categoriesOfProvidersThenSources() {
        Source kid = new Source(
                100,
                List.of(),
                List.of(
                        category("qwpk_extra", "Kid extras"),
                        category("qwp_page", "Pages"),
                        category("text", "Words")));
        BlockPatternCategoryRegistry registry = new BlockPatternCategoryRegistry(
                List.of(category("banner", "Banners"), category("text", "Text"), category("qwplug", "Plugin")),
                List.of(kid));
        assertThat(registry.all())
                .extracting(c -> c.name() + "=" + c.label().orElse(""))
                .containsExactly(
                        "banner=Banners", "text=Words", "qwplug=Plugin", "qwpk_extra=Kid extras", "qwp_page=Pages");
    }

    @Test
    void manyLookupsOverManyPatternsStayQuick() {
        List<BlockPattern> many = new ArrayList<>();
        for (int i = 0; i < 5_000; i++) {
            many.add(pattern("qwpatterns/pattern-" + i, "P" + i));
        }
        BlockPatternRegistry registry = new BlockPatternRegistry(
                List.of(pattern("qwplug/extra", "Plugin Extra")),
                List.of(new Source(100, List.copyOf(many), List.of())));
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            int found = 0;
            for (int i = 0; i < 10_000; i++) {
                // the later half of the names and names never registered: the longest lookups
                String name = i % 2 == 0 ? "qwpatterns/pattern-" + (2_500 + i % 2_500) : "qwpatterns/none-" + i;
                found += registry.find(name).isPresent() ? 1 : 0;
            }
            assertThat(found).isEqualTo(5_000);
            assertThat(registry.all()).hasSize(5_001);
        });
    }

    /** Two sources of the same order: the one whose class name sorts first registers first. */
    private static final class SourceA implements SitePatternSource {
        @Override
        public List<BlockPattern> patterns() {
            return List.of(pattern("x/one", "from A"), pattern("x/two", "from A"));
        }

        @Override
        public List<BlockPatternCategory> categories() {
            return List.of();
        }

        @Override
        public int order() {
            return 100;
        }
    }

    private static final class SourceB implements SitePatternSource {
        @Override
        public List<BlockPattern> patterns() {
            return List.of(pattern("x/two", "from B"), pattern("x/one", "from B"));
        }

        @Override
        public List<BlockPatternCategory> categories() {
            return List.of();
        }

        @Override
        public int order() {
            return 100;
        }
    }
}
