package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code WP_Theme_JSON::get_data}, the view the editor and REST read: each preset list becomes one list of the theme
 * then the custom presets keyed by slug (default and other origins dropped; a later slug replaces an earlier one in
 * place; {@code slug} first, other keys after it), a setting node where all appearance tools are set gets
 * {@code appearanceTools: true} and loses those that are {@code true}, and every array is sorted by key as PHP's
 * {@code ksort} sorts.
 */
final class ThemeData {

    private ThemeData() {}

    private static final String UNSET = "unset prop";

    /** The data view of a document's data, as a new tree. */
    static JsonNode of(JsonNode data) {
        ObjectNode output = PhpArrays.asObject(PhpArrays.copy(data));
        List<String[]> nodes = Merge.settingNodes(output);
        for (String[] node : nodes) {
            for (Merge.Preset preset : Merge.PRESETS) {
                String[] path = Merge.path(node, preset.path());
                JsonNode presets = PhpArrays.getPath(output, path);
                if (presets.isMissingNode() || presets.isNull()) {
                    continue;
                }
                PhpArrays.setPath(output, flatten(presets), path);
            }
        }
        for (String[] node : nodes) {
            appearanceTools(output, node);
        }
        sortKeys(output);
        return Merge.listify(output);
    }

    /** The theme then the custom presets, keyed by slug, as one list. */
    private static ArrayNode flatten(JsonNode presets) {
        Map<String, JsonNode> bySlug = new LinkedHashMap<>();
        for (String origin : new String[] {"theme", "custom"}) {
            JsonNode list = PhpArrays.get(presets, origin);
            if (!PhpArrays.isSet(list)) {
                continue;
            }
            for (JsonNode item : PhpArrays.values(list)) {
                // WordPress stops on a string preset, a preset that is a number or true, and an array slug: each is
                // read as absent
                if (item.isTextual() || item.isNumber() || (item.isBoolean() && item.booleanValue())) {
                    continue;
                }
                String key = arrayKey(PhpArrays.get(item, "slug"));
                if (key == null) {
                    continue;
                }
                JsonNode value = item;
                if (PhpArrays.isArray(item)) {
                    ObjectNode withoutSlug = PhpArrays.asObject(item);
                    withoutSlug.remove("slug");
                    value = withoutSlug;
                }
                bySlug.put(key, value);
            }
        }
        ArrayNode flat = PhpArrays.NODES.arrayNode();
        bySlug.forEach((slug, value) -> {
            // a null or false preset left as the last one of its slug: WordPress stops; it is read as absent
            if (!PhpArrays.isArray(value)) {
                return;
            }
            ObjectNode item = PhpArrays.NODES.objectNode().put("slug", slug);
            int next = 0;
            for (Map.Entry<String, JsonNode> e : PhpArrays.asObject(value).properties()) {
                item.set(PhpArrays.isIntegerKey(e.getKey()) ? Integer.toString(next++) : e.getKey(), e.getValue());
            }
            flat.add(item);
        });
        return flat;
    }

    /**
     * The PHP array key a slug value makes, as text ({@code null} for an array slug, where WordPress stops): a missing
     * or null slug is {@code ""}, booleans {@code 1}/{@code 0}, floats are truncated (out of range: modulo 2^64, not
     * finite: 0), strings stay strings.
     */
    static String arrayKey(JsonNode slug) {
        if (slug.isMissingNode() || slug.isNull()) {
            return "";
        }
        if (slug.isTextual()) {
            return slug.textValue();
        }
        if (slug.isBoolean()) {
            return slug.booleanValue() ? "1" : "0";
        }
        if (slug.isIntegralNumber() && slug.canConvertToLong()) {
            return Long.toString(slug.longValue());
        }
        if (slug.isNumber()) {
            return Long.toString(floatToKey(slug.doubleValue()));
        }
        return null;
    }

    /** A float as an integer array key: truncated, out of range taken modulo 2^64, not finite 0. */
    static long floatToKey(double d) {
        if (!Double.isFinite(d)) {
            return 0;
        }
        if (d >= -0x1p63 && d < 0x1p63) {
            return (long) d;
        }
        double twoTo64 = 0x1p64;
        double mod = d % twoTo64;
        if (mod < 0) {
            mod += twoTo64;
        }
        // mod is a whole number in [0, 2^64): the low 64 bits as a signed integer
        return mod >= 0x1p63 ? (long) (mod - twoTo64) : (long) mod;
    }

    /**
     * When every appearance tool is set at the node (any value but the text {@code unset prop}), the node gets
     * {@code appearanceTools: true} and each tool that is {@code true} is removed, with its group when that empties.
     */
    private static void appearanceTools(ObjectNode output, String[] node) {
        for (String[] tool : Sanitizer.APPEARANCE_TOOLS) {
            if (unset(PhpArrays.getPath(output, Merge.path(node, tool)))) {
                return;
            }
        }
        PhpArrays.setPath(output, PhpArrays.NODES.booleanNode(true), Merge.path(node, "appearanceTools"));
        boolean root = node.length == 1 && node[0].equals("settings");
        boolean block = node.length == 3 && node[0].equals("settings") && node[1].equals("blocks");
        if (!root && !block) {
            return;
        }
        for (String[] tool : Sanitizer.APPEARANCE_TOOLS) {
            JsonNode value = PhpArrays.getPath(output, Merge.path(node, tool));
            if (!value.isBoolean() || !value.booleanValue()) {
                continue;
            }
            JsonNode group = PhpArrays.getPath(output, Merge.path(node, tool[0]));
            JsonNode owner = PhpArrays.getPath(output, node);
            if (group.isObject() && owner.isObject()) {
                ((ObjectNode) group).remove(tool[1]);
                if (group.isEmpty()) {
                    ((ObjectNode) owner).remove(tool[0]);
                }
            }
        }
    }

    private static boolean unset(JsonNode value) {
        return value.isMissingNode() || (value.isTextual() && value.textValue().equals(UNSET));
    }

    /** {@code wp_recursive_ksort}: every object of the tree sorted by key as {@code ksort} sorts, without recursion. */
    static void sortKeys(ObjectNode root) {
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(root);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isObject() && !sorted(node)) {
                ObjectNode object = (ObjectNode) node;
                List<Map.Entry<String, JsonNode>> entries = new ArrayList<>(object.properties());
                sort(entries);
                object.removeAll();
                for (Map.Entry<String, JsonNode> e : entries) {
                    object.set(e.getKey(), e.getValue());
                }
            }
            node.elements().forEachRemaining(child -> {
                if (child.isContainerNode()) {
                    work.push(child);
                }
            });
        }
    }

    /** True when no key is ordered after the next one. */
    private static boolean sorted(JsonNode object) {
        String previous = null;
        for (java.util.Iterator<String> names = object.fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (previous != null && PhpKeys.compare(previous, name) > 0) {
                return false;
            }
            previous = name;
        }
        return true;
    }

    /**
     * A stable sort by PHP key order (equal keys keep their order, as PHP's sort does since 8.0): insertion for short
     * arrays, merging for long ones; neither ever fails on keys PHP does not order consistently.
     */
    private static void sort(List<Map.Entry<String, JsonNode>> entries) {
        int n = entries.size();
        if (n <= 16) {
            for (int i = 1; i < n; i++) {
                Map.Entry<String, JsonNode> e = entries.get(i);
                int j = i;
                while (j > 0 && PhpKeys.compare(entries.get(j - 1).getKey(), e.getKey()) > 0) {
                    entries.set(j, entries.get(j - 1));
                    j--;
                }
                entries.set(j, e);
            }
            return;
        }
        List<Map.Entry<String, JsonNode>> buffer = new ArrayList<>(entries);
        for (int width = 1; width < n; width *= 2) {
            for (int lo = 0; lo < n - width; lo += 2 * width) {
                int mid = lo + width;
                int hi = Math.min(lo + 2 * width, n);
                int i = lo;
                int j = mid;
                int k = lo;
                while (i < mid && j < hi) {
                    buffer.set(
                            k++,
                            PhpKeys.compare(
                                                    entries.get(i).getKey(),
                                                    entries.get(j).getKey())
                                            <= 0
                                    ? entries.get(i++)
                                    : entries.get(j++));
                }
                while (i < mid) {
                    buffer.set(k++, entries.get(i++));
                }
                while (j < hi) {
                    buffer.set(k++, entries.get(j++));
                }
                for (int m = lo; m < hi; m++) {
                    entries.set(m, buffer.get(m));
                }
            }
        }
    }

    /** PHP 8's order of array keys: integers, and strings compared as numbers when both are numeric. */
    static final class PhpKeys {

        private PhpKeys() {}

        /** A numeric string's value: an integer, or a float with the sign of an integer that overflowed. */
        private record Numeric(boolean integer, long whole, double value, int overflow) {}

        static int compare(String a, String b) {
            boolean intA = PhpArrays.isIntegerKey(a);
            boolean intB = PhpArrays.isIntegerKey(b);
            if (intA && intB) {
                return Long.compare(Long.parseLong(a), Long.parseLong(b));
            }
            if (intA) {
                return integerToString(Long.parseLong(a), b);
            }
            if (intB) {
                return -integerToString(Long.parseLong(b), a);
            }
            return strings(a, b);
        }

        private static int integerToString(long value, String text) {
            Numeric n = numeric(text);
            if (n == null) {
                return bytes(Long.toString(value), text);
            }
            if (n.integer()) {
                return Long.compare(value, n.whole());
            }
            double whole = value;
            return whole == n.value() ? 0 : whole < n.value() ? -1 : 1;
        }

        /** {@code zendi_smart_strcmp}. */
        private static int strings(String a, String b) {
            Numeric x = numeric(a);
            Numeric y = x == null ? null : numeric(b);
            if (x == null || y == null) {
                return bytes(a, b);
            }
            if (x.integer() && y.integer()) {
                return Long.compare(x.whole(), y.whole());
            }
            double dx = x.value();
            double dy = y.value();
            if (x.integer()) {
                if (y.overflow() != 0) {
                    return -y.overflow();
                }
                dx = x.whole();
            } else if (y.integer()) {
                if (x.overflow() != 0) {
                    return x.overflow();
                }
                dy = y.whole();
            } else if (dx == dy && !Double.isFinite(dx)) {
                return bytes(a, b);
            }
            double difference = dx - dy;
            return difference > 0 ? 1 : difference < 0 ? -1 : 0;
        }

        /** {@code is_numeric_string}: null when not numeric. */
        private static Numeric numeric(String text) {
            double value = ThemeJsonSchema.numericString(text);
            if (Double.isNaN(value)) {
                return null;
            }
            String body = text.strip();
            int start = body.startsWith("-") || body.startsWith("+") ? 1 : 0;
            boolean digitsOnly = start < body.length();
            for (int i = start; i < body.length() && digitsOnly; i++) {
                digitsOnly = body.charAt(i) >= '0' && body.charAt(i) <= '9';
            }
            if (!digitsOnly) {
                return new Numeric(false, 0, value, 0);
            }
            try {
                return new Numeric(true, Long.parseLong(body), value, 0);
            } catch (NumberFormatException e) {
                return new Numeric(false, 0, value, body.startsWith("-") ? -1 : 1);
            }
        }

        /** {@code zend_binary_strcmp} of the UTF-8 bytes: code points in order, then the length. */
        private static int bytes(String a, String b) {
            int i = 0;
            int j = 0;
            while (i < a.length() && j < b.length()) {
                int x = a.codePointAt(i);
                int y = b.codePointAt(j);
                if (x != y) {
                    return x < y ? -1 : 1;
                }
                i += Character.charCount(x);
                j += Character.charCount(y);
            }
            boolean aLeft = i < a.length();
            boolean bLeft = j < b.length();
            return aLeft == bLeft ? 0 : aLeft ? 1 : -1;
        }
    }
}
