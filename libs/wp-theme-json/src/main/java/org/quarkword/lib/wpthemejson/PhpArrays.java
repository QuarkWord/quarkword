package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * JSON as PHP sees it. Text is decoded as {@code json_decode($text, true)}; a decoded value is a Jackson tree in which
 * an object and a list are both PHP arrays: an object key that is a canonical decimal integer ({@code "0"}, {@code
 * "-1"}) is PHP's integer key, so an object with the keys {@code "0"} to {@code "n-1"} in order is a list, and an empty
 * object is the same empty array as an empty list. The helpers answer PHP's {@code array_is_list}, {@code isset},
 * {@code empty} and {@code (string)} for such trees.
 */
public final class PhpArrays {

    /** PHP's {@code json_decode} depth argument; 511 nested containers decode, 512 do not. */
    public static final int JSON_DEPTH = PhpJson.DEPTH;

    static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private PhpArrays() {}

    /**
     * What {@code json_decode} gave: the value, or the message {@code json_last_error_msg} gives when the text is not
     * decodable ({@code "Syntax error"}, {@code "Maximum stack depth exceeded"}, {@code "Single unpaired UTF-16
     * surrogate in unicode escape"}, {@code "Control character error, possibly incorrectly encoded"}, {@code "State
     * mismatch (invalid or malformed JSON)"} for a closing bracket of the other kind). A decoded JSON {@code null} is a
     * present {@code NullNode}.
     */
    public record Decoded(Optional<JsonNode> value, Optional<String> error) {
        public Decoded {
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(error, "error");
        }
    }

    /**
     * {@code json_decode($text, true)}: objects keep their first key position and their last value for a repeated key,
     * integers that do not fit in 64 bits and numbers beyond the float range decode as floats ({@code 1e999} is
     * infinity), {@code -0} is the integer 0, top-level scalars and {@code null} decode, keys, strings and numbers of
     * any length decode, and a lone surrogate escape, a byte order mark or more than 511 nested containers are
     * undecodable. The shared PHP JSON library's {@link PhpJson#decode} reads the text.
     */
    public static Decoded decode(String text) {
        Objects.requireNonNull(text, "text");
        PhpJson.Decoded decoded = PhpJson.decode(text);
        return new Decoded(decoded.value(), decoded.error());
    }

    /** PHP's {@code array_is_list}: an array whose keys are 0 to n-1 in order; false for anything but an array. */
    public static boolean isList(JsonNode v) {
        Objects.requireNonNull(v, "v");
        return PhpJson.isList(v);
    }

    /** {@code isset($v[0]) || empty($v)}: how WordPress tells a preset list from presets keyed by origin. */
    public static boolean hasIndexZero(JsonNode v) {
        Objects.requireNonNull(v, "v");
        if (v.isTextual()) {
            return true;
        }
        if (isArray(v)) {
            return isSet(get(v, "0")) || v.isEmpty();
        }
        return isEmpty(v);
    }

    /** PHP's {@code empty()}: absent, {@code null}, {@code false}, 0, 0.0, {@code ""}, {@code "0"} or no elements. */
    public static boolean isEmpty(JsonNode v) {
        Objects.requireNonNull(v, "v");
        if (v.isMissingNode() || v.isNull()) {
            return true;
        }
        if (v.isBoolean()) {
            return !v.booleanValue();
        }
        if (v.isTextual()) {
            String s = v.textValue();
            return s.isEmpty() || s.equals("0");
        }
        if (v.isNumber()) {
            return v.isIntegralNumber() && fitsLong(v) ? v.longValue() == 0 : v.doubleValue() == 0.0;
        }
        if (isArray(v)) {
            return v.isEmpty();
        }
        return false;
    }

    /** PHP's {@code isset()}: present and not {@code null}. */
    public static boolean isSet(JsonNode v) {
        Objects.requireNonNull(v, "v");
        return !v.isMissingNode() && !v.isNull();
    }

    /**
     * PHP's {@code (string)} cast: strings unchanged, integers in decimal, floats with {@code precision} 14
     * ({@code 0.33333333333333}, {@code 1.0E+15}, {@code -0}), {@code true} as {@code "1"}, {@code false}, {@code null}
     * and an absent value as {@code ""}, an array as {@code "Array"}.
     */
    public static String toPhpString(JsonNode scalar) {
        Objects.requireNonNull(scalar, "scalar");
        if (scalar.isTextual()) {
            return scalar.textValue();
        }
        if (scalar.isNumber()) {
            return scalar.isIntegralNumber() && fitsLong(scalar)
                    ? PhpText.number(scalar.longValue())
                    : PhpText.number(scalar.doubleValue());
        }
        if (scalar.isBoolean()) {
            return scalar.booleanValue() ? "1" : "";
        }
        if (isArray(scalar)) {
            return "Array";
        }
        return "";
    }

    /**
     * The value as {@code json_encode} would shape it, for comparisons: every PHP list (an empty object included) is a
     * JSON list, every other array an object, integers are 64-bit and other numbers doubles. Returns a new tree.
     */
    public static JsonNode canonical(JsonNode v) {
        Objects.requireNonNull(v, "v");
        return Trees.transform(v, true);
    }

    // helpers shared by the package

    /** True for a PHP array: a JSON object or list. */
    static boolean isArray(JsonNode v) {
        return v.isObject() || v.isArray();
    }

    /** {@code $array[$key]} for a PHP array (absent for anything else or a missing key). */
    static JsonNode get(JsonNode array, String key) {
        if (array.isObject()) {
            JsonNode v = array.get(key);
            return v == null ? NODES.missingNode() : v;
        }
        if (array.isArray()) {
            int index = listIndex(key);
            return index >= 0 && index < array.size() ? array.get(index) : NODES.missingNode();
        }
        return NODES.missingNode();
    }

    /** A deep copy of any tree, without recursion. */
    static JsonNode copy(JsonNode v) {
        return Trees.transform(v, false);
    }

    /** The array as an object whose list positions are keys {@code "0"}, {@code "1"}, ... (a new object). */
    static ObjectNode asObject(JsonNode array) {
        ObjectNode out = NODES.objectNode();
        if (array.isObject()) {
            for (Iterator<Map.Entry<String, JsonNode>> it = array.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                out.set(e.getKey(), e.getValue());
            }
        } else if (array.isArray()) {
            for (int i = 0; i < array.size(); i++) {
                out.set(Integer.toString(i), array.get(i));
            }
        }
        return out;
    }

    /** The values of a PHP array in order (none for anything else). */
    static List<JsonNode> values(JsonNode array) {
        List<JsonNode> out = new ArrayList<>();
        if (isArray(array)) {
            array.elements().forEachRemaining(out::add);
        }
        return out;
    }

    /** True when PHP turns the key into an integer key: a canonical decimal integer within 64 bits. */
    static boolean isIntegerKey(String key) {
        int n = key.length();
        int start = n > 0 && key.charAt(0) == '-' ? 1 : 0;
        if (start == n || n - start > 19 || (key.charAt(start) == '0' && (n > start + 1 || start == 1))) {
            return false;
        }
        for (int i = start; i < n; i++) {
            if (key.charAt(i) < '0' || key.charAt(i) > '9') {
                return false;
            }
        }
        if (n - start < 19) {
            return true;
        }
        String limit = start == 1 ? "9223372036854775808" : "9223372036854775807";
        return key.substring(start).compareTo(limit) <= 0;
    }

    /** {@code wp_is_numeric_array}: an array whose keys are all integer keys (an empty array included). */
    static boolean isNumericArray(JsonNode v) {
        if (v.isArray()) {
            return true;
        }
        if (!v.isObject()) {
            return false;
        }
        for (Iterator<String> names = v.fieldNames(); names.hasNext(); ) {
            if (!isIntegerKey(names.next())) {
                return false;
            }
        }
        return true;
    }

    /**
     * {@code _wp_array_get($array, $path)}: the value at the path (a {@code null} value included), or absent when a
     * step is missing or not an array.
     */
    static JsonNode getPath(JsonNode array, String... path) {
        JsonNode node = array;
        for (String key : path) {
            if (!isArray(node)) {
                return NODES.missingNode();
            }
            node = get(node, key);
            if (node.isMissingNode()) {
                return node;
            }
        }
        return node;
    }

    /**
     * {@code _wp_array_set($array, $path, $value)}: sets the value at the path, replacing every step on the way that
     * is missing or not an array by an empty array; a key keeps its position.
     */
    static void setPath(ObjectNode array, JsonNode value, String... path) {
        ObjectNode node = array;
        for (int i = 0; i < path.length - 1; i++) {
            JsonNode child = node.get(path[i]);
            ObjectNode next =
                    child == null ? NODES.objectNode() : child.isObject() ? (ObjectNode) child : asObject(child);
            if (next != child) {
                node.set(path[i], next);
            }
            node = next;
        }
        node.set(path[path.length - 1], value);
    }

    /**
     * {@code array_replace_recursive($base, $replacement)} for two arrays: each key of the replacement replaces the
     * base's value, except that two arrays under one key are replaced the same way. Returns a new tree; lists come
     * back as objects keyed by position.
     */
    static ObjectNode replaceRecursive(JsonNode base, JsonNode replacement) {
        ObjectNode out = asObject(copy(base));
        Deque<ObjectNode[]> work = new ArrayDeque<>();
        work.push(new ObjectNode[] {out, asObject(replacement)});
        while (!work.isEmpty()) {
            ObjectNode[] pair = work.pop();
            for (Iterator<Map.Entry<String, JsonNode>> it = pair[1].fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                JsonNode old = pair[0].get(e.getKey());
                if (old != null && isArray(old) && isArray(e.getValue())) {
                    ObjectNode merged = asObject(old);
                    pair[0].set(e.getKey(), merged);
                    work.push(new ObjectNode[] {merged, asObject(e.getValue())});
                } else {
                    pair[0].set(e.getKey(), copy(e.getValue()));
                }
            }
        }
        return out;
    }

    /**
     * PHP's {@code ===}: the same type and value (an absent value is {@code null}; integers and floats differ; arrays
     * have the same keys in the same order with identical values), without recursion.
     */
    static boolean identical(JsonNode a, JsonNode b) {
        Deque<JsonNode[]> work = new ArrayDeque<>();
        work.push(new JsonNode[] {a, b});
        while (!work.isEmpty()) {
            JsonNode[] pair = work.pop();
            JsonNode x = pair[0];
            JsonNode y = pair[1];
            boolean xNull = x.isMissingNode() || x.isNull();
            boolean yNull = y.isMissingNode() || y.isNull();
            if (xNull || yNull) {
                if (xNull != yNull) {
                    return false;
                }
                continue;
            }
            if (isArray(x) || isArray(y)) {
                if (!isArray(x) || !isArray(y) || x.size() != y.size()) {
                    return false;
                }
                Iterator<Map.Entry<String, JsonNode>> xs = asObject(x).fields();
                Iterator<Map.Entry<String, JsonNode>> ys = asObject(y).fields();
                while (xs.hasNext()) {
                    Map.Entry<String, JsonNode> ex = xs.next();
                    Map.Entry<String, JsonNode> ey = ys.next();
                    if (!ex.getKey().equals(ey.getKey())) {
                        return false;
                    }
                    work.push(new JsonNode[] {ex.getValue(), ey.getValue()});
                }
                continue;
            }
            boolean xInt = x.isIntegralNumber() && fitsLong(x);
            boolean yInt = y.isIntegralNumber() && fitsLong(y);
            if (x.isNumber() && y.isNumber()) {
                if (xInt != yInt || (xInt ? x.longValue() != y.longValue() : x.doubleValue() != y.doubleValue())) {
                    return false;
                }
            } else if (x.isTextual() && y.isTextual()) {
                if (!x.textValue().equals(y.textValue())) {
                    return false;
                }
            } else if (x.isBoolean() && y.isBoolean()) {
                if (x.booleanValue() != y.booleanValue()) {
                    return false;
                }
            } else {
                return false;
            }
        }
        return true;
    }

    /** The position {@code key} names in a list: a canonical non-negative decimal integer, else -1. */
    private static int listIndex(String key) {
        int n = key.length();
        if (n == 0 || n > 9 || (n > 1 && key.charAt(0) == '0')) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < n; i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value;
    }

    private static boolean fitsLong(JsonNode number) {
        return number.canConvertToLong();
    }

    /** Copies and canonical forms of trees of any depth, built with an explicit stack. */
    private static final class Trees {

        private Trees() {}

        private record Frame(
                JsonNode source,
                JsonNode target,
                Iterator<Map.Entry<String, JsonNode>> fields,
                Iterator<JsonNode> items) {}

        static JsonNode transform(JsonNode root, boolean canonical) {
            JsonNode top = shell(root, canonical);
            if (top == null) {
                return leaf(root, canonical);
            }
            Deque<Frame> stack = new ArrayDeque<>();
            stack.push(frame(root, top));
            while (!stack.isEmpty()) {
                Frame f = stack.peek();
                String key = null;
                JsonNode child;
                if (f.fields() != null) {
                    if (!f.fields().hasNext()) {
                        stack.pop();
                        continue;
                    }
                    Map.Entry<String, JsonNode> e = f.fields().next();
                    key = e.getKey();
                    child = e.getValue();
                } else {
                    if (!f.items().hasNext()) {
                        stack.pop();
                        continue;
                    }
                    child = f.items().next();
                }
                JsonNode copy = shell(child, canonical);
                boolean container = copy != null;
                if (!container) {
                    copy = leaf(child, canonical);
                }
                if (f.target().isObject()) {
                    ((ObjectNode) f.target()).set(key, copy);
                } else {
                    ((ArrayNode) f.target()).add(copy);
                }
                if (container) {
                    stack.push(frame(child, copy));
                }
            }
            return top;
        }

        private static Frame frame(JsonNode source, JsonNode target) {
            return source.isObject()
                    ? new Frame(source, target, source.fields(), null)
                    : new Frame(source, target, null, source.elements());
        }

        /** An empty container for a container, else null. */
        private static JsonNode shell(JsonNode v, boolean canonical) {
            if (v.isObject()) {
                return canonical && isList(v) ? NODES.arrayNode() : NODES.objectNode();
            }
            if (v.isArray()) {
                return NODES.arrayNode();
            }
            return null;
        }

        private static JsonNode leaf(JsonNode v, boolean canonical) {
            if (!canonical || !v.isNumber()) {
                return v.deepCopy();
            }
            return v.isIntegralNumber() && v.canConvertToLong()
                    ? NODES.numberNode(v.longValue())
                    : NODES.numberNode(v.doubleValue());
        }
    }
}
