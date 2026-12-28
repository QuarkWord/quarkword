package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.runtime.supports.ChildLayout;
import org.quarkword.blocksrender.runtime.supports.CustomCssProcessor;
import org.quarkword.blocksrender.runtime.supports.DefaultFluidTypography;
import org.quarkword.blocksrender.runtime.supports.DefaultViewportMediaQueries;
import org.quarkword.blocksrender.runtime.supports.FixedGlobalSettings;
import org.quarkword.blocksrender.runtime.supports.GapValues;
import org.quarkword.blocksrender.runtime.supports.LayoutStyle;
import org.quarkword.blocksrender.runtime.supports.SettingsSnapshot;
import org.quarkword.blocksrender.runtime.supports.StateRules;
import org.quarkword.blocksrender.runtime.supports.StateSelector;
import org.quarkword.blocksrender.runtime.supports.SupportTestBlocks;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.blocksrender.runtime.supports.SupportsAccess;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.blocksrender.runtime.supports.wrapper.BorderSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.ColorsSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.DimensionsSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.GeneratedClassNameSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.SpacingSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.TypographySupport;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.core.OptionStore;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.media.ImageSizeDefinition;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.media.markup.MediaPlayers;
import org.quarkword.media.markup.PlayerCounters;
import org.quarkword.posts.InternalPostMeta;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;
import org.quarkword.testing.wpcoreblocks.TestHeadingRenderer;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * QuarkWord's side of the render parity tier: the answer of the function {@code fn} on the input {@code in}, in the
 * shape the php driver writes as {@code out}. Empty while QuarkWord has no implementation of {@code fn} yet; the
 * parity test then only checks that WordPress answered. The cases of one request group
 * share one render scope, as they share one WordPress request in the driver, so the queued handles accumulate.
 */
final class RenderFunctions {

    private final GlobalSettings settings;
    private final Map<String, RequestRenderScope> scopes = new HashMap<>();
    private final Map<Long, String> fixturePostTypes = fixturePostTypes();
    /** The theme of the case being answered; a request group's scope takes its style registry. */
    private String caseTheme = THEME;

    RenderFunctions(GlobalSettings settings) {
        this.settings = settings;
    }

    Optional<JsonNode> ours(RecordedRenderCase c) {
        caseTheme = c.theme();
        return switch (c.fn()) {
            case "settings" -> Optional.of(settings());
            case "do_blocks", "render_block" -> Optional.of(blocks(c.fn(), c.request(), c.theme(), c.in()));
            case "apply_block_hooks" -> Optional.of(blockHooks(c.request(), c.in()));
            case "unique_ids" -> Optional.of(uniqueIds(c.request(), c.in()));
            case "stored_styles" -> Optional.of(storedStyles(c.in()));
            case "the_content" -> Optional.of(theContent(c.request(), c.in()));
            case "the_title" -> Optional.of(theTitle(c.request(), c.in()));
            case "get_the_excerpt", "the_excerpt", "excerpt_remove_blocks" ->
                Optional.of(excerpt(c.fn(), c.request(), c.theme(), c.in()));
            case "content_tags" -> Optional.of(TextNode.valueOf(contentTags(c.request(), c.in())));
            case "attachment_image" -> Optional.of(attachmentImage(c.request(), c.in()));
            case "do_shortcode" -> Optional.of(TextNode.valueOf(doShortcode(c.request(), c.theme(), c.in())));
            case "av_players" -> Optional.of(avPlayers(c.request(), c.in()));
            case "with_options" -> withOptions(c);
            case "attachment_page" -> Optional.of(attachmentPage(c.request(), c.in()));
            case "insecure_home_url" -> Optional.of(insecureHomeUrl(c.in()));
            case "page" -> Optional.of(TextNode.valueOf(page(c.theme(), c.in())));
            // the reader-cases family
            case ReaderCases.RENDER -> Optional.of(supportsRender(c.request(), c.theme(), c.in()));
            case ReaderCases.CALL -> supportsCall(c.theme(), c.in());
            case ReaderCases.DUMP_THEME ->
                Optional.of(ThemeFixture.load(c.theme()).json());
            default -> throw new IllegalArgumentException("unknown parity fn " + c.fn());
        };
    }

    private ObjectNode settings() {
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.put("theme_has_theme_json", settings.themeHasThemeJson());
        out.set("settings", settings.settings());
        out.set("styles", settings.styles());
        return out;
    }

    /**
     * {@code do_blocks} or {@code render_block} with the block supports of the case's theme, the test filters and the
     * post the case names, then the request's {@code block-supports} store.
     */
    private ObjectNode blocks(String fn, String request, String theme, ObjectNode in) {
        List<String> filters = new ArrayList<>();
        for (JsonNode name : in.path("filters")) {
            filters.add(name.asText());
        }
        Pipeline pipeline = SupportsPipelines.pipeline(theme, filters);
        Optional<RenderPost> post = post(in.get("post"));
        String content = in.path("content").asText("");
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        return ScopeAccess.runIn(scope, () -> {
            String html = SupportsHarness.inTheme(theme, () -> {
                if ("render_block".equals(fn)) {
                    Block first = WpBlocks.parse(content).get(0);
                    return post.isPresent()
                            ? scope.withPost(post, () -> pipeline.renderBlock(first))
                            : pipeline.renderBlock(first);
                }
                return pipeline.doBlocks(content, new TestBlocks.Context(post));
            });
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.put("out", html);
            out.put(
                    "styles",
                    StyleEngine.stylesheetFromContext(
                            scope.styleStores(),
                            "block-supports",
                            StylesheetOptions.defaults().withPrettify(false)));
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    /** The case's post: a fixture id, or {@code {"ID", "post_type"}} for an ad-hoc one. */
    private Optional<RenderPost> post(JsonNode node) {
        if (node == null || node.isNull()) {
            return Optional.empty();
        }
        if (node.isObject()) {
            return Optional.of(TestBlocks.post(
                    node.get("ID").asLong(), node.path("post_type").asText("post")));
        }
        long id = node.asLong();
        String type = fixturePostTypes.get(id);
        if (type == null) {
            throw new IllegalArgumentException("no fixture post " + id);
        }
        return Optional.of(TestBlocks.post(id, type));
    }

    private static Map<Long, String> fixturePostTypes() {
        try (InputStream stream = RenderFunctions.class.getResourceAsStream("/render-fixtures.json")) {
            if (stream == null) {
                throw new IllegalStateException("missing test resource /render-fixtures.json");
            }
            Map<Long, String> types = new HashMap<>();
            for (JsonNode row : OracleJson.MAPPER.readTree(stream).path("posts")) {
                types.put(row.get("ID").asLong(), row.path("post_type").asText("post"));
            }
            return types;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
    /** A request group's scope, whose style queue takes the handles the case's theme registers. */
    private RequestRenderScope newScope() {
        return new RequestRenderScope(styleRegistry(caseTheme));
    }

    /**
     * The style handles WordPress registers on {@code theme}: the core blocks' (a block theme's include the
     * {@code -theme} handles) and the php harness's own. The themes without a fixture ({@code quarkword}) are classic.
     */
    static FixtureStyleRegistry styleRegistry(String theme) {
        return FixtureStyleRegistry.of(BLOCK_THEMES.computeIfAbsent(
                theme,
                t -> ThemeFixture.THEMES.contains(t)
                        && ThemeFixture.load(t).themeSupports().blockTheme()));
    }

    private static final Map<String, Boolean> BLOCK_THEMES = new ConcurrentHashMap<>();

    /** The driver's theme: {@code QW_THEME}, by default {@code qwclassic}. */
    static final String THEME = Optional.ofNullable(System.getenv("QW_THEME")).orElse("qwclassic");

    /**
     * {@code apply_block_hooks_to_content_from_post_object} with the hooked test types the case names registered,
     * the post the case names (its {@code meta} as stored values) as the current post, and the driver's theme.
     */
    private ObjectNode blockHooks(String request, ObjectNode in) {
        List<String> types = new ArrayList<>();
        for (JsonNode name : in.path("types")) {
            types.add(name.asText());
        }
        BlockHooks hooks = TestBlocks.blockHooks(types);
        Optional<RenderPost> post = post(in.get("post"));
        if (post.isPresent() && in.path("meta").isObject()) {
            Map<String, List<JsonNode>> meta = new LinkedHashMap<>();
            in.get("meta").properties().forEach(e -> {
                List<JsonNode> values = new ArrayList<>();
                e.getValue().forEach(values::add);
                meta.put(e.getKey(), values);
            });
            RenderPost p = post.get();
            post = Optional.of(TestBlocks.post(p.id().value(), p.type(), meta));
        }
        String content = in.path("content").asText("");
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        Optional<RenderPost> current = post;
        return ScopeAccess.runIn(scope, () -> {
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.put("out", hooks.apply(content, current, THEME));
            out.put("styles", "");
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    /**
     * The driver's {@code unique_ids}: the request's counters and {@code wp_unique_id_from_values}. A prefix
     * that is not text is WordPress's {@code ""} for the prefixed ids and its string value for the shared
     * counter.
     */
    private ArrayNode uniqueIds(String request, ObjectNode in) {
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        ArrayNode out = OracleJson.MAPPER.createArrayNode();
        for (JsonNode call : in.path("calls")) {
            JsonNode prefix = call.path("prefix");
            String text = prefix.isMissingNode() || prefix.isNull() ? "" : prefix.asText();
            switch (call.path("fn").asText()) {
                case "unique_id" -> out.add(scope.uniqueId(text));
                case "unique_prefixed_id" -> out.add(scope.uniquePrefixedId(prefix.isTextual() ? text : ""));
                case "from_values" -> out.add(WpIds.fromValues(call.path("data"), text));
                default -> throw new IllegalArgumentException("unknown unique_ids call " + call.path("fn"));
            }
        }
        return out;
    }

    /**
     * The driver's {@code stored_styles} on a fresh scope whose {@code scriptDebug} is the case's
     * {@code prettify}: the rules stored through the style engine with the context, the inline css and the enqueues
     * on the collector, then the printed stored styles and the bare support tags.
     */
    private ObjectNode storedStyles(ObjectNode in) {
        RequestRenderScope scope = new RequestRenderScope(
                in.path("prettify").asBoolean(false), ScopeContentMedia.DEFAULT_THRESHOLD, styleRegistry(caseTheme));
        for (JsonNode batch : in.path("rules")) {
            List<CssRuleEntry> entries = new ArrayList<>();
            for (JsonNode rule : batch.path("rules")) {
                JsonNode selector = rule.path("selector");
                JsonNode group = rule.path("rules_group");
                entries.add(new CssRuleEntry(
                        selector.isTextual() ? selector.asText() : null,
                        rule.path("declarations"),
                        null,
                        group.isTextual() ? group.asText() : null));
            }
            String context = batch.path("context").asText("block-supports");
            StyleEngine.stylesheetFromCssRules(
                    entries, StylesheetOptions.defaults().withContext(scope.styleStores(), context));
        }
        AssetCollector assets = scope.assets();
        for (JsonNode inline : in.path("inline")) {
            assets.addInlineStyle(
                    inline.path("handle").asText(), inline.path("css").asText());
        }
        for (JsonNode handle : in.path("enqueue")) {
            assets.enqueueStyle(handle.asText());
        }
        for (JsonNode support : in.path("support")) {
            assets.addSupportStyle(
                    support.path("css").asText(), support.path("priority").asInt(10));
        }
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.put("stored", assets.printStoredStyles());
        out.put("support", assets.printSupportStyles());
        return out;
    }

    /**
     * The driver's {@code the_content}: the chain of {@link TestChain} (the test shortcodes, the stub options
     * with {@code siteurl} {@code http://example.org} as the driver's boot has) on the request group's scope, so the
     * cases of a group see one WordPress request's hook state, for the post the case names; the beans the case's
     * {@code remove} list names are left out where QuarkWord has them.
     */
    private ObjectNode theContent(String request, ObjectNode in) {
        if (in.has("http")) {
            // embeds: canned oEmbed answers
            return embedContent(request, in);
        }
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        TestChain chain = chains.computeIfAbsent(remove, RenderFunctions::chain);
        Optional<RenderPost> post = post(in.get("post"));
        String content = in.path("content").asText("");
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        return ScopeAccess.runIn(scope, () -> {
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.put("out", chain.run(content, new TestBlocks.Context(post)));
            out.put("styles", "");
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    private final Map<List<String>, TestChain> chains = new HashMap<>();

    // --- the title and excerpt chains ------------------------------------------------------------------------

    /** The driver's {@code the_title}: the title chain over the request group's chain, for the post the case names. */
    private ObjectNode theTitle(String request, ObjectNode in) {
        TestExcerpts excerpts = excerpts(List.of());
        Optional<RenderPost> post = post(in.get("post"));
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        return ScopeAccess.runIn(scope, () -> {
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.put(
                    "out",
                    excerpts.title(in.path("title").asText(""), new TestExcerpts.Ctx(post, OptionalInt.empty())));
            out.put("styles", "");
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    /**
     * The driver's {@code get_the_excerpt}, {@code the_excerpt} and {@code excerpt_remove_blocks}: the excerpt chains
     * of {@link TestExcerpts} over the chain whose beans the case's {@code remove} list leaves out, its blocks rendered
     * with the block supports of the case's theme ({@link SupportsPipelines}), for an ad-hoc post
     * with the case's content and excerpt ({@code null}: no post), with the case's {@code excerpt_length}, on the
     * request group's scope.
     */
    private ObjectNode excerpt(String fn, String request, String theme, ObjectNode in) {
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        List<String> removeExcerpt = new ArrayList<>();
        for (JsonNode name : in.path("remove_excerpt")) {
            removeExcerpt.add(name.asText());
        }
        TestExcerpts excerpts = excerpts(remove, removeExcerpt, theme);
        String content = in.path("content").asText("");
        String excerpt = in.path("excerpt").asText("");
        JsonNode postNode = in.get("post");
        Optional<RenderPost> post = postNode == null || postNode.isNull()
                ? Optional.empty()
                : Optional.of(new RenderPost(
                        PostId.of(postNode.path("ID").asLong()),
                        postNode.path("post_type").asText("post"),
                        "publish",
                        Optional.empty(),
                        content,
                        excerpt,
                        "",
                        Map.of()));
        JsonNode length = in.get("excerpt_length");
        TestExcerpts.Ctx ctx = new TestExcerpts.Ctx(
                post, length == null || length.isNull() ? OptionalInt.empty() : OptionalInt.of(length.asInt()));
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        return ScopeAccess.runIn(scope, () -> {
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            String answer = SupportsHarness.inTheme(theme, () -> switch (fn) {
                case "get_the_excerpt" -> excerpts.getTheExcerpt(excerpt, ctx);
                case "the_excerpt" -> excerpts.rendered(excerpt, ctx);
                default ->
                    post.isPresent()
                            ? scope.withPost(post, () -> excerpts.blocks().remove(content))
                            : excerpts.blocks().remove(content);
            });
            out.put("out", answer);
            // the block-supports store's CSS (block visibility inside a kept block stores its rules)
            out.put(
                    "styles",
                    StyleEngine.stylesheetFromContext(
                            scope.styleStores(),
                            "block-supports",
                            StylesheetOptions.defaults().withPrettify(false)));
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    private TestExcerpts excerpts(List<String> remove) {
        return excerpts(remove, List.of("wp_filter_content_tags"));
    }

    /** The excerpt chains, with {@code wp_filter_content_tags} on the_excerpt unless the case removes it. */
    private TestExcerpts excerpts(List<String> remove, List<String> removeExcerpt) {
        return excerpts(chains.computeIfAbsent(remove, RenderFunctions::chain), removeExcerpt);
    }

    /** {@link #excerpts(List, List)} over a chain whose blocks render with the block supports of {@code theme}. */
    private TestExcerpts excerpts(List<String> remove, List<String> removeExcerpt, String theme) {
        TestChain chain = supportsChains.computeIfAbsent(
                theme + "|" + remove,
                k -> chainBuilder(remove)
                        .pipeline(SupportsPipelines.pipeline(theme))
                        .build());
        return excerpts(chain, removeExcerpt);
    }

    private TestExcerpts excerpts(TestChain chain, List<String> removeExcerpt) {
        return excerptChains
                .computeIfAbsent(chain, k -> new HashMap<>())
                .computeIfAbsent(
                        removeExcerpt.contains("wp_filter_content_tags"),
                        without -> without
                                ? TestExcerpts.of(chain)
                                : TestExcerpts.of(chain, contentTags(FixtureRenderMedia.standard(), true)));
    }

    /** The chain without the beans {@code remove} names; {@code wp_filter_content_tags} unless named. */
    private static TestChain chain(List<String> remove) {
        return chainBuilder(remove).build();
    }

    private static TestChain.Builder chainBuilder(List<String> remove) {
        // the options of a with_options case
        TestChain.Builder builder = TestChain.builder().remove(remove).options(CASE_OPTIONS);
        if (!remove.contains("wp_filter_content_tags")) {
            builder.contentTags(FixtureRenderMedia.standard());
        }
        return builder;
    }

    private final Map<String, TestChain> supportsChains = new HashMap<>();

    private final Map<TestChain, Map<Boolean, TestExcerpts>> excerptChains = new HashMap<>();

    // --- the reader-cases family ----------------------------------------------------------------------

    /**
     * The block types of the supports parity: the harness types of {@link TestBlocks} (their {@code core/paragraph}
     * and {@code core/group} carry the style handles the php harness queues, so they win over the fixture copies), the
     * WordPress core types of {@code testing/wp-core-blocks} (all of them, as WordPress registers them) and the probe
     * types of {@link SupportTestBlocks}.
     */
    static BlockTypes supportsTypes() {
        Map<String, BlockType> types = new LinkedHashMap<>();
        for (BlockType type : TestBlocks.all()) {
            types.put(type.name(), type);
        }
        for (BlockType type : CoreTypes.ALL) {
            types.putIfAbsent(type.name(), type);
        }
        for (BlockType type : SupportTestBlocks.types()) {
            types.put(type.name(), type);
        }
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>(TestBlocks.renderers());
        TestHeadingRenderer heading = new TestHeadingRenderer();
        renderers.put(heading.blockName(), heading);
        renderers.putAll(SupportTestBlocks.renderers());
        Map<String, ObjectNode> attributes = new LinkedHashMap<>();
        types.forEach((name, type) -> attributes.put(name, BlockSupports.attributes(type)));
        return new BlockTypes(
                name -> Optional.ofNullable(types.get(name)),
                name -> Optional.ofNullable(renderers.get(name)),
                type -> attributes.get(type.name()).deepCopy());
    }

    /** Every WordPress core block type, as WordPress registers them all; built once. */
    static final class CoreTypes {
        static final List<BlockType> ALL = CoreBlockFixtures.all().blockTypes();

        private CoreTypes() {}
    }

    private static final BlockTypes SUPPORTS_TYPES = supportsTypes();

    static {
        // the probe renderers write the wrapper attributes through the module's wrapper beans
        SupportsHarness.install();
    }

    /**
     * The driver's {@code supports_render}: {@code do_blocks(markup)} on the request group's scope with a fresh
     * block-supports store (the recordings emptied the stores before every case), the case's extra wrapper attributes
     * in place, then the store's CSS. The inline styles, the duotone collections and the "after" probes are
     * further fields.
     */
    private ObjectNode supportsRender(String request, String theme, ObjectNode in) {
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        JsonNode extra = in.get("extra");
        SupportTestBlocks.extra = extra instanceof ObjectNode o ? o.deepCopy() : OracleJson.MAPPER.createObjectNode();
        String markup = in.path("markup").asText("");
        return ScopeAccess.runIn(scope, () -> {
            scope.styleStores().clear();
            // the case's theme.json block style variations (as bt-110 has them), for the request group
            JsonNode themeJson = in.path("themeJson");
            Optional<ObjectNode> variationStyles =
                    LibraryVariationCss.of(theme).stylesWithVariationsOf(themeJson, in.path("blockStyles"));
            // the case's theme.json viewport breakpoints (as bt-141 has them), for the request group
            if (themeJson.has("version") && themeJson.path("settings").has("viewport")) {
                FixedGlobalSettings fixture = ThemeFixture.load(theme).globalSettings();
                ObjectNode settings = fixture.settings().deepCopy();
                ObjectNode given = viewportOverride(themeJson.path("settings").get("viewport"));
                if (given.isEmpty()) {
                    // nothing valid: the theme's breakpoints are gone and WordPress's defaults apply
                    settings.remove("viewport");
                } else if (settings.get("viewport") instanceof ObjectNode existing) {
                    // the valid breakpoints merged into the theme's map
                    given.properties().forEach(e -> existing.set(e.getKey(), e.getValue()));
                } else {
                    settings.set("viewport", given);
                }
                SettingsSnapshot.of(
                        scope,
                        new FixedGlobalSettings(
                                settings,
                                variationStyles.map(JsonNode.class::cast).orElseGet(fixture::styles),
                                fixture.themeHasThemeJson()));
            } else if (variationStyles.isPresent()) {
                FixedGlobalSettings fixture = ThemeFixture.load(theme).globalSettings();
                SettingsSnapshot.of(
                        scope,
                        new FixedGlobalSettings(
                                fixture.settings(), variationStyles.get(), fixture.themeHasThemeJson()));
            }
            // the case's theme.json block duotone and duotone presets
            DuotoneHarness.installThemeJson(scope, theme, in);
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            // the theme's pipeline carries the support filters on the theme's settings
            // the probe renderers on the theme's wrapper (its typography support reads the theme's settings)
            out.put(
                    "html",
                    SupportsHarness.inTheme(
                            theme, () -> SupportsPipelines.pipeline(theme).doBlocks(markup, TestBlocks.Context.NONE)));
            out.put(
                    "css",
                    StyleEngine.stylesheetFromContext(
                            scope.styleStores(),
                            "block-supports",
                            StylesheetOptions.defaults().withPrettify(false)));
            // the inline CSS of the variation and custom CSS handles, accumulated over the request group
            ObjectNode inline = out.putObject("inline");
            SupportsPipelines.inlineStyles(scope).forEach(inline::put);
            // what the duotone support collected over the request group
            out.set("duotone", DuotoneHarness.collected(scope));
            // the bare support style tags (block-level presets) where the page prints them
            JsonNode after = in.get("after");
            String probe =
                    after != null && after.isTextual() ? supportStylesAfter(theme, after.textValue(), scope) : null;
            if (probe != null) {
                out.put("after", probe);
            }
            return out;
        });
    }

    /**
     * What a theme.json {@code settings.viewport} given through {@code wp_theme_json_data_theme} contributes, as
     * php answers {@code wp_get_global_settings(['viewport'])} after it: only {@code mobile} and {@code tablet}
     * values that are text of digits, an optional fraction and {@code px}, {@code em} or {@code rem} (trimmed), and
     * {@code tablet} only when it is wider than the given {@code mobile} (em and rem count 16px). The theme's
     * breakpoints then take these values; with none, WordPress drops the theme's breakpoints. Data without a
     * {@code version} leaves the theme's breakpoints alone (the caller's check).
     */
    static ObjectNode viewportOverride(JsonNode viewport) {
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        if (viewport == null || !viewport.isObject()) {
            return out;
        }
        String mobile = breakpoint(viewport.get("mobile"));
        String tablet = breakpoint(viewport.get("tablet"));
        if (mobile != null && tablet != null && !(breakpointPixels(tablet) > breakpointPixels(mobile))) {
            tablet = null;
        }
        if (mobile != null) {
            out.put("mobile", mobile);
        }
        if (tablet != null) {
            out.put("tablet", tablet);
        }
        return out;
    }

    private static String breakpoint(JsonNode value) {
        if (value == null || !value.isTextual()) {
            return null;
        }
        String text = value.textValue();
        int start = 0;
        int end = text.length();
        while (start < end && " \t\n\r\0\u000B".indexOf(text.charAt(start)) >= 0) {
            start++;
        }
        while (end > start && " \t\n\r\0\u000B".indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        text = text.substring(start, end);
        int i = 0;
        int digits = 0;
        while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
            i++;
            digits++;
        }
        if (i < text.length() && text.charAt(i) == '.') {
            i++;
            int fraction = 0;
            while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
                i++;
                fraction++;
            }
            if (fraction == 0) {
                return null;
            }
        } else if (digits == 0) {
            return null;
        }
        String unit = text.substring(i);
        return "px".equals(unit) || "em".equals(unit) || "rem".equals(unit) ? text : null;
    }

    private static double breakpointPixels(String breakpoint) {
        int unit = breakpoint.length() - (breakpoint.endsWith("rem") ? 3 : 2);
        double value = Double.parseDouble(breakpoint.substring(0, unit));
        return breakpoint.endsWith("px") ? value : value * 16;
    }

    /**
     * The driver's "after" probes on the support style tags of the request group: {@code head_styles} (the
     * inner text of every bare style tag in the head, joined by line feeds), {@code presets_placement} (whether the
     * {@code brand} preset variable reached the head or the footer) and {@code support_styles} (each tag's text after
     * {@code head } or {@code footer }); a block theme prints them in the head, a classic theme in the footer. Null for
     * the other probes, which this harness does not answer.
     */
    private static String supportStylesAfter(String theme, String probe, RequestRenderScope scope) {
        List<String> tags = new ArrayList<>();
        String printed = scope.assets().printSupportStyles();
        int at = 0;
        while ((at = printed.indexOf("<style>", at)) >= 0) {
            int end = printed.indexOf("</style>", at);
            tags.add(printed.substring(at + 7, end));
            at = end + 8;
        }
        boolean head = ThemeFixture.load(theme).themeSupports().blockTheme();
        switch (probe) {
            case "head_styles" -> {
                return head ? String.join("\n", tags) : "";
            }
            case "presets_placement" -> {
                boolean brand = tags.stream().anyMatch(css -> css.contains("--wp--preset--color--brand"));
                return "head has it: " + (head && brand ? 1 : 0) + "; footer has it: " + (!head && brand ? 1 : 0);
            }
            case "support_styles" -> {
                List<String> lines = new ArrayList<>();
                tags.forEach(css -> lines.add((head ? "head " : "footer ") + css));
                return String.join("\n", lines);
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * The driver's {@code supports_call}: the WordPress functions this module answers so far, as {@code {"result"}};
     * empty for every other function. Arguments: {@code {"$block_type": name}} is a type of {@link #supportsTypes}
     * (empty when unregistered), {@code {"$block_type_args": {...}}} an unregistered type built from the arguments,
     * {@code {"$parse_block": markup}} the first parsed block of the markup, normalised as the pipeline does. The
     * fluid typography functions answer on the theme's settings, inside a fresh scope.
     */
    private static Optional<JsonNode> supportsCall(String theme, ObjectNode in) {
        String fn = in.path("fn").asText();
        JsonNode args = in.path("args");
        Object result;
        switch (fn) {
            case "wp_get_typography_font_size_value",
                    "wp_get_typography_value_and_unit",
                    "wp_get_computed_fluid_typography_value" -> result = fluidTypography(theme, fn, args);
            case "wp_strip_inline_note_markers" ->
                result = SupportsAccess.stripNotes(args.path(0).asText());
            case "block_has_support" -> {
                List<String> path = new ArrayList<>();
                JsonNode feature = args.path(1);
                if (feature.isArray()) {
                    feature.forEach(step -> path.add(step.asText()));
                } else {
                    path.add(feature.asText());
                }
                result = SupportsAccess.hasSupport(
                        blockType(args.path(0)), path, args.path(2).asBoolean(false));
            }
            case "wp_should_skip_block_supports_serialization" -> {
                JsonNode set = args.path(1);
                JsonNode feature = args.path(2);
                result = SupportsAccess.skipSerialization(
                        blockType(args.path(0)),
                        set.isTextual() ? set.textValue() : null,
                        feature.isTextual() ? feature.textValue() : null);
            }
            case "_wp_get_presets_class_name" -> result = SupportsAccess.presetsClass(parsedBlock(args.path(0)));
            case "wp_unique_id_from_values" -> {
                JsonNode data = args.path(0);
                result = WpIds.fromValues(
                        data.isObject() && (data.has("$parse_block") || data.has("blockName"))
                                ? SupportsAccess.toJson(parsedBlock(data))
                                : data,
                        args.path(1).asText());
            }
            case "wp_json_encode" -> {
                JsonNode data = args.path(0);
                result = PhpJsonEncode.tryEncode(
                                data.isObject() && (data.has("$parse_block") || data.has("blockName"))
                                        ? SupportsAccess.toJson(parsedBlock(data))
                                        : data)
                        .orElse(null);
                if (result == null) {
                    result = Boolean.FALSE;
                }
            }
            // the wrapper path outside a block render, and the generated class name
            case "get_block_wrapper_attributes" -> {
                JsonNode extra = args.path(0);
                Map<String, Object> extras =
                        extra instanceof ObjectNode o ? SupportTestBlocks.extras(o) : new LinkedHashMap<>();
                result = ScopeAccess.run(() -> SupportsHarness.WRAPPER.attributes(extras));
            }
            case "wp_get_block_default_classname" ->
                result = GeneratedClassNameSupport.defaultClassName(args.path(0).asText());
            // the apply steps of colors, typography, border, spacing and dimensions on a type and attributes
            // as given (no preparation), and the legacy typography preset value
            case "wp_apply_colors_support",
                    "wp_apply_typography_support",
                    "wp_apply_border_support",
                    "wp_apply_spacing_support",
                    "wp_apply_dimensions_support" -> {
                Optional<BlockType> type = blockType(args.path(0));
                if (type.isEmpty() || !(args.path(1) instanceof ObjectNode attributes)) {
                    return Optional.empty();
                }
                WrapperSupport support = applySupport(theme, fn);
                Map<String, String> pieces = ScopeAccess.run(() -> support.apply(type.get(), attributes.deepCopy()));
                // PHP's empty array encodes as []
                result = pieces.isEmpty() ? OracleJson.MAPPER.createArrayNode() : pieces;
            }
            // wp_get_layout_style on a fresh store (its answer and the store's CSS) and the gap sanitiser
            case "wp_get_layout_style" -> {
                return Optional.of(layoutStyle(args));
            }
            case "wp_sanitize_block_gap_value" -> {
                JsonNode sanitized = GapValues.sanitize(args.path(0));
                // PHP's empty array encodes as []
                result = sanitized == null ? NullNode.getInstance() : phpDecoded(sanitized);
            }
            case "wp_typography_get_preset_inline_style_value" -> {
                if (!args.path(0).isTextual() || !args.path(1).isTextual()) {
                    return Optional.empty();
                }
                result = TypographySupport.presetInlineValue(
                        args.path(0).textValue(), args.path(1).textValue());
            }
            // the child layout rules and the viewport media queries, called directly
            case "wp_get_child_layout_style_rules" ->
                result = phpDecoded(ChildLayout.toJson(ChildLayout.rules(
                        args.path(0).asText(),
                        args.get(1),
                        args.size() > 2 ? args.get(2) : OracleJson.MAPPER.createObjectNode(),
                        args.size() > 3 && !args.get(3).isNull() ? args.get(3) : null)));
            case "WP_Theme_JSON::get_viewport_media_queries" ->
                result = DefaultViewportMediaQueries.queries(
                        args.size() > 0 ? args.get(0) : null,
                        Supports.truthy(args.path(1).get("include_desktop")));
            // the variation names, the ref resolution and the custom CSS scoping, called directly
            case "wp_get_block_style_variation_name_from_class" -> {
                List<String> names = SupportsAccess.variationNames(args.path(0));
                result = names == null ? NullNode.getInstance() : names;
            }
            case "qw_supports_resolve_refs" ->
                result = phpDecoded(SupportsAccess.resolveRefs(args.path(0), args.path(1)));
            case "WP_Theme_JSON::process_blocks_custom_css" -> {
                if (!args.path(0).isTextual() || !args.path(1).isTextual()) {
                    return Optional.empty();
                }
                result = CustomCssProcessor.process(
                        args.path(0).textValue(), args.path(1).textValue());
            }
            case "WP_Theme_JSON::scope_selector" -> {
                if (!args.path(0).isTextual() || !args.path(1).isTextual()) {
                    return Optional.empty();
                }
                result = SupportsAccess.scopeSelector(
                        args.path(0).textValue(), args.path(1).textValue());
            }
            // the state selector and the preset normalisation, called directly
            case "wp_build_state_selector" -> {
                JsonNode selector = args.path(1);
                result = StateSelector.build(
                        args.path(0).asText(),
                        selector.isTextual() ? selector.textValue() : null,
                        args.path(2).asText());
            }
            case "wp_normalize_state_preset_vars" -> {
                // as PHP's json_encode writes the array back ({} as [], keys 0..n-1 as a list)
                try {
                    result = OracleJson.MAPPER.readTree(
                            PhpJsonEncode.encode(StateRules.normalizePresetVars(args.path(0))));
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException(e);
                }
            }
            default -> {
                // the duotone functions
                Optional<Object> duotone = DuotoneHarness.call(theme, fn, args, RenderFunctions::blockType);
                if (duotone.isEmpty()) {
                    return Optional.empty();
                }
                result = duotone.get();
            }
        }
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.set("result", OracleJson.MAPPER.valueToTree(result));
        return Optional.of(out);
    }

    /**
     * {@code wp_get_layout_style(selector, layout, hasGapSupport = false, gap = null, skipGap = false,
     * fallback = "0.5em", blockSpacing = null, options = [])} with the arguments as given, on a fresh store; the
     * options {@code viewport_overrides}, {@code rules_group} and {@code has_block_gap_override}.
     */
    private static ObjectNode layoutStyle(JsonNode args) {
        StyleStores stores = new StyleStores();
        JsonNode options = args.path(7);
        JsonNode overrides = options.isObject() ? options.get("viewport_overrides") : null;
        JsonNode group = options.isObject() ? options.get("rules_group") : null;
        LayoutStyle.LayoutOptions layoutOptions = new LayoutStyle.LayoutOptions(
                overrides,
                group != null && group.isTextual() ? group.textValue() : null,
                options.isObject() && Supports.truthy(options.get("has_block_gap_override")));
        String css = LayoutStyle.of(
                args.path(0).asText(),
                args.get(1),
                args.size() > 2 && Supports.truthy(args.get(2)),
                args.size() > 3 ? args.get(3) : null,
                args.size() > 4 && Supports.truthy(args.get(4)),
                args.size() > 5 ? args.get(5) : TextNode.valueOf("0.5em"),
                args.size() > 6 ? args.get(6) : null,
                layoutOptions,
                stores);
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.put("result", css);
        out.put(
                "css",
                StyleEngine.stylesheetFromContext(
                        stores, "block-supports", StylesheetOptions.defaults().withPrettify(false)));
        return out;
    }

    /**
     * A value as PHP's json_decode holds it and json_encode writes it back: an integer beyond 64 bits is a
     * float, and an empty map is an empty array.
     */
    private static JsonNode phpDecoded(JsonNode node) {
        if (node.isBigInteger()) {
            return OracleJson.MAPPER.getNodeFactory().numberNode(node.doubleValue());
        }
        if (node.isObject()) {
            if (node.isEmpty()) {
                return OracleJson.MAPPER.createArrayNode();
            }
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            node.properties().forEach(e -> out.set(e.getKey(), phpDecoded(e.getValue())));
            return out;
        }
        if (node.isArray()) {
            ArrayNode out = OracleJson.MAPPER.createArrayNode();
            node.forEach(e -> out.add(phpDecoded(e)));
            return out;
        }
        return node;
    }

    /** The wrapper support bean behind a {@code wp_apply_*_support} function, on the theme's settings. */
    private static WrapperSupport applySupport(String theme, String fn) {
        return switch (fn) {
            case "wp_apply_colors_support" -> new ColorsSupport();
            case "wp_apply_typography_support" ->
                new TypographySupport(
                        new DefaultFluidTypography(ThemeFixture.load(theme).globalSettings()));
            case "wp_apply_border_support" -> new BorderSupport();
            case "wp_apply_spacing_support" -> new SpacingSupport();
            case "wp_apply_dimensions_support" -> new DimensionsSupport();
            default -> throw new IllegalArgumentException(fn);
        };
    }

    /**
     * The three fluid typography functions on the theme fixture's settings. An unchanged size comes back as
     * the size's own node (PHP returns the argument), an integer beyond 64 bits as the float PHP decodes it to;
     * missing arguments are PHP's defaults ({@code wp_get_typography_value_and_unit} options; a missing or non-numeric
     * scale factor multiplies as PHP's null does, to zero).
     */
    private static Object fluidTypography(String theme, String fn, JsonNode args) {
        FluidTypography fluid =
                new DefaultFluidTypography(ThemeFixture.load(theme).globalSettings());
        return ScopeAccess.run(() -> switch (fn) {
            case "wp_get_typography_font_size_value" -> {
                JsonNode preset = args.path(0);
                JsonNode size = preset.path("size");
                Optional<String> value =
                        fluid.fontSizeValue(preset, args.size() > 1 ? args.get(1) : NullNode.getInstance());
                if (value.isEmpty()) {
                    yield null;
                }
                String sizeText = SupportsAccess.phpText(size);
                if (value.get().equals(sizeText)) {
                    // PHP decodes {} to an empty array, which it encodes as []
                    if (size.isObject() && size.isEmpty()) {
                        yield OracleJson.MAPPER.createArrayNode();
                    }
                    yield size.isBigInteger() ? (Object) size.doubleValue() : size;
                }
                yield value.get();
            }
            case "wp_get_typography_value_and_unit" -> {
                JsonNode options = args.path(1);
                List<String> units = new ArrayList<>();
                if (options.path("acceptable_units").isArray()) {
                    options.path("acceptable_units").forEach(u -> units.add(u.asText()));
                } else {
                    units.addAll(FluidTypography.DEFAULT_UNITS);
                }
                Optional<FluidTypography.ValueAndUnit> parsed = fluid.valueAndUnit(
                        args.path(0),
                        options.path("coerce_to").asText(""),
                        options.path("root_size_value").asDouble(FluidTypography.DEFAULT_ROOT_SIZE),
                        units);
                if (parsed.isEmpty()) {
                    yield null;
                }
                ObjectNode out = OracleJson.MAPPER.createObjectNode();
                out.put("value", parsed.get().value());
                out.put("unit", parsed.get().unit());
                yield out;
            }
            default -> {
                JsonNode a = args.path(0);
                JsonNode scale = a.path("scale_factor");
                yield fluid.computedFluidValue(new FluidTypography.FluidArgs(
                                sizeArgument(a.get("minimum_viewport_width")),
                                sizeArgument(a.get("maximum_viewport_width")),
                                sizeArgument(a.get("minimum_font_size")),
                                sizeArgument(a.get("maximum_font_size")),
                                scale.isNumber() ? scale.doubleValue() : 0))
                        .orElse(null);
            }
        });
    }

    /** A size argument as PHP receives it: text or a number's text; anything else fails the size parser. */
    private static String sizeArgument(JsonNode node) {
        return node != null && (node.isTextual() || node.isNumber()) ? SupportsAccess.phpText(node) : null;
    }

    private static Optional<BlockType> blockType(JsonNode arg) {
        if (arg.hasNonNull("$block_type")) {
            return SUPPORTS_TYPES.find(arg.get("$block_type").asText());
        }
        if (arg.has("$block_type_args")) {
            JsonNode supports = arg.get("$block_type_args").path("supports");
            BlockType.Builder builder = BlockType.builder("qw/unregistered");
            if (supports.isObject()) {
                builder.supports((ObjectNode) supports);
            }
            // the selectors of the type
            if (arg.get("$block_type_args").path("selectors") instanceof ObjectNode selectors) {
                builder.selectors(selectors);
            }
            return Optional.of(builder.build());
        }
        return Optional.empty();
    }

    /** A parsed block from {@code {"$parse_block": markup}} or from PHP's parsed-block array as JSON. */
    private static Block parsedBlock(JsonNode arg) {
        if (arg.has("$parse_block")) {
            return ZeroChunks.normalise(WpBlocks.parse(arg.get("$parse_block").asText()))
                    .get(0);
        }
        JsonNode name = arg.path("blockName");
        if (!name.isTextual()) {
            return Block.freeform(arg.path("innerHTML").asText(""));
        }
        Block.Builder builder = Block.builder(name.textValue());
        JsonNode attrs = arg.path("attrs");
        if (attrs instanceof ObjectNode o) {
            builder.attributes(o);
        }
        int inner = 0;
        for (JsonNode chunk : arg.path("innerContent")) {
            if (chunk.isNull()) {
                builder.inner(parsedBlock(arg.path("innerBlocks").path(inner++)));
            } else {
                builder.text(chunk.asText());
            }
        }
        return builder.build();
    }
    // --- wp_filter_content_tags and wp_get_attachment_image --------------------------------------------------

    private static ContentTags contentTags(RenderMedia media, boolean lazy) {
        return new ContentTags(media, new LoadingOptimization(lazy));
    }

    /** The fixtures with the case's {@code meta} overrides: attachment id to its metadata, {@code null} for none. */
    private static FixtureRenderMedia fixtureMedia(ObjectNode in) {
        Map<Long, JsonNode> meta = new HashMap<>();
        in.path("meta")
                .properties()
                .forEach(e -> meta.put(Long.parseLong(e.getKey()), e.getValue().isNull() ? null : e.getValue()));
        FixtureRenderMedia media = FixtureRenderMedia.standard().withMetadata(meta);
        JsonNode width = in.get("content_width");
        if (width != null && width.isInt()) {
            media = media.withContentWidth(OptionalInt.of(width.asInt()));
        }
        JsonNode options = in.path("options");
        if (options.isObject() && !options.isEmpty()) {
            Map<String, ImageSizeDefinition> sizes = new LinkedHashMap<>(FixtureRenderMedia.defaultSizes());
            for (String name : List.of("thumbnail", "medium", "medium_large", "large")) {
                ImageSizeDefinition size = sizes.get(name);
                sizes.put(
                        name,
                        new ImageSizeDefinition(
                                name,
                                options.path(name + "_size_w").asInt(size.width()),
                                options.path(name + "_size_h").asInt(size.height()),
                                size.crop()));
            }
            media = media.withSizes(sizes);
        }
        return media;
    }

    /** The request group's scope, its lazy-loading threshold the first case's {@code threshold} (default 3). */
    private RequestRenderScope mediaScope(String request, ObjectNode in) {
        return scopes.computeIfAbsent(
                request,
                k -> new RequestRenderScope(
                        false,
                        in.path("threshold").asInt(ScopeContentMedia.DEFAULT_THRESHOLD),
                        styleRegistry(caseTheme)));
    }

    /**
     * The driver's {@code content_tags}: {@code wp_filter_content_tags} as the only callback of the case's
     * {@code filter} hook (default {@code the_content}; {@code null} calls it directly with the case's
     * {@code context}), in the loop of P4 unless {@code loop} is false, on the request group's scope.
     */
    private String contentTags(String request, ObjectNode in) {
        ContentTags tags = contentTags(fixtureMedia(in), in.path("lazy").asBoolean(true));
        JsonNode filter = in.get("filter");
        String context = filter == null
                ? "the_content"
                : filter.isNull() ? in.path("context").asText("") : filter.asText();
        boolean loop = in.path("loop").asBoolean(true);
        RenderContext ctx = new LoopContext(loop);
        RequestRenderScope scope = mediaScope(request, in);
        return ScopeAccess.runIn(scope, () -> tags.filter(in.path("content").asText(""), context, ctx));
    }

    /**
     * The driver's {@code attachment_image}: {@code wp_get_attachment_image} for each of the case's {@code calls}
     * (id, size name or {@code [w, h]}, attributes, icon), in the loop of P4 unless {@code loop} is false, inside a
     * running {@code the_content} when {@code in_content}, with the case's size options and content width.
     */
    private ArrayNode attachmentImage(String request, ObjectNode in) {
        FixtureRenderMedia media = fixtureMedia(in);
        LoadingOptimization optimization =
                new LoadingOptimization(in.path("lazy").asBoolean(true));
        boolean loop = in.path("loop").asBoolean(true);
        boolean inContent = in.path("in_content").asBoolean(false);
        RequestRenderScope scope = mediaScope(request, in);
        return ScopeAccess.runIn(scope, () -> {
            ArrayNode out = OracleJson.MAPPER.createArrayNode();
            for (JsonNode call : in.path("calls")) {
                JsonNode size = call.path("size");
                AttachmentImage.ImageSize imageSize = size.isArray()
                        ? new AttachmentImage.Box(
                                size.path(0).asInt(), size.path(1).asInt())
                        : new AttachmentImage.Named(size.asText("thumbnail"));
                Map<String, String> attr = new LinkedHashMap<>();
                call.path("attr")
                        .properties()
                        .forEach(e -> attr.put(e.getKey(), e.getValue().asText()));
                out.add(media.data(call.path("id").asLong())
                        .map(a -> AttachmentImage.tag(
                                a,
                                imageSize,
                                call.path("icon").asBoolean(false),
                                attr,
                                input -> optimization.attributes(
                                        scope.contentMedia(), "img", input, "wp_get_attachment_image", inContent, loop),
                                media.sizeOptions()))
                        .orElse(""));
            }
            return out;
        });
    }

    // --- the caption and gallery shortcodes ---------------------------------------------------------------

    private final Map<String, TestChain> shortcodeChains = new HashMap<>();

    /**
     * The driver's {@code do_shortcode}: the shortcodes of the content chain (the core ones and the test ones) on the
     * case's content, with the case's post as the current post, the fixtures with the case's media inputs and
     * permalinks, and the theme supports of the case's theme ({@code quarkword} declares the HTML5 caption and
     * gallery, the others none); with {@code chain}, the whole {@code the_content} chain with the content tags, in
     * the loop of the post unless {@code loop} is false.
     */
    private String doShortcode(String request, String theme, ObjectNode in) {
        FixtureRenderMedia media = fixtureMedia(in);
        JsonNode permalink = in.get("permalink");
        if (permalink != null && permalink.isTextual()) {
            media = media.withPermalinks(permalink.asText());
        }
        ThemeSupports themeSupports = "quarkword".equals(theme) ? TestChain.theme(theme) : TestChain.classicSupports();
        // the players read the theme's content width
        JsonNode width = in.get("content_width");
        ThemeSupports supports = width != null && width.isNumber()
                ? TestChain.withContentWidth(themeSupports, OptionalInt.of(width.asInt()))
                : themeSupports;
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        boolean chain = in.path("chain").asBoolean(false);
        String key = theme + "|" + remove + "|" + in.path("permalink") + "|" + in.path("meta") + "|"
                + in.path("options") + "|" + in.path("content_width") + "|" + in.path("lazy") + "|" + chain + "|"
                + in.path("override");
        FixtureRenderMedia caseMedia = media;
        TestChain shortcodeChain = shortcodeChains.computeIfAbsent(key, k -> {
            TestChain.Builder builder =
                    TestChain.builder().remove(remove).media(caseMedia).supports(supports);
            // a later registration of a tag replaces its earlier handler, a core one included
            Map<String, ShortcodeHandler> overrides = new LinkedHashMap<>();
            in.path("override").properties().forEach(entry -> {
                String label = entry.getValue().asText();
                overrides.put(entry.getKey(), (sc, ctx) -> "<" + label + ">" + sc.content() + "</" + label + ">");
            });
            if (!overrides.isEmpty()) {
                builder.provider(TestChain.provider(overrides));
            }
            if (chain && !remove.contains("wp_filter_content_tags")) {
                builder.contentTags(contentTags(caseMedia, in.path("lazy").asBoolean(true)));
            }
            return builder.build();
        });
        Optional<RenderPost> post = post(in.get("post"));
        boolean loop = post.isPresent() && in.path("loop").asBoolean(true);
        String content = in.path("content").asText("");
        RequestRenderScope scope = mediaScope(request, in);
        JsonNode postpass = in.get("postpass");
        PostContext ctx = new PostContext(post, loop, postpass == null ? null : postpass.asText());
        return ScopeAccess.runIn(
                scope,
                () -> chain
                        ? shortcodeChain.run(content, ctx)
                        : ShortcodeRendering.with(
                                ctx,
                                () -> scope.withPost(
                                        post,
                                        () -> shortcodeChain
                                                .shortcodes()
                                                .shortcodes()
                                                .apply(content))));
    }

    /**
     * A render context for a post, in the loop of the main query or not; a post's password counts as given when it
     * equals the case's {@code postpass} (the driver's password cookie).
     */
    private record PostContext(Optional<RenderPost> post, boolean mainLoop, String postpass) implements RenderContext {

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }

        @Override
        public boolean passwordGiven(PostId id) {
            return postpass != null && postpass.equals(FIXTURE_PASSWORDS.get(id.value()));
        }
    }

    private static final Map<Long, String> FIXTURE_PASSWORDS = fixturePasswords();

    private static Map<Long, String> fixturePasswords() {
        try (InputStream stream = RenderFunctions.class.getResourceAsStream("/render-fixtures.json")) {
            Map<Long, String> passwords = new HashMap<>();
            for (JsonNode row : OracleJson.MAPPER.readTree(stream).path("posts")) {
                passwords.put(row.get("ID").asLong(), row.path("post_password").asText(""));
            }
            return passwords;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A render context in the loop of the main query, or not. */
    private record LoopContext(boolean mainLoop) implements RenderContext {

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    // --- the audio and video players ----------------------------------------------------------------------

    /**
     * The driver's {@code av_players}: {@code MediaPlayers.audio} or {@code video} for each call, in order, with the
     * case's post, content width and admin flag, the fixture attachments as the post's files, and the request
     * group's counters and queues; a call PHP cannot finish keeps WordPress's marker out of the comparison.
     */
    private ObjectNode avPlayers(String request, ObjectNode in) {
        RequestRenderScope scope = mediaScope(request, in);
        return ScopeAccess.runIn(scope, () -> {
            Optional<RenderPost> post = post(in.get("post"));
            long postId = post.map(p -> p.id().value()).orElse(0L);
            JsonNode width = in.get("content_width");
            OptionalInt contentWidth =
                    width != null && width.isNumber() ? OptionalInt.of(width.asInt()) : OptionalInt.empty();
            FixtureRenderMedia media = FixtureRenderMedia.standard();
            MediaPlayers.Env env = new MediaPlayers.Env(
                    postId,
                    scope.slot(PlayerCounters.class, PlayerCounters::new),
                    contentWidth,
                    in.path("admin").asBoolean(false),
                    scope.assets()::enqueueStyle,
                    scope.assets()::enqueueScript,
                    prefix -> media.firstChildOfType(postId, prefix));
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            ArrayNode results = out.putArray("out");
            for (JsonNode call : in.path("calls")) {
                Map<String, String> attrs = new LinkedHashMap<>();
                call.path("attrs")
                        .properties()
                        .forEach(e -> attrs.put(e.getKey(), e.getValue().asText()));
                results.add(
                        "video".equals(call.path("kind").asText())
                                ? MediaPlayers.video(attrs, call.path("content").asText(""), env)
                                : MediaPlayers.audio(attrs, env));
            }
            ArrayNode scripts = out.putArray("scripts");
            scope.assets().scripts().forEach(scripts::add);
            ArrayNode styles = out.putArray("styles");
            scope.assets().styles().forEach(styles::add);
            return out;
        });
    }

    // --- the_content with canned oEmbed answers and the post-meta cache ---------
    // --------------------------------------

    private final TestEmbeds.Canned cannedOEmbed = new TestEmbeds.Canned();
    private final Map<String, TestEmbeds.MapMeta> embedMeta = new HashMap<>();
    private final GroupMeta groupMeta = new GroupMeta();
    private final WidthTheme widthTheme = new WidthTheme();
    private final Map<List<String>, TestChain> embedChains = new HashMap<>();

    /**
     * The driver's {@code the_content} with {@code http}: the chain whose embeds ask {@link TestEmbeds.Canned} with
     * the case's answers, over post meta kept per request group (as each group's WordPress child keeps its post-meta
     * cache), the case's {@code meta} primed on the post and {@code content_width} as the theme's content width. An
     * embed without a post finds no {@code oembed_cache} post and keeps none ({@link TestEmbeds.NoCachePosts}): the
     * driver's fake database writes no row, so WordPress there asks again on every use.
     */
    private ObjectNode embedContent(String request, ObjectNode in) {
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        Map<String, TestEmbeds.Answer> answers = new LinkedHashMap<>();
        in.path("http")
                .properties()
                .forEach(e -> answers.put(
                        e.getKey(),
                        new TestEmbeds.Answer(
                                e.getValue().path(0).asInt(),
                                e.getValue().path(1).asText(""))));
        cannedOEmbed.answers(answers);
        cannedOEmbed.requests.clear();
        JsonNode width = in.get("content_width");
        widthTheme.width = width != null && width.isNumber() ? OptionalInt.of(width.asInt()) : OptionalInt.empty();
        TestEmbeds.MapMeta meta = embedMeta.computeIfAbsent(request, k -> new TestEmbeds.MapMeta());
        groupMeta.current = meta;
        Optional<RenderPost> post = post(in.get("post"));
        if (post.isPresent() && in.path("meta").isObject()) {
            in.get("meta").properties().forEach(e -> {
                for (JsonNode value : e.getValue()) {
                    meta.update(post.get().id(), e.getKey(), TextNode.valueOf(value.asText()));
                }
            });
        }
        TestChain chain = embedChains.computeIfAbsent(remove, r -> {
            TestChain.Builder builder = TestChain.builder()
                    .remove(r)
                    .supports(widthTheme)
                    .embeds(TestEmbeds.shortcode(
                            cannedOEmbed, groupMeta, new TestEmbeds.NoCachePosts(), widthTheme, CASE_OPTIONS, 20));
            if (!r.contains("wp_filter_content_tags")) {
                builder.contentTags(FixtureRenderMedia.standard());
            }
            return builder.build();
        });
        String content = in.path("content").asText("");
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        return ScopeAccess.runIn(scope, () -> {
            String html = chain.run(content, new TestBlocks.Context(post));
            ObjectNode answer = OracleJson.MAPPER.createObjectNode();
            answer.put("html", html);
            ArrayNode requests = answer.putArray("requests");
            for (TestEmbeds.Request r : cannedOEmbed.requests) {
                requests.addArray().add(r.url()).add(r.maxwidth()).add(r.maxheight());
            }
            ObjectNode metaOut = answer.putObject("meta");
            if (post.isPresent()) {
                meta.of(post.get().id().value()).forEach((key, values) -> {
                    if (key.startsWith("_oembed_")) {
                        ArrayNode list = metaOut.putArray(key);
                        values.forEach(v -> list.add(key.startsWith("_oembed_time_") ? "<time>" : v.asText()));
                    }
                });
            }
            ArrayNode scripts = answer.putArray("scripts");
            scope.assets().scripts().forEach(scripts::add);
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.set("out", answer);
            out.put("styles", "");
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    /** The internal meta of the request group running. */
    private static final class GroupMeta implements InternalPostMeta {
        TestEmbeds.MapMeta current = new TestEmbeds.MapMeta();

        @Override
        public List<JsonNode> get(PostId post, String key) {
            return current.get(post, key);
        }

        @Override
        public boolean addUnique(PostId post, String key, JsonNode value) {
            return current.addUnique(post, key, value);
        }

        @Override
        public void update(PostId post, String key, JsonNode value) {
            current.update(post, key, value);
        }

        @Override
        public Map<String, List<JsonNode>> withPrefix(PostId post, String prefix) {
            return current.withPrefix(post, prefix);
        }

        @Override
        public void apply(PostId post, List<Change> changes) {
            current.apply(post, changes);
        }
    }

    /** The driver's classic theme with the case's {@code $content_width}. */
    private static final class WidthTheme implements ThemeSupports {
        private final ThemeSupports classic = TestChain.classicSupports();
        OptionalInt width = OptionalInt.empty();

        @Override
        public boolean has(String feature) {
            return classic.has(feature);
        }

        @Override
        public boolean has(String feature, String argument) {
            return classic.has(feature, argument);
        }

        @Override
        public OptionalInt contentWidth() {
            return width;
        }

        @Override
        public String stylesheet() {
            return classic.stylesheet();
        }

        @Override
        public boolean blockTheme() {
            return classic.blockTheme();
        }
    }

    // --- prepend_attachment and wp_replace_insecure_home_url ----------------------------------------------

    /** The option values a {@code with_options} case gives for its call; empty outside one. */
    private static final Map<String, String> CASE_OPTION_VALUES = new HashMap<>();

    /**
     * The option store of the chains: a {@code with_options} case's values over the boot's {@code home} and
     * {@code siteurl} ({@code http://example.org}) and {@code use_smilies} ({@code 1}); other options are absent.
     */
    private static final OptionStore CASE_OPTIONS = new OptionStore() {
        @Override
        public Optional<JsonNode> find(SiteId site, String name) {
            String value = CASE_OPTION_VALUES.get(name);
            if (value == null) {
                value = switch (name) {
                    case "home", "siteurl" -> "http://example.org";
                    case "use_smilies" -> "1";
                    default -> null;
                };
            }
            return Optional.ofNullable(value).map(TextNode::valueOf);
        }

        @Override
        public Map<String, JsonNode> autoloaded(SiteId site) {
            return Map.of();
        }
    };

    /** The driver's {@code with_options}: the inner function's answer with the case's options. */
    private Optional<JsonNode> withOptions(RecordedRenderCase c) {
        ObjectNode in = c.in();
        Map<String, String> values = new LinkedHashMap<>();
        in.path("options")
                .properties()
                .forEach(e -> values.put(e.getKey(), e.getValue().asText()));
        JsonNode inner = in.get("in");
        RecordedRenderCase call = new RecordedRenderCase(
                c.id(),
                c.request(),
                in.path("fn").asText(),
                inner instanceof ObjectNode o ? o : OracleJson.MAPPER.createObjectNode(),
                null,
                true,
                c.theme());
        CASE_OPTION_VALUES.putAll(values);
        try {
            return ours(call);
        } finally {
            CASE_OPTION_VALUES.clear();
        }
    }

    /** The driver's {@code insecure_home_url}: the gate and the replacement over the case's options. */
    private static ObjectNode insecureHomeUrl(ObjectNode in) {
        SiteId site = SiteId.of(1);
        String home = CASE_OPTIONS.find(site, "home").map(JsonNode::asText).orElse("");
        String siteurl =
                CASE_OPTIONS.find(site, "siteurl").map(JsonNode::asText).orElse("");
        boolean flag = CASE_OPTIONS
                .find(site, InsecureHomeUrl.MIGRATION_REQUIRED)
                .map(Supports::truthy)
                .orElse(false);
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.put("should", InsecureHomeUrl.shouldReplace(home, siteurl, flag));
        out.put(
                "out",
                new InsecureHomeUrl(CASE_OPTIONS).replace(in.path("content").asText(""), site));
        return out;
    }

    /** The ad-hoc attachment rows of the current {@code attachment_page} case, by id. */
    private final Map<Long, JsonNode> adhocAttachments = new HashMap<>();

    /** The {@code attachment_page} chains by their removed callbacks and content width. */
    private final Map<List<Object>, TestChain> attachmentChains = new HashMap<>();

    /**
     * The driver's {@code attachment_page}: the chain on the attachment's page (an attachment of the fixtures or the
     * case's ad-hoc row), in the main loop unless {@code loop} is false, with the case's content width, on the
     * request group's scope.
     */
    private ObjectNode attachmentPage(String request, ObjectNode in) {
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        JsonNode width = in.get("content_width");
        OptionalInt contentWidth = width != null && width.isInt() ? OptionalInt.of(width.asInt()) : OptionalInt.empty();
        TestChain chain = attachmentChains.computeIfAbsent(List.of(remove, contentWidth), k -> {
            TestChain.Builder builder = TestChain.builder()
                    .remove(remove)
                    .options(CASE_OPTIONS)
                    .supports(TestChain.withContentWidth(TestChain.classicSupports(), contentWidth))
                    .attachments(
                            this::attachmentData, FixtureRenderMedia.standard().sizeOptions());
            if (!remove.contains("wp_filter_content_tags")) {
                builder.contentTags(FixtureRenderMedia.standard());
            }
            return builder.build();
        });
        JsonNode attachment = in.path("attachment");
        long id = attachment.isObject() ? attachment.path("ID").asLong() : attachment.asLong();
        adhocAttachments.clear();
        if (attachment.isObject()) {
            adhocAttachments.put(id, attachment);
        }
        boolean loop = in.path("loop").asBoolean(true);
        RenderContext ctx = new AttachmentContext(Optional.of(TestBlocks.post(id, "attachment")), loop);
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> newScope());
        return ScopeAccess.runIn(scope, () -> {
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.put("out", chain.run(in.path("content").asText(""), ctx));
            out.put("styles", "");
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    /**
     * An attachment's markup data as the media module's filter reads it: the case's ad-hoc row or a fixture, with a
     * video's featured image ({@code _thumbnail_id}, cast as PHP casts it) as the poster when that is an attachment.
     */
    private Optional<AttachmentData> attachmentData(long id) {
        Optional<AttachmentData> found = rowData(id);
        if (found.isEmpty()
                || !(found.get().mimeType().startsWith("video/")
                        || found.get().mimeType().equals("import"))) {
            return found;
        }
        JsonNode row = adhocAttachments.get(id);
        long cover = row == null
                ? 0
                : leadingInteger(row.path("meta").path("_thumbnail_id").path(0).asText(""));
        if (cover <= 0) {
            return found;
        }
        return Optional.of(found.get()
                .withPoster(rowData(cover).map(AttachmentData::fileUrl).orElse("")));
    }

    private Optional<AttachmentData> rowData(long id) {
        JsonNode row = adhocAttachments.get(id);
        return row == null ? FixtureRenderMedia.standard().data(id) : Optional.of(TestAttachments.data(row));
    }

    /** PHP's {@code (int)} of a stored meta value made of digits (the fuzz writes no other form); else 0. */
    private static long leadingInteger(String text) {
        int end = 0;
        while (end < text.length() && end < 18 && text.charAt(end) >= '0' && text.charAt(end) <= '9') {
            end++;
        }
        return end == 0 ? 0 : Long.parseLong(text.substring(0, end));
    }

    /** A render context for an attachment's page, in the loop of the main query or not. */
    private record AttachmentContext(Optional<RenderPost> post, boolean mainLoop) implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    // --- the front page --------------------------------------------------------------------------------

    /** The theme fixture whose settings the page's block supports read: the classic harness theme's. */
    private static final String PAGE_SUPPORTS_THEME = "qwclassic";

    private final Map<String, TestChain> pageChains = new HashMap<>();

    /** The embeds of the page cases, answered from the case's {@code http}, cached in the page's own meta. */
    private final TestEmbeds.Canned pageOEmbed = new TestEmbeds.Canned();

    private final GroupMeta pageMeta = new GroupMeta();

    /**
     * The driver's {@code page}: the post's content through {@code the_content} as the main loop's post of its single
     * page, in a request scope of its own (each page case is one WordPress request), over the chain with
     * {@code wp_filter_content_tags} and every block support (on the classic harness theme's settings; the theme's
     * html5 supports for captions and galleries), then {@code ]]>} written {@code ]]&gt;}; the page cut as the driver
     * cuts it, with what {@link CollectedRenderedAssets} prints for a classic theme. The cases carry no
     * {@code <!--more-->} or {@code <!--nextpage-->}: the front page splits those before the chain. A case's
     * {@code http} gives the embeds their canned answers (and the page's post its own oEmbed cache), {@code secure}
     * and {@code postpass} reach the render context, as the front page's request and password cookie do.
     */
    private String page(String theme, ObjectNode in) {
        JsonNode row = in.path("post");
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        boolean embeds = in.has("http");
        TestChain chain = pageChains.computeIfAbsent(theme + "|" + remove + "|" + embeds, k -> {
            ThemeSupports supports = "quarkword".equals(theme) ? TestChain.theme(theme) : TestChain.classicSupports();
            TestChain.Builder builder = TestChain.builder()
                    .remove(remove)
                    .options(CASE_OPTIONS)
                    .supports(supports)
                    .pipeline(SupportsPipelines.pipeline(PAGE_SUPPORTS_THEME));
            if (embeds) {
                builder.embeds(TestEmbeds.shortcode(
                        pageOEmbed, pageMeta, new TestEmbeds.NoCachePosts(), supports, CASE_OPTIONS, 20));
            }
            if (!remove.contains("wp_filter_content_tags")) {
                builder.contentTags(FixtureRenderMedia.standard());
            }
            return builder.build();
        });
        if (embeds) {
            Map<String, TestEmbeds.Answer> answers = new LinkedHashMap<>();
            in.path("http")
                    .properties()
                    .forEach(e -> answers.put(
                            e.getKey(),
                            new TestEmbeds.Answer(
                                    e.getValue().path(0).asInt(),
                                    e.getValue().path(1).asText(""))));
            pageOEmbed.answers(answers);
            pageOEmbed.requests.clear();
            pageMeta.current = new TestEmbeds.MapMeta();
        }
        RenderPost post = pagePost(row);
        boolean secure = in.path("secure").asBoolean(false);
        JsonNode postpass = in.get("postpass");
        PageContext context = new PageContext(Optional.of(post), secure, postpass == null ? null : postpass.asText());
        RequestRenderScope scope = new RequestRenderScope(styleRegistry(theme));
        return ScopeAccess.runIn(scope, () -> {
            String content = SupportsHarness.inTheme(PAGE_SUPPORTS_THEME, () -> chain.run(post.content(), context))
                    .replace("]]>", "]]&gt;");
            CollectedRenderedAssets.Printed printed = CollectedRenderedAssets.print(scope, false, false);
            return "<!DOCTYPE html><html><head>" + printed.head() + "</head><body><article>" + content + "</article>"
                    + printed.footer() + "</body></html>";
        });
    }

    /** A page case's post row as the render post. */
    private static RenderPost pagePost(JsonNode row) {
        Map<String, List<JsonNode>> meta = new LinkedHashMap<>();
        row.path("meta").properties().forEach(e -> {
            List<JsonNode> values = new ArrayList<>();
            e.getValue().forEach(values::add);
            meta.put(e.getKey(), values);
        });
        long parent = row.path("post_parent").asLong(0);
        return new RenderPost(
                PostId.of(row.path("ID").asLong()),
                row.path("post_type").asText("post"),
                row.path("post_status").asText("publish"),
                parent > 0 ? Optional.of(PostId.of(parent)) : Optional.empty(),
                row.path("post_content").asText(""),
                row.path("post_excerpt").asText(""),
                row.path("post_password").asText(""),
                meta);
    }

    /**
     * The main loop's post of a single page, over https when {@code secure}; a fixture's password counts as given when
     * it equals {@code postpass} (the driver's password cookie).
     */
    private record PageContext(Optional<RenderPost> post, boolean secure, String postpass) implements RenderContext {

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }

        @Override
        public boolean mainLoop() {
            return true;
        }

        @Override
        public boolean passwordGiven(PostId id) {
            return postpass != null && postpass.equals(FIXTURE_PASSWORDS.get(id.value()));
        }

        /** The driver's request host, the uploads' host too. */
        @Override
        public Optional<String> requestHost() {
            return Optional.of("example.org");
        }
    }
}
