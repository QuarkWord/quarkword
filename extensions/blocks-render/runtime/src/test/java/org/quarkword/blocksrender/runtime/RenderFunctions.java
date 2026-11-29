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
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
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
}
