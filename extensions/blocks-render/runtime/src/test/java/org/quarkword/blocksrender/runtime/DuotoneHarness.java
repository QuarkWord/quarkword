package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.supports.BlockSelectors;
import org.quarkword.blocksrender.runtime.supports.DuotonePresets;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;
import org.quarkword.blocksrender.runtime.supports.DuotoneSvg;
import org.quarkword.blocksrender.runtime.supports.FixedGlobalSettings;
import org.quarkword.blocksrender.runtime.supports.SettingsSnapshot;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The duotone parts of the supports parity functions, kept out of {@link RenderFunctions} so that its
 * hunks stay small.
 *
 * <ul>
 *   <li>{@link #installThemeJson}: a case's {@code themeJson} block duotone ({@code styles.blocks.<name>.filter}),
 *       which the bt.jsonl recording merged into the theme's theme.json, installed in the request group's settings snapshot, the
 *       {@code var:} form written as {@code wp_get_global_styles} gives it ({@code var(--wp--...)}, {@code |} as
 *       {@code --}); and a case's {@code qwDuotoneSettings} (the {@code color.duotone} WordPress merged from a
 *       {@code themeJson} preset list, which the fuzz generator records from php beforehand) as the snapshot's
 *       presets. Other theme.json keys are left to their supports.
 *   <li>{@link #collected}: the driver's {@code duotone} field: what the request group's duotone state holds.
 *   <li>{@link #call}: the duotone functions of {@code supports_call}.
 * </ul>
 */
public final class DuotoneHarness {

    private DuotoneHarness() {}

    /** Installs the case's theme.json duotone in {@code scope}'s snapshot; nothing when the case has none. */
    public static void installThemeJson(RenderScope scope, String theme, ObjectNode in) {
        JsonNode blocks = in.path("themeJson").path("styles").path("blocks");
        JsonNode presets = in.get("qwDuotoneSettings");
        boolean anyFilter = false;
        if (blocks.isObject()) {
            for (Map.Entry<String, JsonNode> block : blocks.properties()) {
                anyFilter |= block.getValue().has("filter");
            }
        }
        if (!anyFilter && presets == null) {
            return;
        }
        FixedGlobalSettings fixture = ThemeFixture.load(theme).globalSettings();
        ObjectNode settings = fixture.settings().deepCopy();
        ObjectNode styles = fixture.styles().deepCopy();
        if (anyFilter) {
            ObjectNode target = styles.has("blocks") && styles.get("blocks").isObject()
                    ? (ObjectNode) styles.get("blocks")
                    : styles.putObject("blocks");
            for (Map.Entry<String, JsonNode> block : blocks.properties()) {
                JsonNode filter = block.getValue().get("filter");
                if (filter == null) {
                    continue;
                }
                ObjectNode node =
                        target.get(block.getKey()) instanceof ObjectNode o ? o : target.putObject(block.getKey());
                node.set("filter", converted(filter));
            }
        }
        if (presets != null) {
            ObjectNode color = settings.get("color") instanceof ObjectNode o ? o : settings.putObject("color");
            color.set("duotone", presets.deepCopy());
        }
        SettingsSnapshot.of(scope, new FixedGlobalSettings(settings, styles, fixture.themeHasThemeJson()));
    }

    /** {@code var:a|b} as {@code var(--wp--a--b)}, through objects; other values as they are. */
    private static JsonNode converted(JsonNode node) {
        if (node.isTextual() && node.textValue().startsWith("var:")) {
            return JsonNodeFactory.instance.textNode(
                    "var(--wp--" + node.textValue().substring(4).replace("|", "--") + ")");
        }
        if (node.isObject()) {
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            node.properties().forEach(e -> out.set(e.getKey(), converted(e.getValue())));
            return out;
        }
        return node.deepCopy();
    }

    /** The driver's {@code duotone} field: {@code css}, {@code presets} and {@code svg}, each only when non-empty. */
    public static ObjectNode collected(RenderScope scope) {
        DuotoneState state = DuotoneState.of(scope);
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        if (!state.rules().isEmpty()) {
            out.put("css", state.rulesCss(false));
        }
        if (!state.presets().isEmpty()) {
            out.put("presets", state.presetsCss());
        }
        if (!state.filters().isEmpty()) {
            out.put("svg", state.svgMarkup(scope.scriptDebug()));
        }
        return out;
    }

    /** The duotone functions of {@code supports_call}; empty for any other function. */
    static Optional<Object> call(
            String theme, String fn, JsonNode args, Function<JsonNode, Optional<BlockType>> blockType) {
        switch (fn) {
            case "wp_get_block_css_selector" -> {
                Optional<BlockType> type = blockType.apply(args.path(0));
                if (type.isEmpty()) {
                    return Optional.of(NullNode.getInstance());
                }
                JsonNode target = args.has(1) ? args.get(1) : JsonNodeFactory.instance.textNode("root");
                boolean fallback = args.path(2).asBoolean(false);
                Optional<JsonNode> found;
                if (target.isTextual()) {
                    found = BlockSelectors.of(type.get(), target.textValue(), fallback);
                } else if (target.isArray()) {
                    List<String> path = new ArrayList<>();
                    target.forEach(step -> path.add(step.asText()));
                    found = BlockSelectors.of(type.get(), path, fallback);
                } else {
                    found = Optional.empty();
                }
                return Optional.of(found.orElse(NullNode.getInstance()));
            }
            case "qw_supports_duotone_svg" -> {
                List<String> colors = new ArrayList<>();
                args.path(1).forEach(c -> colors.add(c.asText()));
                return Optional.of(DuotoneSvg.markup(args.path(0).asText(), colors));
            }
            case "WP_Duotone::migrate_experimental_duotone_support_flag" -> {
                JsonNode metadata = args.path(1);
                if (!args.path(0).equals(metadata)
                        || metadata.size() != 1
                        || !metadata.path("supports").isObject()) {
                    return Optional.empty();
                }
                ObjectNode json = OracleJson.MAPPER.createObjectNode().put("name", "qw/migrated");
                json.set("supports", metadata.get("supports"));
                ObjectNode out = OracleJson.MAPPER.createObjectNode();
                ObjectNode migrated = BlockType.fromBlockJson(json).supports();
                // PHP writes an empty array as []
                out.set("supports", migrated.isEmpty() ? OracleJson.MAPPER.createArrayNode() : migrated);
                return Optional.of(out);
            }
            case "WP_Duotone::add_editor_settings" -> {
                JsonNode settings = args.path(0);
                ObjectNode given = settings instanceof ObjectNode o
                        ? o
                        : settings instanceof ArrayNode a && a.isEmpty() ? OracleJson.MAPPER.createObjectNode() : null;
                if (given == null) {
                    return Optional.empty();
                }
                FixedGlobalSettings fixture = ThemeFixture.load(theme).globalSettings();
                return Optional.of(DuotonePresets.of(SettingsSnapshot.of(new RequestRenderScope(), fixture))
                        .editorSettings(given, false));
            }
            default -> {
                return Optional.empty();
            }
        }
    }
}
