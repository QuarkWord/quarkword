package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.POJONode;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * PHP arrays on Jackson trees, as {@code json_decode($text, true)} gives them: an {@link ObjectNode} or an
 * {@link ArrayNode} is a PHP array (an array node's indexes are its integer keys, an object's keys are read as PHP
 * reads array keys), every other node is a leaf. A {@link DerivedState} node and {@link PhpJson#emptyObject()} are
 * leaves too (PHP objects). Every walk here is iterative, so no input depth overflows the stack.
 */
final class PhpMerge {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private PhpMerge() {}

    /** Whether the node is a PHP array. */
    static boolean isArray(JsonNode node) {
        return node.isObject() || node.isArray();
    }

    /**
     * PHP's {@code array_replace_recursive($target, $source)} written into {@code target}: a key whose old and new
     * values are both arrays (lists included) merges inside; any other pair takes the new value in the old key's
     * place; a new key goes last. An array node that gains a key which is not its next index becomes an object node
     * in its parent. {@code source} must be a copy owned by the caller ({@link #copy}): its nodes are put into
     * {@code target} as they are.
     */
    static void replaceRecursive(ObjectNode target, JsonNode source) {
        Deque<Frame> frames = new ArrayDeque<>();
        frames.push(new Frame(target, source, null, null));
        while (!frames.isEmpty()) {
            Frame frame = frames.pop();
            JsonNode into = frame.target;
            if (into instanceof ArrayNode list && needsKeys(list, frame.source)) {
                ObjectNode keyed = toObject(list);
                put(frame.parent, frame.key, keyed);
                into = keyed;
            }
            for (Iterator<Map.Entry<String, JsonNode>> it = entries(frame.source); it.hasNext(); ) {
                Map.Entry<String, JsonNode> entry = it.next();
                JsonNode old = get(into, entry.getKey());
                if (old != null && isArray(old) && isArray(entry.getValue())) {
                    frames.push(new Frame(old, entry.getValue(), into, entry.getKey()));
                } else {
                    put(into, entry.getKey(), entry.getValue());
                }
            }
        }
    }

    /**
     * {@link #replaceRecursive} into a new array that shares every part of {@code target} and {@code source} it does
     * not change: {@code target} is never written, only the arrays on the merged paths are copied (shallowly), so a
     * merge costs the size of {@code source} plus the widths of the arrays it merges into. Neither argument may be
     * changed afterwards, since the result shares their nodes.
     */
    static ObjectNode replaceRecursiveShared(ObjectNode target, JsonNode source) {
        ObjectNode root = (ObjectNode) shallow(target);
        Deque<Frame> frames = new ArrayDeque<>();
        frames.push(new Frame(root, source, null, null));
        while (!frames.isEmpty()) {
            Frame frame = frames.pop();
            JsonNode into = frame.target;
            if (into instanceof ArrayNode list && needsKeys(list, frame.source)) {
                ObjectNode keyed = toObject(list);
                put(frame.parent, frame.key, keyed);
                into = keyed;
            }
            for (Iterator<Map.Entry<String, JsonNode>> it = entries(frame.source); it.hasNext(); ) {
                Map.Entry<String, JsonNode> entry = it.next();
                JsonNode old = get(into, entry.getKey());
                JsonNode value = entry.getValue();
                if (old != null && isArray(old) && isArray(value)) {
                    if (!value.isEmpty()) {
                        JsonNode copy = shallow(old);
                        put(into, entry.getKey(), copy);
                        frames.push(new Frame(copy, value, into, entry.getKey()));
                    }
                } else {
                    put(into, entry.getKey(), value);
                }
            }
        }
        return root;
    }

    /** A new array holding the same nodes. */
    private static JsonNode shallow(JsonNode array) {
        if (array instanceof ArrayNode list) {
            ArrayNode copy = NODES.arrayNode(list.size());
            copy.addAll(list);
            return copy;
        }
        ObjectNode copy = NODES.objectNode();
        copy.setAll((ObjectNode) array);
        return copy;
    }

    /**
     * A deep copy, iterative: arrays are copied, leaves are immutable and kept ({@code MissingNode} becomes
     * {@code null}).
     *
     * @throws IllegalArgumentException for a node that is not a PHP value: a binary node or a POJO node other than
     *     a {@link DerivedState} node or {@link PhpJson#emptyObject()}
     */
    static JsonNode copy(JsonNode value) {
        return copy(value, false);
    }

    /**
     * A deep copy as PHP's {@code json_encode} sees the value: a {@link DerivedState} node becomes
     * {@link PhpJson#emptyObject()} (a closure prints {@code {}}) and an object node whose keys are {@code 0..n-1} in
     * order becomes an array node (a PHP list).
     */
    static JsonNode forOutput(JsonNode value) {
        return copy(value, true);
    }

    private static JsonNode copy(JsonNode value, boolean output) {
        if (!isArray(value)) {
            return leaf(value, output);
        }
        JsonNode root = container(value, output);
        Deque<JsonNode[]> pairs = new ArrayDeque<>();
        pairs.push(new JsonNode[] {value, root});
        while (!pairs.isEmpty()) {
            JsonNode[] pair = pairs.pop();
            JsonNode target = pair[1];
            for (Iterator<Map.Entry<String, JsonNode>> it = entries(pair[0]); it.hasNext(); ) {
                Map.Entry<String, JsonNode> entry = it.next();
                JsonNode child = entry.getValue();
                JsonNode copied;
                if (isArray(child)) {
                    copied = container(child, output);
                    pairs.push(new JsonNode[] {child, copied});
                } else {
                    copied = leaf(child, output);
                }
                if (target instanceof ArrayNode list) {
                    list.add(copied);
                } else {
                    ((ObjectNode) target).set(entry.getKey(), copied);
                }
            }
        }
        return root;
    }

    private static JsonNode container(JsonNode array, boolean output) {
        if (array.isArray() || (output && PhpJson.isList(array))) {
            return NODES.arrayNode(array.size());
        }
        return NODES.objectNode();
    }

    private static JsonNode leaf(JsonNode value, boolean output) {
        switch (value.getNodeType()) {
            case POJO -> {
                if (DerivedState.of(value).isPresent()) {
                    return output ? PhpJson.emptyObject() : value;
                }
                if (PhpJson.isEmptyObject(value)) {
                    return value;
                }
                throw new IllegalArgumentException(
                        "not a PHP value: a POJO node holding " + typeName(((POJONode) value).getPojo()));
            }
            case BINARY -> throw new IllegalArgumentException("not a PHP value: a binary node");
            case MISSING -> {
                return NODES.nullNode();
            }
            default -> {
                return value;
            }
        }
    }

    private static String typeName(Object pojo) {
        return pojo == null ? "null" : pojo.getClass().getName();
    }

    /**
     * The value at PHP key {@code key} of an array: an object's property, or an array node's element at the key's
     * integer; {@code null} when the key is not there.
     */
    static JsonNode get(JsonNode array, String key) {
        if (array instanceof ArrayNode list) {
            int index = index(key);
            return index >= 0 && index < list.size() ? list.get(index) : null;
        }
        return array.get(key);
    }

    private static void put(JsonNode array, String key, JsonNode value) {
        if (array instanceof ArrayNode list) {
            int index = index(key);
            if (index < list.size()) {
                list.set(index, value);
            } else {
                list.add(value);
            }
        } else {
            ((ObjectNode) array).set(key, value);
        }
    }

    /** Whether writing {@code source}'s keys into {@code list} adds a key that is not the list's next index. */
    private static boolean needsKeys(ArrayNode list, JsonNode source) {
        if (source.isArray()) {
            return false;
        }
        int size = list.size();
        for (Iterator<String> names = source.fieldNames(); names.hasNext(); ) {
            int index = index(names.next());
            if (index < 0 || index > size) {
                return true;
            }
            if (index == size) {
                size++;
            }
        }
        return false;
    }

    private static ObjectNode toObject(ArrayNode list) {
        ObjectNode keyed = NODES.objectNode();
        for (int i = 0; i < list.size(); i++) {
            keyed.set(Integer.toString(i), list.get(i));
        }
        return keyed;
    }

    /** The entries of a PHP array in order: an array node's keys are its indexes as text. */
    static Iterator<Map.Entry<String, JsonNode>> entries(JsonNode array) {
        if (!array.isArray()) {
            return array.fields();
        }
        Iterator<JsonNode> elements = array.elements();
        return new Iterator<>() {
            private int index;

            @Override
            public boolean hasNext() {
                return elements.hasNext();
            }

            @Override
            public Map.Entry<String, JsonNode> next() {
                return Map.entry(Integer.toString(index++), elements.next());
            }
        };
    }

    /**
     * The list index a PHP array key stands for: a decimal integer without sign or leading zero (as PHP turns such a
     * string key into an integer) that fits in an {@code int}; -1 for any other key.
     */
    static int index(String key) {
        int length = key.length();
        if (length == 0 || length > 10 || (key.charAt(0) == '0' && length > 1)) {
            return -1;
        }
        long value = 0;
        for (int i = 0; i < length; i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value <= Integer.MAX_VALUE ? (int) value : -1;
    }

    private record Frame(JsonNode target, JsonNode source, JsonNode parent, String key) {}
}
