package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * The data WordPress's {@code filter_script_module_interactivity_data} hands to the {@code @wordpress/interactivity}
 * module, and its module data body.
 */
final class ClientData {

    /**
     * The module data flags of a UTF-8 site: {@code <} and {@code >} escaped, slashes, characters outside ASCII and
     * the line terminators U+2028 and U+2029 as they are.
     */
    static final Set<PhpJson.Flag> FLAGS = EnumSet.of(
            PhpJson.Flag.HEX_TAG,
            PhpJson.Flag.UNESCAPED_SLASHES,
            PhpJson.Flag.UNESCAPED_UNICODE,
            PhpJson.Flag.UNESCAPED_LINE_TERMINATORS);

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private ClientData() {}

    /**
     * {@code config}, {@code state} and {@code derivedStateClosures}, each present only when it keeps a namespace:
     * namespaces in first-creation order, a namespace whose array is empty dropped, derived values as
     * {@link PhpJson#emptyObject()}, lists (keys {@code 0..n-1} in order) as array nodes; empty when nothing is kept.
     */
    static Optional<ObjectNode> data(Store store) {
        ObjectNode data = NODES.objectNode();
        JsonNode config = section(store.allConfig());
        if (config != null) {
            data.set("config", config);
        }
        JsonNode state = section(store.allState());
        if (state != null) {
            data.set("state", state);
        }
        ObjectNode derived = NODES.objectNode();
        for (Map.Entry<String, Set<String>> e : store.allDerived().entrySet()) {
            if (!e.getValue().isEmpty()) {
                ArrayNode paths = derived.putArray(e.getKey());
                e.getValue().forEach(paths::add);
            }
        }
        if (!derived.isEmpty()) {
            data.set("derivedStateClosures", PhpJson.isList(derived) ? PhpMerge.forOutput(derived) : derived);
        }
        return data.isEmpty() ? Optional.empty() : Optional.of(data);
    }

    /**
     * The module data body: empty when {@link #data} is empty; {@code ""} when {@code json_encode} fails (an infinite
     * or NaN number anywhere, or more than 512 nested arrays), as WordPress then prints an empty body.
     */
    static Optional<String> json(Store store) {
        return data(store).map(data -> PhpJson.encode(data, FLAGS).orElse(""));
    }

    private static JsonNode section(Map<String, ObjectNode> namespaces) {
        ObjectNode section = NODES.objectNode();
        for (Map.Entry<String, ObjectNode> e : namespaces.entrySet()) {
            if (!e.getValue().isEmpty()) {
                section.set(e.getKey(), e.getValue());
            }
        }
        return section.isEmpty() ? null : PhpMerge.forOutput(section);
    }
}
