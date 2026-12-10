package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.InteractivityData;

/**
 * The interactivity state and configuration of one render scope. Same-thread, as the scope is.
 *
 * <p>A merge changes the held values in place, so its cost follows the size of the value given, not of what the
 * namespace already holds: a page that adds one entry per image adds each in constant time. A held container is
 * rebuilt only when the merge changes its shape (a list whose new keys do not continue its indexes becomes a map; a
 * map whose keys are {@code 0, 1, ...} in order becomes a list), which happens once for a container.
 */
final class ScopeInteractivityData implements InteractivityData {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final Map<String, ObjectNode> state = new LinkedHashMap<>();
    private final Map<String, ObjectNode> config = new LinkedHashMap<>();

    @Override
    public ObjectNode state(String namespace, ObjectNode state) {
        return copy(merge(this.state, namespace, state));
    }

    @Override
    public ObjectNode config(String namespace, ObjectNode config) {
        return copy(merge(this.config, namespace, config));
    }

    @Override
    public void mergeState(String namespace, ObjectNode state) {
        merge(this.state, namespace, state);
    }

    @Override
    public void mergeConfig(String namespace, ObjectNode config) {
        merge(this.config, namespace, config);
    }

    @Override
    public Optional<JsonNode> stateValue(String namespace, String... path) {
        Objects.requireNonNull(namespace, "namespace");
        JsonNode node = state.get(namespace);
        for (String key : path) {
            if (node == null) {
                return Optional.empty();
            }
            Objects.requireNonNull(key, "path");
            node = node.isObject() ? node.get(key) : node.isArray() ? at((ArrayNode) node, key) : null;
        }
        return Optional.ofNullable(node).map(JsonNode::deepCopy);
    }

    @Override
    public Map<String, ObjectNode> allState() {
        return copies(state);
    }

    @Override
    public Map<String, ObjectNode> allConfig() {
        return copies(config);
    }

    private static ObjectNode copy(ObjectNode held) {
        return held == null ? NODES.objectNode() : held.deepCopy();
    }

    /** {@code value} merged into the namespace's value, in place; the namespace's value afterwards, null for none. */
    private static ObjectNode merge(Map<String, ObjectNode> store, String namespace, ObjectNode value) {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(value, "value");
        ObjectNode held = store.get(namespace);
        if (!value.isEmpty()) {
            if (held == null) {
                held = NODES.objectNode();
                store.put(namespace, held);
            }
            // a namespace's value is a map: a list-shaped one is kept as the map of its indexes, which PHP encodes
            // alike, so its keys are merged without a shape check
            mergeInto(held, value);
        }
        return held;
    }

    /**
     * PHP's {@code array_replace_recursive(base, replacement)} on two containers: the keys of {@code base} in order
     * with those of {@code replacement} put over them, containers on both sides merged again. {@code base} itself,
     * changed, when the result keeps its shape; else a new container (the result is a list when its keys are
     * {@code 0, 1, ...} in order).
     */
    private static JsonNode replaceRecursive(JsonNode base, JsonNode replacement) {
        // a map that is not list-shaped stays so: its keys keep their places and new keys go last
        if (base instanceof ObjectNode object && !listShaped(object)) {
            mergeInto(object, replacement);
            return object;
        }
        // a list stays one when every new key continues its indexes in order
        if (base instanceof ArrayNode array && continuesIndexes(array, replacement)) {
            mergeInto(array, replacement);
            return array;
        }
        Map<String, JsonNode> entries = entries(base);
        for (Iterator<Map.Entry<String, JsonNode>> it = entriesIterator(replacement); it.hasNext(); ) {
            Map.Entry<String, JsonNode> entry = it.next();
            entries.put(entry.getKey(), merged(entries.get(entry.getKey()), entry.getValue()));
        }
        return container(entries);
    }

    /** {@code replacement}'s entries put over {@code object}'s, in place. */
    private static void mergeInto(ObjectNode object, JsonNode replacement) {
        for (Iterator<Map.Entry<String, JsonNode>> it = entriesIterator(replacement); it.hasNext(); ) {
            Map.Entry<String, JsonNode> entry = it.next();
            JsonNode old = object.get(entry.getKey());
            JsonNode merged = merged(old, entry.getValue());
            if (merged != old) {
                // an existing key keeps its place
                object.set(entry.getKey(), merged);
            }
        }
    }

    /** {@code replacement}'s entries put over {@code array}'s, in place; its new keys continue the indexes. */
    private static void mergeInto(ArrayNode array, JsonNode replacement) {
        for (Iterator<Map.Entry<String, JsonNode>> it = entriesIterator(replacement); it.hasNext(); ) {
            Map.Entry<String, JsonNode> entry = it.next();
            int index = Integer.parseInt(entry.getKey());
            if (index < array.size()) {
                JsonNode old = array.get(index);
                JsonNode merged = merged(old, entry.getValue());
                if (merged != old) {
                    array.set(index, merged);
                }
            } else {
                array.add(entry.getValue().deepCopy());
            }
        }
    }

    /** The value a key holds after the merge: containers on both sides merged, else a copy of the new value. */
    private static JsonNode merged(JsonNode old, JsonNode value) {
        if (old != null && old.isContainerNode() && value.isContainerNode()) {
            return replaceRecursive(old, value);
        }
        return value.deepCopy();
    }

    /** Whether {@code replacement}'s keys are indexes of {@code array} or continue them, in order. */
    private static boolean continuesIndexes(ArrayNode array, JsonNode replacement) {
        int next = array.size();
        for (Iterator<Map.Entry<String, JsonNode>> it = entriesIterator(replacement); it.hasNext(); ) {
            String key = it.next().getKey();
            int index = index(key);
            if (index >= 0 && index < array.size()) {
                continue;
            }
            if (index != next) {
                return false;
            }
            next++;
        }
        return true;
    }

    /** The list index {@code key} writes ({@code 0}, {@code 1}, ... in decimal, without leading zeros); -1 for none. */
    private static int index(String key) {
        if (key.isEmpty() || key.length() > 9 || (key.length() > 1 && key.charAt(0) == '0')) {
            return -1;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
        }
        return Integer.parseInt(key);
    }

    private static JsonNode at(ArrayNode array, String key) {
        int index = index(key);
        return index >= 0 && index < array.size() ? array.get(index) : null;
    }

    /**
     * Whether a map's keys are {@code 0, 1, ...} in order (an empty map included), so that PHP would encode it as a
     * list. Stops at the first key out of order.
     */
    private static boolean listShaped(ObjectNode object) {
        int index = 0;
        for (Iterator<String> names = object.fieldNames(); names.hasNext(); ) {
            if (!names.next().equals(Integer.toString(index++))) {
                return false;
            }
        }
        return true;
    }

    /** A container's entries as PHP keys them: a list by its indexes, a map by its keys. */
    private static Map<String, JsonNode> entries(JsonNode node) {
        Map<String, JsonNode> entries = new LinkedHashMap<>();
        entriesIterator(node).forEachRemaining(entry -> entries.put(entry.getKey(), entry.getValue()));
        return entries;
    }

    private static Iterator<Map.Entry<String, JsonNode>> entriesIterator(JsonNode node) {
        if (node.isObject()) {
            return node.properties().iterator();
        }
        Iterator<JsonNode> values = node.elements();
        return new Iterator<>() {
            private int index;

            @Override
            public boolean hasNext() {
                return values.hasNext();
            }

            @Override
            public Map.Entry<String, JsonNode> next() {
                return Map.entry(Integer.toString(index++), values.next());
            }
        };
    }

    /** The entries as PHP would encode them: a list when the keys are {@code 0, 1, ...} in order, else a map. */
    private static JsonNode container(Map<String, JsonNode> entries) {
        int index = 0;
        boolean list = true;
        for (String key : entries.keySet()) {
            if (!key.equals(Integer.toString(index++))) {
                list = false;
                break;
            }
        }
        if (list) {
            ArrayNode array = NODES.arrayNode(entries.size());
            entries.values().forEach(array::add);
            return array;
        }
        ObjectNode object = NODES.objectNode();
        entries.forEach(object::set);
        return object;
    }

    private static Map<String, ObjectNode> copies(Map<String, ObjectNode> store) {
        Map<String, ObjectNode> copy = new LinkedHashMap<>();
        store.forEach((namespace, value) -> copy.put(namespace, value.deepCopy()));
        return Collections.unmodifiableMap(copy);
    }
}
