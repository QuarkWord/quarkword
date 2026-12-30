package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import io.quarkus.runtime.configuration.MemorySize;
import io.quarkus.runtime.configuration.MemorySizeConverter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteFeatures;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.BlockTypeData;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.posts.SanitizeTitle;

/**
 * The global styles a front-end page prints, over QuarkWord's own test themes: which items a page's queue keeps, the
 * block theme's root custom CSS, the address memo, and what the memo keeps.
 */
class FrontStylesTest {

    static final String SITE = "http://example.org";

    /** The pinned release's themes, present once a parity run has unpacked it. */
    static final Path RELEASE_THEMES = Path.of("target/wp-release/wordpress/wp-content/themes");

    static ThemeSupportSet baseSupports() {
        return ThemeSupportSet.builder().base().build();
    }

    static ThemeSupportSet noLayoutSupports() {
        return ThemeSupportSet.builder()
                .base()
                .add("disable-layout-styles", List.of())
                .build();
    }

    static ThemeSourceSet own(String stylesheet, ThemeSupportSet supports) {
        return DirectoryThemeSourceFiles.own(stylesheet).sources(stylesheet, supports, Map.of());
    }

    static ThemeBundle bundle(ThemeSourceSet sources, List<BlockTypeData> types, Optional<String> core) {
        return ThemeBundle.build(sources, types, core, SanitizeTitle::of, UserDataLimits.defaults());
    }

    static ResolvedStyles styles(ThemeSourceSet sources, ThemeBundle bundle, Optional<SiteResolution.UserPost> post) {
        return ResolvedSiteStyles.of(
                SiteResolution.of(bundle, post, false),
                sources.blockTheme(),
                sources.supports().has("disable-layout-styles"),
                DirectoryThemeSourceFiles.own(sources.stylesheet()));
    }

    static ResolvedStyles front(ThemeSupportSet supports) {
        ThemeSourceSet sources = own("qwgs-front", supports);
        return styles(sources, ThemeBundleTest.bundle(sources), Optional.empty());
    }

    @Test
    void ha57ItemsFollowTheQueue() {
        FrontStyles front = front(baseSupports()).front(SITE);
        List<String> none = front.items(handle -> false);
        assertThat(none).hasSize(1).first().isEqualTo(front.allItems().get(0));
        List<String> group = front.items(Set.of("wp-block-group")::contains);
        assertThat(group).hasSize(2);
        assertThat(group.get(1)).contains("color:teal").doesNotContain("#010203");
        List<String> both = front.items(Set.of("wp-block-paragraph", "wp-block-group")::contains);
        // node order, whatever the queue's order
        assertThat(both).hasSize(3);
        assertThat(both.get(1)).contains("color:teal");
        assertThat(both.get(2)).contains("#010203");

        // a block that is not a core block keeps its item whatever the queue holds
        ThemeSourceSet sources = own("qwgs-front", baseSupports());
        List<BlockTypeData> types = new ArrayList<>(CoreData.blockTypeData());
        types.add(new BlockTypeData("qwgs/box", null, null, List.of()));
        ResolvedStyles boxed = styles(
                sources,
                bundle(sources, types, Optional.of(CoreData.themeJson())),
                SiteResolutionTest.post("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"blocks\":"
                        + "{\"qwgs/box\":{\"color\":{\"text\":\"#0a0b0c\"}}}}}"));
        FrontStyles withBox = boxed.front(SITE);
        List<String> boxOnly = withBox.items(handle -> false);
        assertThat(boxOnly).hasSize(2);
        assertThat(boxOnly.get(1)).contains("#0a0b0c");
        assertThat(withBox.items(Set.of("wp-block-group")::contains)).hasSize(3);
    }

    @Test
    void ha59BlockThemeEndsWithRootCustomCss() {
        FrontStyles front = front(baseSupports()).front(SITE);
        assertThat(front.allItems().get(0)).endsWith("body{--qwgs-front:1}");
        assertThat(front.allItems().subList(1, front.allItems().size()))
                .noneMatch(item -> item.contains("--qwgs-front"));
    }

    @Test
    void hb33ClassicPrintsNoRootCustomCss() {
        ThemeSourceSet sources = own("qwgs-classic-css", baseSupports());
        ResolvedStyles classic = styles(sources, ThemeBundleTest.bundle(sources), Optional.empty());
        assertThat(classic.blockTheme()).isFalse();
        // the theme's root custom CSS is in the merged data, yet no item prints it
        assertThat(classic.merged().rawData().at("/styles/css").asText()).isEqualTo("body{--qwgs-classic:1}");
        FrontStyles front = classic.front(SITE);
        assertThat(front.allItems()).isNotEmpty().noneMatch(item -> item.contains("--qwgs-classic"));
    }

    @Test
    void ha57EmptyFirstItemRegistersNothing() {
        // a classic theme without theme.json, core data or block types: the stylesheet is empty
        ThemeSourceSet sources = own("qwgs-classic", baseSupports());
        ThemeBundle bare = bundle(sources, List.of(), Optional.empty());
        ResolvedStyles empty = styles(sources, bare, Optional.empty());
        assertThat(empty.stylesheet(SITE)).isEmpty();
        assertThat(empty.front(SITE).allItems()).isEmpty();
        assertThat(empty.front(SITE).items(handle -> true)).isEmpty();
    }

    @Test
    void stylesheetIsTheNoTypesCall() {
        ResolvedStyles styles = front(baseSupports());
        String first = styles.stylesheet(SITE);
        String second = styles.stylesheet(SITE);
        assertThat(first)
                .isEqualTo(GlobalStylesheet.of(styles.mergedWithThemeFileUris(SITE), Set.of(), styles.callerFacts())
                        .css())
                .isEqualTo(second)
                .isNotSameAs(second)
                .contains("--qwgs-front-ink");
    }

    @Test
    void frontIsKeptPerAddress() {
        AtomicLong kept = new AtomicLong();
        ThemeSourceSet sources = own("qwgs-front", baseSupports());
        ResolvedStyles styles = ResolvedSiteStyles.of(
                SiteResolution.of(ThemeBundleTest.bundle(sources), Optional.empty(), false),
                true,
                false,
                DirectoryThemeSourceFiles.own("qwgs-front"),
                kept::set);
        FrontStyles first = styles.front("http://a.example");
        assertThat(styles.front("http://a.example")).isSameAs(first);
        long one = kept.get();
        assertThat(one).isGreaterThan(first.allItems().get(0).length());
        FrontStyles second = styles.front("http://b.example");
        assertThat(second).isNotSameAs(first);
        assertThat(kept.get()).isEqualTo(2 * one);
        styles.front("http://c.example");
        styles.front("http://d.example");
        assertThat(kept.get()).isEqualTo(4 * one);
        // the first address was used last but one: the fifth address drops the second, the least recently used
        assertThat(styles.front("http://a.example")).isSameAs(first);
        styles.front("http://e.example");
        assertThat(kept.get()).isEqualTo(4 * one);
        assertThat(styles.front("http://a.example")).isSameAs(first);
        assertThat(styles.front("http://b.example")).isNotSameAs(second).isNotNull();
        assertThat(kept.get()).isEqualTo(4 * one);
    }

    @Test
    void charactersCountTheFontFaces() {
        AtomicLong kept = new AtomicLong();
        ThemeSourceSet sources = own("qwgs-fonts", baseSupports());
        ResolvedStyles styles = ResolvedSiteStyles.of(
                SiteResolution.of(ThemeBundleTest.bundle(sources), Optional.empty(), false),
                true,
                false,
                DirectoryThemeSourceFiles.own("qwgs-fonts"),
                kept::set);
        FrontStyles front = styles.front(SITE);
        assertThat(front.fontFaces()).startsWith("<style class=\"wp-fonts-local\">");

        // the block names, through the style handles of the core blocks whose items a page may leave out
        List<String> handles = new ArrayList<>();
        front.items(handle -> handles.add(handle));
        assertThat(handles).hasSize(front.allItems().size() - 1).allMatch(handle -> handle.startsWith("wp-block-"));
        long expected = front.fontFaces().length();
        for (String item : front.allItems()) {
            expected += item.length();
        }
        for (String handle : handles) {
            expected += ("core/" + handle.substring("wp-block-".length())).length();
        }
        for (String warning : front.warnings()) {
            expected += warning.length();
        }
        assertThat(kept.get()).isEqualTo(expected);
    }

    @Test
    void frontKeepsTextOnly() {
        for (Field field : FrontStyles.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            Type type = field.getGenericType();
            boolean text = type.equals(String.class)
                    || (type instanceof ParameterizedType list
                            && list.getRawType().equals(List.class)
                            && list.getActualTypeArguments()[0].equals(String.class));
            assertThat(text).as(field.getName() + " is " + type).isTrue();
        }
    }

    @Test
    void disableLayoutStylesIsRead() {
        ThemeSourceFiles noLayout = new ThemeSourceFiles() {
            private final DirectoryThemeSourceFiles folders = DirectoryThemeSourceFiles.own("qwgs-front");

            @Override
            public String activeStylesheet() {
                return "qwgs-front";
            }

            @Override
            public Map<String, Optional<String>> installed() {
                return folders.installed();
            }

            @Override
            public Optional<ThemeSourceSet> read(String stylesheet) {
                return folders.dir(stylesheet).map(dir -> folders.sources(stylesheet, noLayoutSupports(), Map.of()));
            }

            @Override
            public String themeFileUri(String stylesheet, String siteUrl, String path) {
                return folders.themeFileUri(stylesheet, siteUrl, path);
            }
        };
        ResolvedStyles read = resolver(noLayout).current();
        assertThat(read.callerFacts().disableLayoutStyles()).isTrue();
        assertThat(read.callerFacts().blockTheme()).isTrue();
        assertThat(read.callerFacts().hasThemeJson()).isTrue();
        ResolvedStyles plain =
                resolver(DirectoryThemeSourceFiles.own("qwgs-front")).current();
        assertThat(plain.callerFacts().disableLayoutStyles()).isFalse();

        // as WordPress: without layout rules every item changes, and fewer block items are left
        FrontStyles without = read.front(SITE);
        FrontStyles with = plain.front(SITE);
        assertThat(without.allItems().get(0)).isNotEqualTo(with.allItems().get(0));
        assertThat(without.allItems().get(0).length())
                .isLessThan(with.allItems().get(0).length());
        assertThat(without.allItems()).hasSizeLessThan(with.allItems().size());
        assertThat(without.items(Set.of("wp-block-paragraph", "wp-block-group")::contains))
                .hasSize(3);
    }

    @Test
    void tt5FrontWithinBound() {
        Assumptions.assumeTrue(Files.isDirectory(RELEASE_THEMES.resolve("twentytwentyfive")), "no release tree");
        DirectoryThemeSourceFiles folders = new DirectoryThemeSourceFiles("twentytwentyfive", List.of(RELEASE_THEMES));
        ThemeSourceSet sources = folders.sources("twentytwentyfive", baseSupports(), Map.of());
        ThemeBundle bundle = ThemeBundleTest.bundle(sources);
        ResolvedStyles styles =
                ResolvedSiteStyles.of(SiteResolution.of(bundle, Optional.empty(), false), true, false, folders);
        long[] first = new long[1];
        FrontStyles built = assertTimeoutPreemptively(Duration.ofSeconds(FIRST_BOUND_SECONDS), () -> {
            long start = System.nanoTime();
            FrontStyles out = styles.front(SITE);
            first[0] = System.nanoTime() - start;
            return out;
        });
        long[] cached = new long[1];
        assertTimeoutPreemptively(Duration.ofSeconds(CACHED_BOUND_SECONDS), () -> {
            long start = System.nanoTime();
            for (int i = 0; i < 1000; i++) {
                assertThat(styles.front(SITE)).isSameAs(built);
            }
            cached[0] = (System.nanoTime() - start) / 1000;
        });
        assertThat(built.allItems()).hasSizeGreaterThan(1);
        System.out.println("front styles of the release's default theme: first " + first[0] / 1_000_000
                + " ms (bound " + FIRST_BOUND_SECONDS + " s), cached " + cached[0] + " ns per read (bound "
                + CACHED_BOUND_SECONDS + " s for 1000 reads)");
    }

    /**
     * The first build: at least eight times its time on the development machine (15 ms in a fresh JVM, 3 ms after the
     * JIT warmed up), rounded up to whole seconds.
     */
    static final int FIRST_BOUND_SECONDS = 2;

    /**
     * 1000 cached reads: 16 ms in a fresh JVM on the development machine (0.3 ms warm); the bound rounded up to a
     * whole second.
     */
    static final int CACHED_BOUND_SECONDS = 1;

    /** A resolver over {@code sources} without a site: it answers the active theme's styles without user data. */
    static GlobalStylesResolver resolver(ThemeSourceFiles sources) {
        BlockTypeRegistry registry = new BlockTypeRegistry() {
            @Override
            public List<BlockType> all() {
                return CoreData.blockTypes();
            }
        };
        return new GlobalStylesResolver(
                sources, registry, new CoreThemeJson(), null, new NoSite(), new Config(64L * 1024 * 1024, 1000));
    }

    /** No current site. */
    static final class NoSite implements SiteContext {

        @Override
        public boolean isResolved() {
            return false;
        }

        @Override
        public SiteId siteId() {
            throw new IllegalStateException("no site");
        }

        @Override
        public SiteInfo site() {
            throw new IllegalStateException("no site");
        }

        @Override
        public SiteFeatures features() {
            throw new IllegalStateException("no site");
        }

        @Override
        public SiteOptions options() {
            throw new IllegalStateException("no site");
        }

        @Override
        public ZoneId zone() {
            throw new IllegalStateException("no site");
        }

        @Override
        public Optional<URI> redirect() {
            return Optional.empty();
        }
    }

    /** The configuration's defaults, with the cache's bounds given. */
    record Config(long maxBytes, int maxSites) implements GlobalStylesConfig {

        @Override
        public UserData userData() {
            return new UserData() {
                @Override
                public boolean guard() {
                    return true;
                }

                @Override
                public OptionalLong maxSpacingScaleSteps() {
                    return OptionalLong.empty();
                }

                @Override
                public OptionalInt maxPresetsPerList() {
                    return OptionalInt.empty();
                }

                @Override
                public OptionalInt maxDepth() {
                    return OptionalInt.empty();
                }
            };
        }

        @Override
        public Cache cache() {
            return new Cache() {
                @Override
                public int maxSites() {
                    return maxSites;
                }

                @Override
                public MemorySize maxBytes() {
                    return new MemorySizeConverter().convert(Long.toString(maxBytes));
                }
            };
        }
    }
}
