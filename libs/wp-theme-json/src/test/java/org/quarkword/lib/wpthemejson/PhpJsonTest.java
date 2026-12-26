package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.lib.wpthemejson.PhpJson.Flag;

/**
 * PHP's {@code json_encode} under every set of the three flags WordPress passes, the default flags included: the
 * expected texts are php 8.4's for {@code json_decode(<the same JSON>, true)}, and the parity test asks WordPress's
 * php for each value under each flag set.
 */
class PhpJsonTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The values given as JSON text, by name. */
    static final Map<String, String> VALUES = new LinkedHashMap<>();

    /** The floats JSON cannot write, by name. */
    static final Map<String, Double> FLOATS = new LinkedHashMap<>();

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
        FLOATS.put("nan", Double.NaN);
        FLOATS.put("infinity", Double.POSITIVE_INFINITY);
        FLOATS.put("negative-infinity", Double.NEGATIVE_INFINITY);
    }

    /** Every set of the three flags, the empty (default) set first. */
    static List<Set<Flag>> flagSets() {
        List<Set<Flag>> out = new ArrayList<>();
        for (int mask = 0; mask < 8; mask++) {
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
    private static JsonNode decoded(String text) {
        if (text.startsWith("[[")) {
            JsonNode node = NODES.arrayNode();
            for (int i = 1; i < text.length() / 2; i++) {
                node = NODES.arrayNode().add(node);
            }
            return node;
        }
        return PhpArrays.decode(text).value().orElseThrow();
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
        expected.put(EnumSet.allOf(Flag.class), List.of("\"a/b\"", "\"\\u003C\\u0026\\u003E\""));
        expected.forEach((flags, texts) -> {
            assertThat(encoded("\"a/b\"", flags)).as(flags.toString()).contains(texts.get(0));
            assertThat(encoded("\"<&>\"", flags)).as(flags.toString()).contains(texts.get(1));
        });
        assertThat(encoded(VALUES.get("arrays"), EnumSet.allOf(Flag.class)))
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

    @Test
    void nullArgumentsThrow() {
        assertThatThrownBy(() -> PhpJson.encode(null, Set.of())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> PhpJson.encode(NODES.nullNode(), null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> PhpJson.encode(NODES.pojoNode(new Object()), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Every value under every flag set, against WordPress's php. */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void everyFlagSetMatchesWordPress() throws Exception {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        Map<String, JsonNode> values = new LinkedHashMap<>();
        Map<String, Set<Flag>> caseFlags = new LinkedHashMap<>();
        for (Set<Flag> flags : flagSets()) {
            String tag = flags.isEmpty() ? "default" : flags.toString();
            for (Map.Entry<String, String> e : VALUES.entrySet()) {
                String id = e.getKey() + " " + tag;
                JsonNode value = decoded(e.getValue());
                ObjectNode in = NODES.objectNode();
                in.set("value", value);
                in.set("flags", flagNames(flags));
                cases.add(new ParityCases.ParityCase(id, "json_encode", in, ThemeJsonParityTest.EMPTY));
                values.put(id, value);
                caseFlags.put(id, flags);
            }
            for (Map.Entry<String, Double> e : FLOATS.entrySet()) {
                String id = e.getKey() + " " + tag;
                ObjectNode in = NODES.objectNode();
                in.putArray("typed").add("f").add(String.format("%016x", Double.doubleToRawLongBits(e.getValue())));
                in.set("flags", flagNames(flags));
                cases.add(new ParityCases.ParityCase(id, "json_encode", in, ThemeJsonParityTest.EMPTY));
                values.put(id, NODES.numberNode(e.getValue()));
                caseFlags.put(id, flags);
            }
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        assertThat(answers).hasSize(128);
        for (ParityCases.ParityCase c : cases) {
            JsonNode wordpress = answers.get(c.id()).value().path("json");
            Optional<String> ours = PhpJson.encode(values.get(c.id()), caseFlags.get(c.id()));
            if (wordpress.isBoolean()) {
                assertThat(wordpress.booleanValue()).as(c.id()).isFalse();
                assertThat(ours).as(c.id()).isEmpty();
            } else {
                assertThat(ours).as(c.id()).contains(wordpress.textValue());
            }
        }
    }

    private static JsonNode flagNames(Set<Flag> flags) {
        var names = NODES.arrayNode();
        flags.forEach(flag -> names.add(flag.name()));
        return names;
    }
}
