package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.quarkword.core.runtime.PhpValues;

/**
 * A PHP array read from JSON: a JSON list has the keys 0, 1, ...; a JSON object its member names, where a canonical
 * decimal integer name is an integer key as PHP makes it. Written back as JSON the way PHP's {@code json_encode}
 * writes an array: a list when its keys are 0 to n-1 in order, else an object.
 */
final class PhpArray {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final Map<String, JsonNode> entries = new LinkedHashMap<>();
    private long next;

    /** Whether a value is a PHP array (a JSON list or object). */
    static boolean isArray(JsonNode value) {
        return value != null && (value.isArray() || value.isObject());
    }

    /** The PHP array a JSON list or object stands for; values are copied. */
    static PhpArray of(JsonNode container) {
        PhpArray array = new PhpArray();
        if (container == null) {
            return array;
        }
        if (container.isArray()) {
            for (JsonNode element : container) {
                array.append(element.deepCopy());
            }
        } else if (container.isObject()) {
            for (Map.Entry<String, JsonNode> field : container.properties()) {
                array.put(field.getKey(), field.getValue().deepCopy());
            }
        }
        return array;
    }

    /** PHP's {@code array_merge}: integer keys renumbered from 0 in order, named keys overwritten in place. */
    static PhpArray merge(PhpArray first, PhpArray second) {
        PhpArray merged = new PhpArray();
        merged.mergeFrom(first);
        merged.mergeFrom(second);
        return merged;
    }

    /** {@code isset($array[$key])}: the key exists and its value is not null. */
    boolean isSet(String key) {
        JsonNode value = entries.get(key);
        return value != null && !value.isNull();
    }

    boolean has(String key) {
        return entries.containsKey(key);
    }

    JsonNode get(String key) {
        return entries.get(key);
    }

    Set<Map.Entry<String, JsonNode>> entries() {
        return entries.entrySet();
    }

    void put(String key, JsonNode value) {
        entries.put(key, value);
        long index = integerKey(key);
        if (index != NOT_AN_INTEGER && index >= next) {
            next = index == Long.MAX_VALUE ? index : index + 1;
        }
    }

    void remove(String key) {
        entries.remove(key);
    }

    void append(JsonNode value) {
        put(Long.toString(next), value);
    }

    /** PHP's {@code array_unique} with string comparison: the first entry of each string value is kept, with its key. */
    PhpArray unique() {
        PhpArray unique = new PhpArray();
        Set<String> seen = new HashSet<>();
        for (Map.Entry<String, JsonNode> entry : entries.entrySet()) {
            if (seen.add(PhpValues.toPhpString(entry.getValue()))) {
                unique.put(entry.getKey(), entry.getValue());
            }
        }
        unique.next = next;
        return unique;
    }

    /** The array as {@code json_encode} writes it, nested arrays included. */
    JsonNode toJson() {
        if (sequential(entries)) {
            ArrayNode list = NODES.arrayNode();
            entries.values().forEach(value -> list.add(normalize(value)));
            return list;
        }
        ObjectNode object = NODES.objectNode();
        entries.forEach((key, value) -> object.set(key, normalize(value)));
        return object;
    }

    /** A copy of a JSON value with every nested array written as {@code json_encode} writes a PHP array. */
    static JsonNode normalize(JsonNode value) {
        if (value == null) {
            return NODES.nullNode();
        }
        if (isArray(value)) {
            return of(value).toJson();
        }
        return value.deepCopy();
    }

    private void mergeFrom(PhpArray other) {
        for (Map.Entry<String, JsonNode> entry : other.entries.entrySet()) {
            if (integerKey(entry.getKey()) == NOT_AN_INTEGER) {
                put(entry.getKey(), entry.getValue());
            } else {
                append(entry.getValue());
            }
        }
    }

    private static boolean sequential(Map<String, JsonNode> entries) {
        long expected = 0;
        for (String key : entries.keySet()) {
            if (integerKey(key) != expected) {
                return false;
            }
            expected++;
        }
        return true;
    }

    private static final long NOT_AN_INTEGER = Long.MIN_VALUE;

    /**
     * The integer a key stands for when PHP turns it into an integer key ({@code "5"}, {@code "-3"}, not {@code "05"},
     * {@code "-0"} or a number beyond the 64-bit range); {@link #NOT_AN_INTEGER} otherwise.
     */
    private static long integerKey(String key) {
        int length = key.length();
        if (length == 0 || length > 20) {
            return NOT_AN_INTEGER;
        }
        int start = key.charAt(0) == '-' ? 1 : 0;
        if (start == length) {
            return NOT_AN_INTEGER;
        }
        if (key.charAt(start) == '0' && (length - start > 1 || start == 1)) {
            return NOT_AN_INTEGER;
        }
        for (int i = start; i < length; i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return NOT_AN_INTEGER;
            }
        }
        try {
            long value = Long.parseLong(key);
            return value == NOT_AN_INTEGER ? NOT_AN_INTEGER : value;
        } catch (NumberFormatException e) {
            return NOT_AN_INTEGER;
        }
    }
}
