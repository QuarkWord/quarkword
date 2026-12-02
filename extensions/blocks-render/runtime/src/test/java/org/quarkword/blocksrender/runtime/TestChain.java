package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.LongFunction;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.chain.AutoEmbedFilter;
import org.quarkword.blocksrender.runtime.chain.AutopFilter;
import org.quarkword.blocksrender.runtime.chain.BlockHooksFilter;
import org.quarkword.blocksrender.runtime.chain.CapitalPDangitFilter;
import org.quarkword.blocksrender.runtime.chain.ContentPassStart;
import org.quarkword.blocksrender.runtime.chain.ContentTagsFilter;
import org.quarkword.blocksrender.runtime.chain.DoBlocksFilter;
import org.quarkword.blocksrender.runtime.chain.DoShortcodeFilter;
import org.quarkword.blocksrender.runtime.chain.InsecureHomeUrlFilter;
import org.quarkword.blocksrender.runtime.chain.RestoredAutopFilter;
import org.quarkword.blocksrender.runtime.chain.RunShortcodeFilter;
import org.quarkword.blocksrender.runtime.chain.ShortcodeUnautopFilter;
import org.quarkword.blocksrender.runtime.chain.SmiliesFilter;
import org.quarkword.blocksrender.runtime.chain.TexturizeFilter;
import org.quarkword.blocksrender.runtime.supports.VisibilityFilter;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.OptionStore;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.ParseOptions;
import org.quarkword.lib.wpformatting.AutopOptions;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.media.runtime.PrependAttachmentFilter;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;
import org.quarkword.testing.wpcoreblocks.TestHeadingRenderer;

/**
 * The {@code the_content} chain outside the container: the module's chain beans, ordered as {@code Filters.ordered}
 * orders them (by {@code @Priority}, then class name), over the harness block types plus {@code test/nested} (a
 * dynamic block whose renderer runs this same chain on its {@code content} attribute, as the php harness's
 * {@code test/nested} does), with the test shortcodes of {@code render-driver.php} mirrored in Java. The site's
 * options are a stub: {@code siteurl} {@code http://example.org}, {@code use_smilies} {@code 1}.
 */
final class TestChain {

    /** The shortcodes the php driver registers for {@code the_content} cases; the Java mirror. */
    static final Map<String, ShortcodeHandler> TEST_SHORTCODES = testShortcodes();

    /** WordPress callback names a case lists under {@code remove}, and the chain bean each stands for. */
    static final Map<String, Class<?>> REMOVABLE = Map.of(
            "run_shortcode", RunShortcodeFilter.class,
            "autoembed", AutoEmbedFilter.class,
            // Task 13
            "prepend_attachment", PrependAttachmentFilter.class,
            "wp_replace_insecure_home_url", InsecureHomeUrlFilter.class);

    private final List<ContentFilter> chain;
    private final Pipeline pipeline;
    private final CoreShortcodes shortcodes;
    private final InsecureHomeUrl insecure;

    private TestChain(
            List<ShortcodeProvider> providers,
            OptionStore options,
            AutopOptions autop,
            Set<Class<?>> without,
            String theme,
            ContentTags contentTags,
            RenderMedia media,
            ThemeSupports supports,
            EmbedShortcode embeds,
            LongFunction<Optional<AttachmentData>> attachments,
            AttachmentImage.SizeOptions sizes,
            Pipeline pipeline,
            int maxDepth) {
        this.shortcodes = new CoreShortcodes(
                providers,
                new CaptionShortcode(supports),
                new GalleryShortcode(media, supports),
                List.of(new AudioShortcode(media, supports, null), new VideoShortcode(media, supports, null)));
        // E3 Task 10: block visibility, so a hidden block inside one an excerpt keeps whole is hidden as in WordPress
        // Task 15: a page renders through the pipeline with every block support
        this.pipeline = pipeline != null
                ? pipeline
                : new Pipeline(
                        types(),
                        TestBlocks.filters(List.of(), List.of(new VisibilityFilter(new ClassicGlobalSettings()))),
                        Pipeline.parseOptions(maxDepth));
        List<ContentFilter> beans = new ArrayList<>(List.of(
                new ContentPassStart(),
                new BlockHooksFilter(TestBlocks.blockHooks(List.of()).withMaxDepth(maxDepth), theme(theme)),
                new RunShortcodeFilter(embeds),
                new AutoEmbedFilter(embeds),
                new DoBlocksFilter(this.pipeline),
                new TexturizeFilter(shortcodes),
                new AutopFilter(autop),
                new ShortcodeUnautopFilter(shortcodes),
                new RestoredAutopFilter(autop),
                new CapitalPDangitFilter(),
                new DoShortcodeFilter(shortcodes),
                new SmiliesFilter(options)));
        if (contentTags != null) {
            beans.add(new ContentTagsFilter(contentTags));
        }
        // Task 13: prepend_attachment (media's bean, over the attachments the builder names) and the insecure URLs
        beans.add(
                new PrependAttachmentFilter(attachments, () -> sizes, new ScopeContentPlayers(media, supports, null)));
        this.insecure = new InsecureHomeUrl(options);
        beans.add(new InsecureHomeUrlFilter(insecure));
        beans.removeIf(bean -> without.contains(bean.getClass()));
        beans.sort(Comparator.<ContentFilter>comparingInt(TestChain::priority)
                .reversed()
                .thenComparing(bean -> bean.getClass().getName()));
        this.chain = List.copyOf(beans);
    }

    /** The chain with the test shortcodes, the stub options and the default autop limit. */
    static TestChain standard() {
        return builder().build();
    }

    static Builder builder() {
        return new Builder();
    }

    /** The ordered beans. */
    List<ContentFilter> beans() {
        return chain;
    }

    Pipeline pipeline() {
        return pipeline;
    }

    CoreShortcodes shortcodes() {
        return shortcodes;
    }

    /** Task 13: the insecure-URL replacement over this chain's options, for the excerpt chain. */
    InsecureHomeUrl insecureHomeUrl() {
        return insecure;
    }

    /** {@code apply_filters('the_content', html)} for {@code ctx}, inside the current scope or a fresh one. */
    String run(String html, RenderContext ctx) {
        return ScopeAccess.run(() -> Filters.apply(chain, html, (filter, value) -> filter.apply(value, ctx)));
    }

    String run(String html) {
        return run(html, TestBlocks.Context.of(7, "post"));
    }

    static int priority(ContentFilter bean) {
        Priority priority = bean.getClass().getAnnotation(Priority.class);
        return priority == null ? 0 : priority.value();
    }

    /**
     * The harness types, the WordPress core types of {@code testing/wp-core-blocks} (the harness types win on a
     * clash) with the heading renderer that adds {@code wp-block-heading}, plus {@code test/nested}, whose renderer
     * runs this chain on the {@code content} attribute, and {@code core/freeform} (the wrapper the block-hooks pass
     * leaves around classic text with odd-spaced delimiters; WordPress gives a core block without a {@code style}
     * entry the handle {@code wp-block-{name}}).
     */
    private BlockTypes types() {
        Map<String, BlockType> types = new LinkedHashMap<>();
        for (BlockType type : TestBlocks.all()) {
            types.put(type.name(), type);
        }
        for (BlockType type : CoreBlockFixtures.types()) {
            types.putIfAbsent(type.name(), type);
        }
        types.put(
                "test/nested",
                BlockType.builder("test/nested")
                        .attributes(TestBlocks.object("{\"content\":{\"type\":\"string\",\"default\":\"\"}}"))
                        .build());
        types.put(
                "core/freeform",
                BlockType.builder("core/freeform")
                        .styleHandles(List.of("wp-block-freeform"))
                        .build());
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>(TestBlocks.renderers());
        TestHeadingRenderer heading = new TestHeadingRenderer();
        renderers.put(heading.blockName(), heading);
        renderers.put("test/nested", new TestBlocks.Renderer("test/nested", false, c -> {
            Optional<RenderPost> post = ScopeAccess.current().currentPost();
            return "<nested>" + run(c.attributes().path("content").asText(), new TestBlocks.Context(post))
                    + "</nested>";
        }));
        Map<String, ObjectNode> schemas = new LinkedHashMap<>();
        types.forEach((name, type) -> schemas.put(name, BlockSupports.attributes(type)));
        return new BlockTypes(
                name -> Optional.ofNullable(types.get(name)),
                name -> Optional.ofNullable(renderers.get(name)),
                type -> schemas.get(type.name()).deepCopy());
    }

    private static Map<String, ShortcodeHandler> testShortcodes() {
        Map<String, ShortcodeHandler> codes = new LinkedHashMap<>();
        codes.put("u", (sc, ctx) -> "http://x.org/" + sc.attributes().get("p").orElse(""));
        codes.put("q", (sc, ctx) -> "a\"b<c>");
        codes.put("qt", (sc, ctx) -> "\"" + sc.content() + "\" -- raw");
        codes.put("blk", (sc, ctx) -> "<div>\n\n" + sc.content() + "\n\n</div>");
        codes.put("wp", (sc, ctx) -> "Wordpress");
        codes.put("n", (sc, ctx) -> "<n>" + ctx.expand(sc.content()) + "</n>");
        return Collections.unmodifiableMap(codes);
    }

    /** A provider of the given handlers. */
    static ShortcodeProvider provider(Map<String, ShortcodeHandler> handlers) {
        return () -> handlers;
    }

    /** The stub option store: {@code siteurl} and {@code use_smilies} for every site. */
    static OptionStore options(String siteurl, String useSmilies) {
        return new OptionStore() {
            @Override
            public Optional<JsonNode> find(SiteId site, String name) {
                return switch (name) {
                    case "siteurl" -> Optional.ofNullable(siteurl).map(TextNode::valueOf);
                    case "use_smilies" -> Optional.ofNullable(useSmilies).map(TextNode::valueOf);
                    default -> Optional.empty();
                };
            }

            @Override
            public Map<String, JsonNode> autoloaded(SiteId site) {
                return Map.of();
            }
        };
    }

    /** The synthetic theme with the module's defaults and the given stylesheet. */
    static ThemeSupports theme(String stylesheet) {
        return new ThemeSupports() {
            @Override
            public boolean has(String feature) {
                return Set.of("html5", "responsive-embeds", "align-wide").contains(feature);
            }

            @Override
            public boolean has(String feature, String argument) {
                return "html5".equals(feature)
                        && Set.of(
                                        "comment-form",
                                        "comment-list",
                                        "search-form",
                                        "gallery",
                                        "caption",
                                        "style",
                                        "script")
                                .contains(argument);
            }

            @Override
            public OptionalInt contentWidth() {
                return OptionalInt.empty();
            }

            @Override
            public String stylesheet() {
                return stylesheet;
            }

            @Override
            public boolean blockTheme() {
                return false;
            }
        };
    }

    /** Task 10: a classic theme that declares no supports, as the driver's {@code qwclassic}. */
    static ThemeSupports classicSupports() {
        return new ThemeSupports() {
            @Override
            public boolean has(String feature) {
                return false;
            }

            @Override
            public boolean has(String feature, String argument) {
                return false;
            }

            @Override
            public OptionalInt contentWidth() {
                return OptionalInt.empty();
            }

            @Override
            public String stylesheet() {
                return "qwclassic";
            }

            @Override
            public boolean blockTheme() {
                return false;
            }
        };
    }

    /** Task 11: {@code supports} with the given content width. */
    static ThemeSupports withContentWidth(ThemeSupports supports, OptionalInt width) {
        return new ThemeSupports() {
            @Override
            public boolean has(String feature) {
                return supports.has(feature);
            }

            @Override
            public boolean has(String feature, String argument) {
                return supports.has(feature, argument);
            }

            @Override
            public OptionalInt contentWidth() {
                return width;
            }

            @Override
            public String stylesheet() {
                return supports.stylesheet();
            }

            @Override
            public boolean blockTheme() {
                return supports.blockTheme();
            }
        };
    }

    static final class Builder {
        private final List<ShortcodeProvider> providers = new ArrayList<>(List.of(TestChain.provider(TEST_SHORTCODES)));
        private OptionStore options = TestChain.options("http://example.org", "1");
        private AutopOptions autop = AutopOptions.defaults();
        private final Set<Class<?>> without = new HashSet<>();
        private String theme = RenderFunctions.THEME;
        private ContentTags contentTags;
        private RenderMedia media = FixtureRenderMedia.standard();
        private ThemeSupports supports = TestChain.classicSupports();
        private EmbedShortcode embeds;
        private LongFunction<Optional<AttachmentData>> attachments = FixtureRenderMedia.standard()::data;
        private AttachmentImage.SizeOptions sizes =
                FixtureRenderMedia.standard().sizeOptions();
        private Pipeline pipeline;
        private int maxDepth = ParseOptions.MAX_DEPTH_LIMIT;

        Builder provider(ShortcodeProvider provider) {
            providers.add(provider);
            return this;
        }

        Builder options(OptionStore options) {
            this.options = options;
            return this;
        }

        Builder autop(AutopOptions autop) {
            this.autop = autop;
            return this;
        }

        /** Leaves out the beans the WordPress callback names stand for (unknown names are ignored). */
        Builder remove(Collection<String> callbacks) {
            for (String name : callbacks) {
                Class<?> bean = REMOVABLE.get(name);
                if (bean != null) {
                    without.add(bean);
                }
            }
            return this;
        }

        Builder theme(String theme) {
            this.theme = theme;
            return this;
        }

        /**
         * Task 9: adds {@code wp_filter_content_tags} (priority 12) over {@code media}; the chain has none unless
         * asked, as the earlier tasks' expectations were written without it.
         */
        Builder contentTags(RenderMedia media) {
            this.contentTags = new ContentTags(media, new LoadingOptimization(true));
            return this;
        }

        Builder contentTags(ContentTags tags) {
            this.contentTags = tags;
            return this;
        }

        /** Task 10: the attachments the gallery reads (by default the fixtures of {@link FixtureRenderMedia}). */
        Builder media(RenderMedia media) {
            this.media = media;
            return this;
        }

        /**
         * Task 10: the theme supports of the caption and gallery markup (by default none, as the driver's classic
         * theme {@code qwclassic} declares none).
         */
        Builder supports(ThemeSupports supports) {
            this.supports = supports;
            return this;
        }

        /**
         * The embed shortcode of run_shortcode and autoembed (by default one whose oEmbed service knows no
         * provider, over meta in memory).
         */
        Builder embeds(EmbedShortcode embeds) {
            this.embeds = embeds;
            return this;
        }

        /**
         * Task 13: the attachments {@code prepend_attachment} reads (by default the fixtures of
         * {@link FixtureRenderMedia}, with WordPress's default sizes).
         */
        Builder attachments(LongFunction<Optional<AttachmentData>> attachments, AttachmentImage.SizeOptions sizes) {
            this.attachments = attachments;
            this.sizes = sizes;
            return this;
        }

        /** Task 15: the pipeline of {@code do_blocks} (by default the harness types with block visibility only). */
        Builder pipeline(Pipeline pipeline) {
            this.pipeline = pipeline;
            return this;
        }

        /**
         * The nesting depth the block-hooks pass and {@code do_blocks} parse (by default the parser's own cap, 1,024;
         * the application's default is {@code quarkword.blocks-render.max-depth}'s 512).
         */
        Builder maxDepth(int maxDepth) {
            this.maxDepth = maxDepth;
            return this;
        }

        TestChain build() {
            EmbedShortcode embed = embeds != null
                    ? embeds
                    : TestEmbeds.shortcode(
                            TestEmbeds.Canned.noProviders(), new TestEmbeds.MapMeta(), supports, options, 20);
            return new TestChain(
                    providers,
                    options,
                    autop,
                    without,
                    theme,
                    contentTags,
                    media,
                    supports,
                    embed,
                    attachments,
                    sizes,
                    pipeline,
                    maxDepth);
        }
    }
}
