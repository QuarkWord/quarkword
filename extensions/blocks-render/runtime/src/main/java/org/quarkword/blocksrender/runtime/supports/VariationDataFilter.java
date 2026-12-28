package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockStyleVariationCss;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code wp_render_block_style_variation_support_styles}: a block whose {@code className} names block
 * style variations ({@link VariationNames#from}) gets the first of them the theme styles for its block type, the first
 * whose {@code styles.blocks.<block>.variations.<name>} in the merged styles is not PHP-empty. That variation takes the
 * request's next unique id, {@code <name>--<n>} ({@code wp_unique_id}), whatever comes of it; its {@code ref} values
 * are resolved ({@link #resolveRefs}) and the {@link BlockStyleVariationCss} bean renders the instance's stylesheet.
 * Non-empty CSS becomes inline CSS of the style handle {@code block-style-variation-styles} and the block's
 * {@code className} gains {@code is-style-<instance>}; the variation class filter then copies that class to the first
 * tag. The render does not queue the handle: WordPress queues it at {@code wp_enqueue_scripts}, whatever renders, so
 * the page's printer queues it when it holds inline CSS.
 */
@ApplicationScoped
@Priority(SupportOrder.DATA_VARIATION)
public class VariationDataFilter implements BlockDataFilter {

    /** The style handle the instance stylesheets are added to. */
    static final String HANDLE = "block-style-variation-styles";

    private static final Logger LOG = Logger.getLogger(VariationDataFilter.class);
    /** The schema version of the merged theme.json data a {@code ref} path starts in. */
    private static final int THEME_JSON_VERSION = 3;

    private final GlobalSettings settings;
    private final BlockStyleVariationCss css;

    @Inject
    public VariationDataFilter(GlobalSettings settings, BlockStyleVariationCss css) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.css = Objects.requireNonNull(css, "css");
    }

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        String blockName = parsed.name();
        if (blockName == null) {
            return parsed;
        }
        JsonNode className = parsed.attribute("className");
        List<String> names = VariationNames.from(className);
        if (names == null || names.isEmpty()) {
            return parsed;
        }
        SettingsSnapshot snapshot = SettingsSnapshot.of(scope, settings);
        Optional<JsonNode> variations = snapshot.style("blocks", blockName, "variations");
        if (variations.isEmpty() || !variations.get().isObject()) {
            return parsed;
        }
        String name = null;
        JsonNode found = null;
        for (String candidate : names) {
            JsonNode variation = variations.get().get(candidate);
            if (Supports.truthy(variation)) {
                name = candidate;
                found = variation;
                break;
            }
        }
        if (found == null) {
            return parsed;
        }
        JsonNode variation = resolveRefs(found.deepCopy(), root(snapshot));
        String instance = scope.uniqueId(name + "--");
        JsonNode elements = JsonNodeFactory.instance.objectNode();
        JsonNode blocks = JsonNodeFactory.instance.objectNode();
        if (variation instanceof ObjectNode object) {
            elements = orEmpty(object.remove("elements"));
            blocks = orEmpty(object.remove("blocks"));
        }
        JsonNode viewport = snapshot.setting("viewport").orElse(NullNode.getInstance());
        String stylesheet = css.css(blockName, instance, variation, elements, blocks, viewport);
        if (stylesheet == null || stylesheet.isEmpty()) {
            return parsed;
        }
        scope.assets().addInlineStyle(HANDLE, stylesheet);
        return parsed.withAttribute("className", TextNode.valueOf(className.textValue() + " is-style-" + instance));
    }

    private static JsonNode orEmpty(JsonNode node) {
        return node == null ? JsonNodeFactory.instance.objectNode() : node;
    }

    /** The merged theme.json data a {@code ref} path is read in: its version, settings and styles. */
    private static ObjectNode root(SettingsSnapshot snapshot) {
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.put("version", THEME_JSON_VERSION);
        root.set("settings", snapshot.settings());
        root.set("styles", snapshot.styles());
        return root;
    }

    /**
     * WordPress's {@code wp_resolve_block_style_variation_ref_values} on {@code variation}, which it changes and
     * returns: every object nested in it (not the variation itself) that has a {@code ref} key is replaced by the value
     * at that dot-separated path of {@code root} (objects by key, lists by a canonical position); a path that finds
     * nothing or {@code null}, and a {@code ref} that is not text, remove the key, and a list that loses an entry
     * other than its last becomes an object keyed by the remaining positions, as PHP's array does. A replacement is
     * kept as it is; every other object or list is walked into.
     */
    static JsonNode resolveRefs(JsonNode variation, JsonNode root) {
        Objects.requireNonNull(root, "root");
        if (variation instanceof ObjectNode object) {
            List<String> removed = new ArrayList<>();
            Map<String, JsonNode> replaced = new LinkedHashMap<>();
            for (Map.Entry<String, JsonNode> entry : object.properties()) {
                JsonNode value = entry.getValue();
                if (value.isObject() && value.has("ref")) {
                    JsonNode resolved = lookup(value.get("ref"), root);
                    if (resolved == null) {
                        removed.add(entry.getKey());
                    } else {
                        replaced.put(entry.getKey(), resolved.deepCopy());
                    }
                } else if (value.isContainerNode()) {
                    replaced.put(entry.getKey(), resolveRefs(value, root));
                }
            }
            // a key keeps its place when its value is replaced
            replaced.forEach(object::set);
            removed.forEach(object::remove);
            return object;
        }
        if (variation instanceof ArrayNode list) {
            List<JsonNode> kept = new ArrayList<>();
            List<Integer> positions = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                JsonNode value = list.get(i);
                if (value.isObject() && value.has("ref")) {
                    JsonNode resolved = lookup(value.get("ref"), root);
                    if (resolved != null) {
                        kept.add(resolved.deepCopy());
                        positions.add(i);
                    }
                } else {
                    kept.add(value.isContainerNode() ? resolveRefs(value, root) : value);
                    positions.add(i);
                }
            }
            boolean listed = true;
            for (int i = 0; i < positions.size(); i++) {
                listed &= positions.get(i) == i;
            }
            if (listed) {
                ArrayNode out = JsonNodeFactory.instance.arrayNode();
                kept.forEach(out::add);
                return out;
            }
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            for (int i = 0; i < kept.size(); i++) {
                out.set(Integer.toString(positions.get(i)), kept.get(i));
            }
            return out;
        }
        return variation;
    }

    /** The value a {@code ref} names in {@code root}, or null when there is none (or it is {@code null}). */
    private static JsonNode lookup(JsonNode ref, JsonNode root) {
        if (ref.isContainerNode()) {
            // WordPress stops with a type error on an array ref; it is dropped here
            LOG.debug("a block style variation ref that is an array is ignored");
            return null;
        }
        if (!ref.isTextual()) {
            // the scalar's text names no key of the merged data's top level (version, settings, styles)
            return null;
        }
        JsonNode node = root;
        String path = ref.textValue();
        int start = 0;
        while (true) {
            int dot = path.indexOf('.', start);
            String step = dot < 0 ? path.substring(start) : path.substring(start, dot);
            node = step(node, step);
            if (node == null) {
                return null;
            }
            if (dot < 0) {
                return node.isNull() ? null : node;
            }
            start = dot + 1;
        }
    }

    private static JsonNode step(JsonNode node, String key) {
        if (node.isObject()) {
            return node.get(key);
        }
        if (node.isArray()) {
            int index = listIndex(key);
            return index < 0 || index >= node.size() ? null : node.get(index);
        }
        return null;
    }

    /** The position a PHP string key addresses in a list: canonical decimal text, else -1. */
    private static int listIndex(String step) {
        if (step.isEmpty() || step.length() > 9 || (step.length() > 1 && step.charAt(0) == '0')) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < step.length(); i++) {
            char ch = step.charAt(i);
            if (ch < '0' || ch > '9') {
                return -1;
            }
            value = value * 10 + (ch - '0');
        }
        return value;
    }
}
