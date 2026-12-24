package org.quarkword.lib.wpblocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Iterator;
import java.util.Map;

/**
 * Block attributes as WordPress holds them once it has decoded them: PHP arrays. Encoding them again gives an empty
 * object as an empty list, an object keyed 0, 1, ... as a list, and an integer beyond 64 bits as the float PHP reads
 * it as.
 */
final class PhpArrays {

    private PhpArrays() {}

    /** The value PHP's decode-to-arrays and encode give back for {@code node}. */
    static JsonNode roundTrip(JsonNode node) {
        if (node instanceof ObjectNode object) {
            if (object.isEmpty() || sequentialKeys(object)) {
                ArrayNode list = JsonNodeFactory.instance.arrayNode();
                object.forEach(value -> list.add(roundTrip(value)));
                return list;
            }
            ObjectNode copy = JsonNodeFactory.instance.objectNode();
            for (Iterator<Map.Entry<String, JsonNode>> it = object.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> entry = it.next();
                copy.set(entry.getKey(), roundTrip(entry.getValue()));
            }
            return copy;
        }
        if (node instanceof ArrayNode array) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            array.forEach(value -> copy.add(roundTrip(value)));
            return copy;
        }
        if (node.isBigInteger() && node.bigIntegerValue().bitLength() > 63) {
            return JsonNodeFactory.instance.numberNode(node.doubleValue());
        }
        return node;
    }

    private static boolean sequentialKeys(ObjectNode object) {
        int expected = 0;
        for (Iterator<String> names = object.fieldNames(); names.hasNext(); ) {
            if (!names.next().equals(Integer.toString(expected))) {
                return false;
            }
            expected++;
        }
        return true;
    }
}
