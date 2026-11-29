package org.quarkword.blocksrender.runtime;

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
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.runtime.supports.DefaultFluidTypography;
import org.quarkword.blocksrender.runtime.supports.GapValues;
import org.quarkword.blocksrender.runtime.supports.LayoutStyle;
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
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.media.ImageSizeDefinition;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;
import org.quarkword.testing.wpcoreblocks.TestHeadingRenderer;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * QuarkWord's side of the render parity tier: the answer of the function {@code fn} on the input {@code in}, in the
 * shape the php driver writes as {@code out}. Empty while QuarkWord has no implementation of {@code fn} yet; the
 * parity test then only checks that WordPress answered. Each task adds its functions. The cases of one request group
 * share one render scope, as they share one WordPress request in the driver, so the queued handles accumulate.
 */
final class RenderFunctions {

    private final GlobalSettings settings;
    private final Map<String, RequestRenderScope> scopes = new HashMap<>();
    private final Map<Long, String> fixturePostTypes = fixturePostTypes();

    RenderFunctions(GlobalSettings settings) {
        this.settings = settings;
    }

    Optional<JsonNode> ours(RecordedRenderCase c) {
        return switch (c.fn()) {
            // Task 3
            case "settings" -> Optional.of(settings());
            // Task 4
            case "do_blocks", "render_block" -> Optional.of(blocks(c.fn(), c.request(), c.in()));
            // Task 5
            case "apply_block_hooks" -> Optional.of(blockHooks(c.request(), c.in()));
            // Task 6
            case "unique_ids" -> Optional.of(uniqueIds(c.request(), c.in()));
            case "stored_styles" -> Optional.of(storedStyles(c.in()));
            // Task 7
            case "the_content" -> Optional.of(theContent(c.request(), c.in()));
            // Task 8
            case "the_title" -> Optional.of(theTitle(c.request(), c.in()));
            case "get_the_excerpt", "the_excerpt", "excerpt_remove_blocks" ->
                Optional.of(excerpt(c.fn(), c.request(), c.in()));
            // Task 9
            case "content_tags" -> Optional.of(TextNode.valueOf(contentTags(c.request(), c.in())));
            case "attachment_image" -> Optional.of(attachmentImage(c.request(), c.in()));
            // E3 Task 1b: the reader-cases family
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

    /** {@code do_blocks} or {@code render_block} with the test filters and the post the case names. */
    private ObjectNode blocks(String fn, String request, ObjectNode in) {
        List<String> filters = new ArrayList<>();
        for (JsonNode name : in.path("filters")) {
            filters.add(name.asText());
        }
        Pipeline pipeline = TestBlocks.pipeline(filters);
        Optional<RenderPost> post = post(in.get("post"));
        String content = in.path("content").asText("");
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
        return ScopeAccess.runIn(scope, () -> {
            String html;
            if ("render_block".equals(fn)) {
                Block first = WpBlocks.parse(content).get(0);
                html = post.isPresent()
                        ? scope.withPost(post, () -> pipeline.renderBlock(first))
                        : pipeline.renderBlock(first);
            } else {
                html = pipeline.doBlocks(content, new TestBlocks.Context(post));
            }
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.put("out", html);
            // the block-supports store is written by the supports (E3); nothing stores CSS yet
            out.put("styles", "");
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
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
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
     * Task 6: the driver's {@code unique_ids}: the request's counters and {@code wp_unique_id_from_values}. A prefix
     * that is not text is WordPress's {@code ""} for the prefixed ids (RP-G88) and its string value for the shared
     * counter.
     */
    private ArrayNode uniqueIds(String request, ObjectNode in) {
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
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
     * Task 6: the driver's {@code stored_styles} on a fresh scope whose {@code scriptDebug} is the case's
     * {@code prettify}: the rules stored through the style engine with the context, the inline css and the enqueues
     * on the collector, then the printed stored styles and the bare support tags.
     */
    private static ObjectNode storedStyles(ObjectNode in) {
        RequestRenderScope scope = new RequestRenderScope(in.path("prettify").asBoolean(false));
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
     * Task 7: the driver's {@code the_content}: the chain of {@link TestChain} (the test shortcodes, the stub options
     * with {@code siteurl} {@code http://example.org} as the driver's boot has) on the request group's scope, so the
     * cases of a group see one WordPress request's hook state, for the post the case names; the beans the case's
     * {@code remove} list names are left out where QuarkWord has them.
     */
    private ObjectNode theContent(String request, ObjectNode in) {
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        TestChain chain = chains.computeIfAbsent(remove, RenderFunctions::chain);
        Optional<RenderPost> post = post(in.get("post"));
        String content = in.path("content").asText("");
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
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

    // --- Task 8: the title and excerpt chains ------------------------------------------------------------------------

    /** The driver's {@code the_title}: the title chain over the request group's chain, for the post the case names. */
    private ObjectNode theTitle(String request, ObjectNode in) {
        TestExcerpts excerpts = excerpts(List.of());
        Optional<RenderPost> post = post(in.get("post"));
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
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
     * of {@link TestExcerpts} over the chain whose beans the case's {@code remove} list leaves out, for an ad-hoc post
     * with the case's content and excerpt ({@code null}: no post), with the case's {@code excerpt_length}, on the
     * request group's scope.
     */
    private ObjectNode excerpt(String fn, String request, ObjectNode in) {
        List<String> remove = new ArrayList<>();
        for (JsonNode name : in.path("remove")) {
            remove.add(name.asText());
        }
        List<String> removeExcerpt = new ArrayList<>();
        for (JsonNode name : in.path("remove_excerpt")) {
            removeExcerpt.add(name.asText());
        }
        TestExcerpts excerpts = excerpts(remove, removeExcerpt);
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
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
        return ScopeAccess.runIn(scope, () -> {
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            String answer = switch (fn) {
                case "get_the_excerpt" -> excerpts.getTheExcerpt(excerpt, ctx);
                case "the_excerpt" -> excerpts.rendered(excerpt, ctx);
                default ->
                    post.isPresent()
                            ? scope.withPost(post, () -> excerpts.blocks().remove(content))
                            : excerpts.blocks().remove(content);
            };
            out.put("out", answer);
            out.put("styles", "");
            ArrayNode queued = out.putArray("queued");
            scope.assets().styles().forEach(queued::add);
            return out;
        });
    }

    private TestExcerpts excerpts(List<String> remove) {
        return excerpts(remove, List.of("wp_filter_content_tags"));
    }

    /** Task 9: the excerpt chains, with {@code wp_filter_content_tags} on the_excerpt unless the case removes it. */
    private TestExcerpts excerpts(List<String> remove, List<String> removeExcerpt) {
        TestChain chain = chains.computeIfAbsent(remove, RenderFunctions::chain);
        return excerptChains
                .computeIfAbsent(chain, k -> new HashMap<>())
                .computeIfAbsent(
                        removeExcerpt.contains("wp_filter_content_tags"),
                        without -> without
                                ? TestExcerpts.of(chain)
                                : TestExcerpts.of(chain, contentTags(FixtureRenderMedia.standard(), true)));
    }

    /** Task 9: the chain without the beans {@code remove} names; {@code wp_filter_content_tags} unless named. */
    private static TestChain chain(List<String> remove) {
        TestChain.Builder builder = TestChain.builder().remove(remove);
        if (!remove.contains("wp_filter_content_tags")) {
            builder.contentTags(FixtureRenderMedia.standard());
        }
        return builder.build();
    }

    private final Map<TestChain, Map<Boolean, TestExcerpts>> excerptChains = new HashMap<>();

    // --- E3 Task 1b: the reader-cases family ----------------------------------------------------------------------

    /**
     * The block types of the supports parity: the harness types of {@link TestBlocks} (their {@code core/paragraph}
     * and {@code core/group} carry the style handles the php harness queues, so they win over the fixture copies), the
     * WordPress core types of {@code testing/wp-core-blocks} and the readers' probe types of {@link SupportTestBlocks}.
     */
    static BlockTypes supportsTypes() {
        Map<String, BlockType> types = new LinkedHashMap<>();
        for (BlockType type : TestBlocks.all()) {
            types.put(type.name(), type);
        }
        for (BlockType type : CoreBlockFixtures.types()) {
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

    private static final BlockTypes SUPPORTS_TYPES = supportsTypes();

    static {
        // E3 Task 2: the probe renderers write the wrapper attributes through the module's wrapper beans
        SupportsHarness.install();
    }

    /**
     * The driver's {@code supports_render}: {@code do_blocks(markup)} on the request group's scope with a fresh
     * block-supports store (the readers emptied the stores before every case), the case's extra wrapper attributes
     * in place, then the store's CSS. The inline styles, the duotone collections and the "after" probes are the
     * later tasks' fields.
     */
    private ObjectNode supportsRender(String request, String theme, ObjectNode in) {
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
        JsonNode extra = in.get("extra");
        SupportTestBlocks.extra = extra instanceof ObjectNode o ? o.deepCopy() : OracleJson.MAPPER.createObjectNode();
        String markup = in.path("markup").asText("");
        return ScopeAccess.runIn(scope, () -> {
            scope.styleStores().clear();
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            // Task 3: the theme's pipeline carries the support filters on the theme's settings
            // Task 4: the probe renderers on the theme's wrapper (its typography support reads the theme's settings)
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
            return out;
        });
    }

    /**
     * The driver's {@code supports_call}: the WordPress functions this module answers so far, as {@code {"result"}};
     * empty for every other function. Arguments: {@code {"$block_type": name}} is a type of {@link #supportsTypes}
     * (empty when unregistered), {@code {"$block_type_args": {...}}} an unregistered type built from the arguments,
     * {@code {"$parse_block": markup}} the first parsed block of the markup, normalised as the pipeline does. The
     * fluid typography functions (Task 3) answer on the theme's settings, inside a fresh scope.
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
            // E3 Task 2: the wrapper path outside a block render, and the generated class name
            case "get_block_wrapper_attributes" -> {
                JsonNode extra = args.path(0);
                Map<String, Object> extras =
                        extra instanceof ObjectNode o ? SupportTestBlocks.extras(o) : new LinkedHashMap<>();
                result = ScopeAccess.run(() -> SupportsHarness.WRAPPER.attributes(extras));
            }
            case "wp_get_block_default_classname" ->
                result = GeneratedClassNameSupport.defaultClassName(args.path(0).asText());
            // E3 Task 4: the apply steps of colors, typography, border, spacing and dimensions on a type and attributes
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
            // E3 Task 5: wp_get_layout_style on a fresh store (its answer and the store's CSS) and the gap sanitiser
            case "wp_get_layout_style" -> {
                return Optional.of(layoutStyle(args));
            }
            case "wp_sanitize_block_gap_value" -> {
                JsonNode sanitized = GapValues.sanitize(args.path(0));
                result = sanitized == null ? NullNode.getInstance() : sanitized;
            }
            case "wp_typography_get_preset_inline_style_value" -> {
                if (!args.path(0).isTextual() || !args.path(1).isTextual()) {
                    return Optional.empty();
                }
                result = TypographySupport.presetInlineValue(
                        args.path(0).textValue(), args.path(1).textValue());
            }
            default -> {
                return Optional.empty();
            }
        }
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.set("result", OracleJson.MAPPER.valueToTree(result));
        return Optional.of(out);
    }

    /**
     * Task 5: {@code wp_get_layout_style(selector, layout, hasGapSupport = false, gap = null, skipGap = false,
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

    /** Task 4: the wrapper support bean behind a {@code wp_apply_*_support} function, on the theme's settings. */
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
     * Task 3: the three fluid typography functions on the theme fixture's settings. An unchanged size comes back as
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
    // --- Task 9: wp_filter_content_tags and wp_get_attachment_image --------------------------------------------------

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
                k -> new RequestRenderScope(false, in.path("threshold").asInt(ScopeContentMedia.DEFAULT_THRESHOLD)));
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

    /** A render context in the loop of the main query, or not. */
    private record LoopContext(boolean mainLoop) implements RenderContext {

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }
}
