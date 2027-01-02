package org.quarkword.lib.phpjson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.phpjson.PhpJson.Flag;

/**
 * PHP's {@code json_encode} under every set of the seven flags WordPress passes, the default flags included: the
 * expected texts are php 8.4's for {@code json_decode(<the same JSON>, true)} (and for WordPress's three flag sets, the
 * bytes WordPress 7.1.3 prints), and {@link PhpJsonParityTest} asks php for each value under each flag set.
 */
class PhpJsonTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The values given as JSON text, by name. */
    static final Map<String, String> VALUES = new LinkedHashMap<>();

    /** The floats JSON cannot write, by name. */
    static final Map<String, Double> FLOATS = new LinkedHashMap<>();

    /**
     * The values holding PHP objects without public properties, given as JSON text in which the string {@link
     * #EMPTY_OBJECT_MARK} stands for one ({@link PhpJson#emptyObject()} here, {@code new stdClass()} in php).
     */
    static final Map<String, String> OBJECTS = new LinkedHashMap<>();

    /** The string standing for an empty PHP object in {@link #OBJECTS}. */
    static final String EMPTY_OBJECT_MARK = "qw:empty-object";

    /** The string of a context attribute: tags, a comment opener, quotes, an ampersand, a slash, U+2028. */
    static final String CONTEXT_STRING = "</script><!-- 'q' \"d\" & \u00e9 / \u2028";

    /** The string of a state printed as module data: a script, a comment opener, quotes, line terminators, astral. */
    static final String MODULE_DATA_STRING =
            "</script><script>alert(1)</script> <!-- & ' \" \u00e9 / \u2028\u2029 \ud83d\ude00";

    static {
        VALUES.put("float", "1.5");
        VALUES.put("negative-zero", "-0.0");
        VALUES.put("large", "1e25");
        VALUES.put("slash", "\"a/b\"");
        VALUES.put("tags", "\"<&>\"");
        VALUES.put("e-acute", "\"\u00e9\"");
        VALUES.put("astral", "\"\ud83d\ude00\"");
        VALUES.put("controls", "\"\\u0001\\u001f\u007f\\b\\f\\n\\r\\t\\\"\\\\\"");
        VALUES.put(
                "arrays",
                "{\"a\":{},\"b\":[],\"c\":{\"0\":1,\"1\":2},\"d\":{\"1\":1},\"e\":null,\"f\":false,"
                        + "\"k/<\":\">&\"}");
        VALUES.put("int64", "9223372036854775807");
        VALUES.put("beyond-int64", "9223372036854775808");
        VALUES.put("depth-512", "[".repeat(512) + "]".repeat(512));
        VALUES.put("depth-513", "[".repeat(513) + "]".repeat(513));
        VALUES.put("quotes", "{\"k'\\\"\":\"'\\\"\"}");
        VALUES.put("line-terminators", "\"a\u2028b\u2029c\"");
        VALUES.put("context", "{\"s\":" + NODES.textNode(CONTEXT_STRING) + ",\"n\":1.0,\"l\":[1,2]}");
        VALUES.put("module-data", NODES.textNode(MODULE_DATA_STRING).toString());
        String mark = "\"" + EMPTY_OBJECT_MARK + "\"";
        OBJECTS.put("empty-object", "{\"d\":" + mark + ",\"e\":{}}");
        OBJECTS.put("empty-objects-list", "[" + mark + "," + mark + "]");
        OBJECTS.put("empty-object-depth-512", "[".repeat(511) + mark + "]".repeat(511));
        OBJECTS.put("empty-object-depth-513", "[".repeat(512) + mark + "]".repeat(512));
        FLOATS.put("nan", Double.NaN);
        FLOATS.put("infinity", Double.POSITIVE_INFINITY);
        FLOATS.put("negative-infinity", Double.NEGATIVE_INFINITY);
    }

    /** Every set of the seven flags (128), the empty (default) set first. */
    static List<Set<Flag>> flagSets() {
        List<Set<Flag>> out = new ArrayList<>();
        for (int mask = 0; mask < 1 << Flag.values().length; mask++) {
            Set<Flag> set = EnumSet.noneOf(Flag.class);
            for (Flag flag : Flag.values()) {
                if ((mask & (1 << flag.ordinal())) != 0) {
                    set.add(flag);
                }
            }
            out.add(set);
        }
        return out;
    }

    /**
     * The value {@code json_decode($text, true)} gives with a depth that admits the nested lists: the library's
     * decoder keeps PHP's default depth (511 nested containers), so the lists nested 512 and 513 deep are built here,
     * as the session's php decodes them with a larger depth.
     */
    static JsonNode decoded(String text) {
        if (text.startsWith("[[")) {
            JsonNode node = NODES.arrayNode();
            for (int i = 1; i < text.length() / 2; i++) {
                node = NODES.arrayNode().add(node);
            }
            return node;
        }
        return PhpJson.decode(text).value().orElseThrow();
    }

    /**
     * A value of {@link #OBJECTS}: the JSON text built as {@link #decoded} does, each {@link #EMPTY_OBJECT_MARK}
     * string replaced by {@link PhpJson#emptyObject()}.
     */
    static JsonNode withEmptyObjects(String text) {
        return withObjects(text, PhpJson.emptyObject());
    }

    /** A value of {@link #OBJECTS} with each {@link #EMPTY_OBJECT_MARK} string replaced by {@code object}. */
    static JsonNode withObjects(String text, JsonNode object) {
        if (text.startsWith("[[")) {
            JsonNode node = object;
            int depth = text.indexOf('"');
            for (int i = 0; i < depth; i++) {
                node = NODES.arrayNode().add(node);
            }
            return node;
        }
        JsonNode root = PhpJson.decode(text).value().orElseThrow();
        if (EMPTY_OBJECT_MARK.equals(root.textValue())) {
            return object;
        }
        List<JsonNode> open = new ArrayList<>(List.of(root));
        while (!open.isEmpty()) {
            JsonNode node = open.removeLast();
            if (node instanceof ArrayNode array) {
                for (int i = 0; i < array.size(); i++) {
                    if (EMPTY_OBJECT_MARK.equals(array.get(i).textValue())) {
                        array.set(i, object);
                    } else {
                        open.add(array.get(i));
                    }
                }
            } else if (node instanceof ObjectNode o) {
                for (Map.Entry<String, JsonNode> e : o.properties()) {
                    if (EMPTY_OBJECT_MARK.equals(e.getValue().textValue())) {
                        e.setValue(object);
                    } else {
                        open.add(e.getValue());
                    }
                }
            }
        }
        return root;
    }

    private static Optional<String> encoded(String json, Set<Flag> flags) {
        return PhpJson.encode(decoded(json), flags);
    }

    private static Optional<String> encoded(String json) {
        return encoded(json, EnumSet.noneOf(Flag.class));
    }

    @Test
    void defaultFlagsEscapeTheSlashAndLeaveTagsAndAmpersands() {
        assertThat(encoded("\"a/b\"")).contains("\"a\\/b\"");
        assertThat(encoded("\"<&>\"")).contains("\"<&>\"");
        assertThat(encoded(VALUES.get("e-acute"))).contains("\"\\u00e9\"");
        assertThat(encoded(VALUES.get("astral"))).contains("\"\\ud83d\\ude00\"");
        assertThat(encoded(VALUES.get("controls"))).contains("\"\\u0001\\u001f\u007f\\b\\f\\n\\r\\t\\\"\\\\\"");
        assertThat(encoded(VALUES.get("arrays")))
                .contains("{\"a\":[],\"b\":[],\"c\":[1,2],\"d\":{\"1\":1},\"e\":null,\"f\":false,\"k\\/<\":\">&\"}");
    }

    @Test
    void numbersAsPhpPrintsThem() {
        for (Set<Flag> flags : flagSets()) {
            assertThat(encoded("1.5", flags)).as(flags.toString()).contains("1.5");
            assertThat(encoded("-0.0", flags)).as(flags.toString()).contains("-0");
            assertThat(encoded("1e25", flags)).as(flags.toString()).contains("1.0e+25");
            assertThat(encoded("9223372036854775807", flags))
                    .as(flags.toString())
                    .contains("9223372036854775807");
            assertThat(encoded("9223372036854775808", flags))
                    .as(flags.toString())
                    .contains("9.223372036854776e+18");
        }
    }

    @Test
    void eachFlagAsPhpWritesIt() {
        Map<Set<Flag>, List<String>> expected = new LinkedHashMap<>();
        expected.put(EnumSet.noneOf(Flag.class), List.of("\"a\\/b\"", "\"<&>\""));
        expected.put(EnumSet.of(Flag.UNESCAPED_SLASHES), List.of("\"a/b\"", "\"<&>\""));
        expected.put(EnumSet.of(Flag.HEX_TAG), List.of("\"a\\/b\"", "\"\\u003C&\\u003E\""));
        expected.put(EnumSet.of(Flag.HEX_AMP), List.of("\"a\\/b\"", "\"<\\u0026>\""));
        expected.put(EnumSet.of(Flag.UNESCAPED_SLASHES, Flag.HEX_TAG), List.of("\"a/b\"", "\"\\u003C&\\u003E\""));
        expected.put(EnumSet.of(Flag.UNESCAPED_SLASHES, Flag.HEX_AMP), List.of("\"a/b\"", "\"<\\u0026>\""));
        expected.put(EnumSet.of(Flag.HEX_TAG, Flag.HEX_AMP), List.of("\"a\\/b\"", "\"\\u003C\\u0026\\u003E\""));
        expected.put(
                EnumSet.of(Flag.UNESCAPED_SLASHES, Flag.HEX_TAG, Flag.HEX_AMP),
                List.of("\"a/b\"", "\"\\u003C\\u0026\\u003E\""));
        expected.forEach((flags, texts) -> {
            assertThat(encoded("\"a/b\"", flags)).as(flags.toString()).contains(texts.get(0));
            assertThat(encoded("\"<&>\"", flags)).as(flags.toString()).contains(texts.get(1));
        });
        assertThat(encoded(VALUES.get("arrays"), EnumSet.of(Flag.UNESCAPED_SLASHES, Flag.HEX_TAG, Flag.HEX_AMP)))
                .contains("{\"a\":[],\"b\":[],\"c\":[1,2],\"d\":{\"1\":1},\"e\":null,\"f\":false,"
                        + "\"k/\\u003C\":\"\\u003E\\u0026\"}");
    }

    @Test
    void failsWherePhpFails() {
        for (Set<Flag> flags : flagSets()) {
            assertThat(encoded(VALUES.get("depth-512"), flags))
                    .as(flags.toString())
                    .contains("[".repeat(512) + "]".repeat(512));
            assertThat(encoded(VALUES.get("depth-513"), flags))
                    .as(flags.toString())
                    .isEmpty();
            for (double d : FLOATS.values()) {
                assertThat(PhpJson.encode(NODES.numberNode(d), flags))
                        .as(d + " " + flags)
                        .isEmpty();
                assertThat(PhpJson.encode(NODES.arrayNode().add(1).add(d), flags))
                        .as("[1," + d + "] " + flags)
                        .isEmpty();
            }
        }
    }

    /** A PHP string is bytes and cannot hold a lone surrogate; a Java string can, and it is written as its escape. */
    @Test
    void aLoneSurrogateIsWrittenAsItsEscape() {
        for (Set<Flag> flags : flagSets()) {
            assertThat(PhpJson.encode(NODES.textNode("a\ud800b"), flags))
                    .as(flags.toString())
                    .contains("\"a\\ud800b\"");
        }
    }

    /** {@code data-wp-context}'s flags: every character that could end the attribute or start markup as an escape. */
    @Test
    void ia40ContextFlags() {
        Set<Flag> context = EnumSet.of(Flag.HEX_TAG, Flag.HEX_APOS, Flag.HEX_QUOT, Flag.HEX_AMP);
        assertThat(encoded(VALUES.get("context"), context))
                .contains("{\"s\":\"\\u003C\\/script\\u003E\\u003C!-- \\u0027q\\u0027 \\u0022d\\u0022 \\u0026"
                        + " \\u00e9 \\/ \\u2028\",\"n\":1,\"l\":[1,2]}");
        assertThat(PhpJson.encode(
                        withEmptyObjects("{\"k'\\\"<&>/\":\"\ud83d\ude00 \u2029 \u007f \\t\",\"f\":\""
                                + EMPTY_OBJECT_MARK + "\",\"e\":{}}"),
                        context))
                .contains("{\"k\\u0027\\u0022\\u003C\\u0026\\u003E\\/\":\"\\ud83d\\ude00 \\u2029 \u007f \\t\","
                        + "\"f\":{},\"e\":[]}");
    }

    /** The module data's flags: only {@code <} and {@code >} escaped beyond JSON's own, line terminators raw. */
    @Test
    void ia45ModuleDataFlags() {
        Set<Flag> moduleData = EnumSet.of(
                Flag.HEX_TAG, Flag.UNESCAPED_SLASHES, Flag.UNESCAPED_UNICODE, Flag.UNESCAPED_LINE_TERMINATORS);
        JsonNode state = withEmptyObjects("{\"s\":" + NODES.textNode(MODULE_DATA_STRING)
                + ",\"n\":1.0,\"list\":[\"a\"],\"obj\":{},\"d\":\"" + EMPTY_OBJECT_MARK + "\"}");
        assertThat(PhpJson.encode(state, moduleData))
                .contains("{\"s\":\"\\u003C/script\\u003E\\u003Cscript\\u003Ealert(1)\\u003C/script\\u003E \\u003C!--"
                        + " & ' \\\" \u00e9 / \u2028\u2029 \ud83d\ude00\",\"n\":1,\"list\":[\"a\"],\"obj\":[],"
                        + "\"d\":{}}");
    }

    /** The import map's flags: slashes raw, characters outside ASCII and line terminators escaped. */
    @Test
    void ia48ImportMapFlags() {
        ObjectNode imports = NODES.objectNode();
        imports.putObject("imports")
                .put("qw/dep-\u00e9<&>'\"\u2028\u2029\ud83d\ude00", "http://example.org/dep.js?ver=7.1.3");
        assertThat(PhpJson.encode(imports, EnumSet.of(Flag.HEX_TAG, Flag.UNESCAPED_SLASHES)))
                .contains("{\"imports\":{\"qw/dep-\\u00e9\\u003C&\\u003E'\\\"\\u2028\\u2029\\ud83d\\ude00\":"
                        + "\"http://example.org/dep.js?ver=7.1.3\"}}");
    }

    /** A key with quotes, and characters outside ASCII, line terminators, DEL, quotes, tags and a slash. */
    private static final String TERMINATORS_VALUE =
            "{\"k'\\\"\":\"\u00e9 \u2028\u2029 \ud83d\ude00 \u007f '\\\" <&> /\"}";

    @Test
    void unicodeWithoutLineTerminatorsEscapesThem() {
        assertThat(encoded(TERMINATORS_VALUE, EnumSet.of(Flag.UNESCAPED_UNICODE)))
                .contains("{\"k'\\\"\":\"\u00e9 \\u2028\\u2029 \ud83d\ude00 \u007f '\\\" <&> \\/\"}");
        assertThat(encoded(TERMINATORS_VALUE, EnumSet.of(Flag.UNESCAPED_LINE_TERMINATORS)))
                .contains("{\"k'\\\"\":\"\\u00e9 \\u2028\\u2029 \\ud83d\\ude00 \u007f '\\\" <&> \\/\"}");
        assertThat(encoded(TERMINATORS_VALUE, EnumSet.of(Flag.UNESCAPED_UNICODE, Flag.UNESCAPED_LINE_TERMINATORS)))
                .contains("{\"k'\\\"\":\"\u00e9 \u2028\u2029 \ud83d\ude00 \u007f '\\\" <&> \\/\"}");
    }

    @Test
    void apostropheAndQuoteFlagsAsPhpWritesThem() {
        assertThat(encoded(TERMINATORS_VALUE, EnumSet.of(Flag.HEX_APOS)))
                .contains("{\"k\\u0027\\\"\":\"\\u00e9 \\u2028\\u2029 \\ud83d\\ude00 \u007f \\u0027\\\" <&> \\/\"}");
        assertThat(encoded(TERMINATORS_VALUE, EnumSet.of(Flag.HEX_QUOT)))
                .contains("{\"k'\\u0022\":\"\\u00e9 \\u2028\\u2029 \\ud83d\\ude00 \u007f '\\u0022 <&> \\/\"}");
        assertThat(encoded(TERMINATORS_VALUE, EnumSet.of(Flag.HEX_APOS, Flag.HEX_QUOT, Flag.HEX_TAG, Flag.HEX_AMP)))
                .contains("{\"k\\u0027\\u0022\":\"\\u00e9 \\u2028\\u2029 \\ud83d\\ude00 \u007f \\u0027\\u0022"
                        + " \\u003C\\u0026\\u003E \\/\"}");
    }

    /** A Java string can hold a lone surrogate, a PHP string cannot: it stays an escape even with raw Unicode. */
    @Test
    void unescapedUnicodeWritesPairsRawAndLoneSurrogatesAsEscapes() {
        Set<Flag> raw = EnumSet.of(Flag.UNESCAPED_UNICODE, Flag.UNESCAPED_LINE_TERMINATORS);
        assertThat(PhpJson.encode(NODES.textNode("\ud83d\ude00|\ud83d|\ude00|\ude00\ud83d|\ud83d"), raw))
                .contains("\"\ud83d\ude00|\\ud83d|\\ude00|\\ude00\\ud83d|\\ud83d\"");
    }

    /** What {@code json_encode} writes for a closure or an object without public properties. */
    @Test
    void emptyObjectPrintsBraces() {
        assertThat(PhpJson.encode(withEmptyObjects(OBJECTS.get("empty-object")), Set.of()))
                .contains("{\"d\":{},\"e\":[]}");
        assertThat(PhpJson.encode(withEmptyObjects(OBJECTS.get("empty-objects-list")), Set.of()))
                .contains("[{},{}]");
        assertThat(PhpJson.encode(PhpJson.emptyObject(), Set.of())).contains("{}");
        assertThat(PhpJson.encode(withEmptyObjects(OBJECTS.get("empty-object-depth-512")), Set.of()))
                .contains("[".repeat(511) + "{}" + "]".repeat(511));
        assertThat(PhpJson.encode(withEmptyObjects(OBJECTS.get("empty-object-depth-513")), Set.of()))
                .isEmpty();
        assertThat(PhpJson.isEmptyObject(PhpJson.emptyObject())).isTrue();
        assertThat(PhpJson.isEmptyObject(NODES.objectNode())).isFalse();
        assertThat(PhpJson.isEmptyObject(NODES.pojoNode(new Object()))).isFalse();
        assertThat(PhpJson.isList(PhpJson.emptyObject())).isFalse();
        assertThat(withEmptyObjects(OBJECTS.get("empty-object")).toString()).isEqualTo("{\"d\":{},\"e\":{}}");
    }

    @Test
    void otherPojoNodesThrow() {
        for (JsonNode node : List.<JsonNode>of(
                NODES.pojoNode(new Object()),
                NODES.pojoNode(null),
                NODES.binaryNode(new byte[] {1}),
                NODES.arrayNode().add(NODES.pojoNode("x")))) {
            assertThatThrownBy(() -> PhpJson.encode(node, Set.of()))
                    .as(node.getNodeType() + " " + node.size())
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> PhpJson.isEmptyObject(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void nullArgumentsThrow() {
        assertThatThrownBy(() -> PhpJson.encode(null, Set.of())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> PhpJson.encode(NODES.nullNode(), null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> PhpJson.encode(NODES.pojoNode(new Object()), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
