package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.runtime.supports.SupportTestBlocks;
import org.quarkword.blocksrender.runtime.supports.SupportsAccess;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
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
            // E3 Task 1b: the reader-cases family
            case ReaderCases.RENDER -> Optional.of(supportsRender(c.request(), c.in()));
            case ReaderCases.CALL -> supportsCall(c.in());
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
        TestChain chain = chains.computeIfAbsent(
                remove, k -> TestChain.builder().remove(k).build());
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
    private static final Pipeline SUPPORTS_PIPELINE =
            new Pipeline(SUPPORTS_TYPES, TestBlocks.filters(List.of(), List.of()));

    /**
     * The driver's {@code supports_render}: {@code do_blocks(markup)} on the request group's scope with a fresh
     * block-supports store (the readers emptied the stores before every case), the case's extra wrapper attributes
     * in place, then the store's CSS. The inline styles, the duotone collections and the "after" probes are the
     * later tasks' fields.
     */
    private ObjectNode supportsRender(String request, ObjectNode in) {
        RequestRenderScope scope = scopes.computeIfAbsent(request, k -> new RequestRenderScope());
        JsonNode extra = in.get("extra");
        SupportTestBlocks.extra = extra instanceof ObjectNode o ? o.deepCopy() : OracleJson.MAPPER.createObjectNode();
        String markup = in.path("markup").asText("");
        return ScopeAccess.runIn(scope, () -> {
            scope.styleStores().clear();
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            out.put("html", SUPPORTS_PIPELINE.doBlocks(markup, TestBlocks.Context.NONE));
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
     * {@code {"$parse_block": markup}} the first parsed block of the markup, normalised as the pipeline does.
     */
    private static Optional<JsonNode> supportsCall(ObjectNode in) {
        String fn = in.path("fn").asText();
        JsonNode args = in.path("args");
        Object result;
        switch (fn) {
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
            default -> {
                return Optional.empty();
            }
        }
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.set("result", OracleJson.MAPPER.valueToTree(result));
        return Optional.of(out);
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
}
