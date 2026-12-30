package org.quarkword.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * A list property of a block pattern as WordPress's PHP array holds it: the values with their integer keys. A list
 * given in code has the keys 0 to n-1; a list read from a pattern file's header keeps the place of each piece WordPress
 * dropped, so {@code a, 0, b} holds {@code a} at 0 and {@code b} at 2. A list with such gaps prints as PHP prints an
 * array whose keys are not 0 to n-1: a JSON object keyed by the keys, in order.
 *
 * @param values the values, in order
 * @param keys each value's key, ascending and not negative
 */
public record HeaderList(List<String> values, List<Integer> keys) {

    public HeaderList {
        values = List.copyOf(values);
        keys = List.copyOf(keys);
        if (values.size() != keys.size()) {
            throw new IllegalArgumentException("a key for each value: " + values.size() + " values, " + keys.size());
        }
        int previous = -1;
        for (int key : keys) {
            if (key <= previous) {
                throw new IllegalArgumentException("keys must ascend from 0: " + keys);
            }
            previous = key;
        }
    }

    /** The values keyed 0 to n-1, as a list given in code. */
    public static HeaderList of(List<String> values) {
        List<Integer> keys = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            keys.add(i);
        }
        return new HeaderList(values, keys);
    }

    /** Whether the keys are 0 to n-1, so PHP prints the array as a JSON list. */
    public boolean isList() {
        for (int i = 0; i < keys.size(); i++) {
            if (keys.get(i) != i) {
                return false;
            }
        }
        return true;
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    /** Each value replaced by what {@code mapping} gives for it, at its key. */
    public HeaderList map(UnaryOperator<String> mapping) {
        Objects.requireNonNull(mapping, "mapping");
        List<String> mapped = new ArrayList<>(values.size());
        values.forEach(value -> mapped.add(mapping.apply(value)));
        return new HeaderList(mapped, keys);
    }

    /** The list as PHP's JSON encoding prints the array: a list when the keys are 0 to n-1, else an object. */
    public JsonNode toJson() {
        JsonNodeFactory nodes = JsonNodeFactory.instance;
        if (isList()) {
            ArrayNode list = nodes.arrayNode(values.size());
            values.forEach(list::add);
            return list;
        }
        ObjectNode object = nodes.objectNode();
        for (int i = 0; i < values.size(); i++) {
            object.put(Integer.toString(keys.get(i)), values.get(i));
        }
        return object;
    }
}
