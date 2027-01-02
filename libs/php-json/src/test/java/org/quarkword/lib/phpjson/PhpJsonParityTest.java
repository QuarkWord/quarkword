package org.quarkword.lib.phpjson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.lib.phpjson.PhpJson.Flag;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.PhpTree;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares this library with PHP 8.4 (testing/wp-oracle, plain PHP through {@code src/test/php/json-driver.php}):
 * {@code json_encode} of every value of {@link PhpJsonTest} under every set of the seven flags, and
 * {@code json_decode($text, true)} with {@code json_last_error_msg()} on the texts of {@link PhpJsonDecodeTest}.
 * Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class PhpJsonParityTest {

    static final Path DRIVER = Path.of("src/test/php/json-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");

    /** The values encoded under each flag set. */
    static final int VALUES = PhpJsonTest.VALUES.size() + PhpJsonTest.FLOATS.size() + PhpJsonTest.OBJECTS.size();

    /** Every comparison of the run: 24 values under 128 flag sets, and a value and a message per decoded text. */
    static final int MIN_COMPARISONS = 24 * 128 + 2 * 49;

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The texts decoded, as {@link PhpJsonDecodeTest} gives them. */
    static final List<String> DECODE_TEXTS = List.of(
            "[]",
            "{}",
            "{\"a\":{}}",
            "{\"0\":\"a\",\"1\":\"b\"}",
            "{\"1\":\"a\"}",
            "{\"1\":\"a\",\"0\":\"b\"}",
            "{\"-0\":1,\"01\":2,\"-1\":3,\"9223372036854775807\":4,\"9223372036854775808\":5}",
            "{\"a\":1,\"b\":2,\"a\":3}",
            "{\"x\":{\"a\":1,\"a\":{\"b\":2}},\"x\":{\"c\":3,\"c\":4}}",
            "[".repeat(511) + "]".repeat(511),
            "[".repeat(512) + "]".repeat(512),
            "{\"a\":".repeat(510) + "{}" + "}".repeat(510),
            "{\"a\":".repeat(511) + "{}" + "}".repeat(511),
            "[".repeat(512) + "x",
            "\"\\ud800\"",
            "\"\\udc00\"",
            "[1 \"\\ud800\"]",
            "\"\\ud83d\\ude00\"",
            "\ufeff{}",
            "\"a\u0001b\"",
            "\u0001",
            "[1]\u0001",
            "\f[1]",
            "\u000b[1]",
            "[1,\u001f2]",
            "\"abc",
            "\"a\n",
            "{\"a",
            "\"\\",
            "",
            "[1,]",
            "01",
            "[1}",
            "{\"a\":1]",
            "[}",
            "null",
            "\"x\"",
            "5",
            " [1] \n",
            "9223372036854775807",
            "-9223372036854775808",
            "9223372036854775808",
            "1e999",
            "1" + "0".repeat(2000),
            "-0",
            "-0.0",
            "{\"" + "k".repeat(60_000) + "\":1}",
            "[1.5,1e25,0.1,-1.0E-5]",
            "\"\\u00e9\\/\\b\\f\\n\\r\\t\\\"\\\\\"");

    @Test
    void matchesPhp() throws Exception {
        Path sources = WordPressSources.ensure(WordPressRelease.fromSystemProperty());
        PhpOracle oracle = PhpOracle.create(sources);

        List<PhpOracle.Case> batch = new ArrayList<>();
        Map<String, JsonNode> values = new LinkedHashMap<>();
        Map<String, Set<Flag>> caseFlags = new LinkedHashMap<>();
        for (Set<Flag> flags : PhpJsonTest.flagSets()) {
            String tag = flags.isEmpty() ? "default" : tag(flags);
            for (Map.Entry<String, String> e : PhpJsonTest.VALUES.entrySet()) {
                String id = "encode/" + e.getKey() + "/" + tag;
                JsonNode value = PhpJsonTest.decoded(e.getValue());
                ObjectNode in = NODES.objectNode().put("fn", "json_encode");
                in.set("value", value);
                in.set("flags", flagNames(flags));
                batch.add(new PhpOracle.Case(id, in));
                values.put(id, value);
                caseFlags.put(id, flags);
            }
            for (Map.Entry<String, Double> e : PhpJsonTest.FLOATS.entrySet()) {
                String id = "encode/" + e.getKey() + "/" + tag;
                double d = e.getValue();
                String text = Double.isNaN(d) ? "NAN" : d > 0 ? "INF" : "-INF";
                ObjectNode in = NODES.objectNode().put("fn", "json_encode");
                in.set("typed", PhpTree.floating(text));
                in.set("flags", flagNames(flags));
                batch.add(new PhpOracle.Case(id, in));
                values.put(id, NODES.numberNode(d));
                caseFlags.put(id, flags);
            }
            for (Map.Entry<String, String> e : PhpJsonTest.OBJECTS.entrySet()) {
                String id = "encode/" + e.getKey() + "/" + tag;
                ObjectNode in = NODES.objectNode().put("fn", "json_encode");
                in.set("value", PhpJsonTest.withObjects(e.getValue(), NODES.textNode(PhpJsonTest.EMPTY_OBJECT_MARK)));
                in.put("empty_object", PhpJsonTest.EMPTY_OBJECT_MARK);
                in.set("flags", flagNames(flags));
                batch.add(new PhpOracle.Case(id, in));
                values.put(id, PhpJsonTest.withEmptyObjects(e.getValue()));
                caseFlags.put(id, flags);
            }
        }
        List<String> decodeIds = new ArrayList<>();
        for (int i = 0; i < DECODE_TEXTS.size(); i++) {
            String id = "decode/" + i;
            batch.add(new PhpOracle.Case(
                    id, NODES.objectNode().put("fn", "json_decode").put("text", DECODE_TEXTS.get(i))));
            decodeIds.add(id);
        }
        Map<String, JsonNode> results = oracle.run(DRIVER, batch);

        ParityRun run = new ParityRun("lib-php-json", ParitySkipList.load(SKIPS), FAILURES);
        int encodes = 0;
        for (Map.Entry<String, JsonNode> e : values.entrySet()) {
            JsonNode php = results.get(e.getKey()).path("value");
            Object expected = php.isBoolean() ? (Object) php.booleanValue() : php.asText();
            Optional<String> ours = PhpJson.encode(e.getValue(), caseFlags.get(e.getKey()));
            run.compare(e.getKey(), "json_encode", expected, ours.isPresent() ? ours.get() : (Object) false);
            encodes++;
        }
        int decodes = 0;
        for (int i = 0; i < decodeIds.size(); i++) {
            String id = decodeIds.get(i);
            JsonNode php = results.get(id);
            PhpJson.Decoded ours = PhpJson.decode(DECODE_TEXTS.get(i));
            String phpValue = php.path("value").isNull() ? "<none>" : php(php.path("value"));
            run.compare(
                    id,
                    "json_decode",
                    phpValue,
                    ours.value().map(PhpJsonParityTest::java).orElse("<none>"));
            run.compare(
                    id,
                    "json_last_error_msg",
                    php.path("error").asText(),
                    ours.error().orElse("No error"));
            decodes++;
        }
        System.out.println("lib-php-json parity: " + batch.size() + " cases, " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences; json_encode " + encodes + ", json_decode " + decodes);
        assertThat(encodes).isEqualTo(VALUES * 128);
        run.assertParity(MIN_COMPARISONS);
    }

    private static String tag(Set<Flag> flags) {
        StringBuilder out = new StringBuilder();
        for (Flag flag : flags) {
            if (!out.isEmpty()) {
                out.append('+');
            }
            out.append(flag.name());
        }
        return out.toString();
    }

    private static JsonNode flagNames(Set<Flag> flags) {
        ArrayNode names = NODES.arrayNode();
        flags.forEach(flag -> names.add(flag.name()));
        return names;
    }

    // ---- PHP values as text ---------------------------------------------------------------------------------------

    /** A typed tree from the driver as text. */
    static String php(JsonNode node) {
        return switch (PhpTree.type(node)) {
            case "null" -> "null";
            case "bool" -> node.get("v").asBoolean() ? "true" : "false";
            case "int" -> "int " + node.get("v").asText();
            case "float" -> "float " + floatBits(node.get("v").asText());
            case "string" ->
                NODES.textNode(new String(PhpTree.bytes(node), StandardCharsets.UTF_8))
                        .toString();
            case "array" -> {
                StringBuilder out = new StringBuilder("[");
                for (JsonNode entry : node.get("e")) {
                    if (out.length() > 1) {
                        out.append(", ");
                    }
                    out.append(php(entry.get(0))).append(" => ").append(php(entry.get(1)));
                }
                yield out.append(']').toString();
            }
            default -> "<" + node + ">";
        };
    }

    /** A decoded value as the PHP value it stands for, in the same text. */
    static String java(JsonNode node) {
        if (node.isNull()) {
            return "null";
        }
        if (node.isBoolean()) {
            return node.booleanValue() ? "true" : "false";
        }
        if (node.isIntegralNumber() && node.canConvertToLong()) {
            return "int " + node.longValue();
        }
        if (node.isNumber()) {
            return "float " + Long.toHexString(Double.doubleToRawLongBits(node.doubleValue()));
        }
        if (node.isTextual()) {
            return node.toString();
        }
        StringBuilder out = new StringBuilder("[");
        if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                if (i > 0) {
                    out.append(", ");
                }
                out.append("int ").append(i).append(" => ").append(java(node.get(i)));
            }
        } else {
            for (Iterator<Map.Entry<String, JsonNode>> it = node.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                if (out.length() > 1) {
                    out.append(", ");
                }
                out.append(key(e.getKey())).append(" => ").append(java(e.getValue()));
            }
        }
        return out.append(']').toString();
    }

    /** PHP's array key for a string: a canonical decimal integer within 64 bits is an integer key. */
    private static String key(String name) {
        boolean canonical = !name.isEmpty();
        int start = name.startsWith("-") ? 1 : 0;
        if (start == name.length() || (name.charAt(start) == '0' && name.length() > start + 1)) {
            canonical = false;
        }
        if (start == 1 && name.equals("-0")) {
            canonical = false;
        }
        for (int i = start; canonical && i < name.length(); i++) {
            canonical = name.charAt(i) >= '0' && name.charAt(i) <= '9';
        }
        if (canonical) {
            try {
                return "int " + Long.parseLong(name);
            } catch (NumberFormatException e) {
                // beyond 64 bits: a string key
            }
        }
        return NODES.textNode(name).toString();
    }

    private static String floatBits(String text) {
        double d = switch (text) {
            case "INF" -> Double.POSITIVE_INFINITY;
            case "-INF" -> Double.NEGATIVE_INFINITY;
            case "NAN" -> Double.NaN;
            default -> Double.parseDouble(text);
        };
        return Long.toHexString(Double.doubleToRawLongBits(d));
    }
}
