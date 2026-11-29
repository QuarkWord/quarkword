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
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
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
}
