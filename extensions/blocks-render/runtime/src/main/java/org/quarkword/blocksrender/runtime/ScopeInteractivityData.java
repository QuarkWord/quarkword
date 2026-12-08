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
import org.quarkword.blocksrender.InteractivityData;

/** The interactivity state and configuration of one render scope. Same-thread, as the scope is. */
final class ScopeInteractivityData implements InteractivityData {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final Map<String, ObjectNode> state = new LinkedHashMap<>();
    private final Map<String, ObjectNode> config = new LinkedHashMap<>();

    @Override
    public ObjectNode state(String namespace, ObjectNode state) {
        return merge(this.state, namespace, state);
    }

    @Override
    public ObjectNode config(String namespace, ObjectNode config) {
        return merge(this.config, namespace, config);
    }

    @Override
    public Map<String, ObjectNode> allState() {
        return copies(state);
    }

    @Override
    public Map<String, ObjectNode> allConfig() {
        return copies(config);
    }

    private static ObjectNode merge(Map<String, ObjectNode> store, String namespace, ObjectNode value) {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(value, "value");
        ObjectNode held = store.get(namespace);
        if (!value.isEmpty()) {
            JsonNode merged = replaceRecursive(held == null ? NODES.objectNode() : held, value);
            held = asObject(merged);
            store.put(namespace, held);
        }
        return held == null ? NODES.objectNode() : held.deepCopy();
    }

    /**
     * PHP's {@code array_replace_recursive(base, replacement)} on two containers, as a new container: the keys of
     * {@code base} in order with those of {@code replacement} put over them, containers on both sides merged again.
     */
    private static JsonNode replaceRecursive(JsonNode base, JsonNode replacement) {
        Map<String, JsonNode> entries = entries(base);
        for (Iterator<Map.Entry<String, JsonNode>> it = entriesIterator(replacement); it.hasNext(); ) {
            Map.Entry<String, JsonNode> entry = it.next();
            JsonNode old = entries.get(entry.getKey());
            JsonNode value = entry.getValue();
            if (old != null && old.isContainerNode() && value.isContainerNode()) {
                entries.put(entry.getKey(), replaceRecursive(old, value));
            } else {
                entries.put(entry.getKey(), value.deepCopy());
            }
        }
        return container(entries);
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

    /** A namespace's value is a map; a list-shaped one is kept as the map of its indexes, which PHP encodes alike. */
    private static ObjectNode asObject(JsonNode node) {
        if (node instanceof ObjectNode object) {
            return object;
        }
        ObjectNode object = NODES.objectNode();
        entriesIterator(node).forEachRemaining(entry -> object.set(entry.getKey(), entry.getValue()));
        return object;
    }

    private static Map<String, ObjectNode> copies(Map<String, ObjectNode> store) {
        Map<String, ObjectNode> copy = new LinkedHashMap<>();
        store.forEach((namespace, value) -> copy.put(namespace, value.deepCopy()));
        return Collections.unmodifiableMap(copy);
    }
}
