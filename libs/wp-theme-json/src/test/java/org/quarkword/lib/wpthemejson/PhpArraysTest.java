package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.List;
import org.junit.jupiter.api.Test;

/** PHP's view of JSON: {@code json_decode} with arrays, the array predicates and the string cast. */
class PhpArraysTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static JsonNode decoded(String text) {
        PhpArrays.Decoded d = PhpArrays.decode(text);
        assertThat(d.error()).as(text).isEmpty();
        return d.value().orElseThrow();
    }

    private static String error(String text) {
        PhpArrays.Decoded d = PhpArrays.decode(text);
        assertThat(d.value()).isEmpty();
        return d.error().orElseThrow();
    }

    private static String canonical(String text) {
        return PhpArrays.canonical(decoded(text)).toString();
    }

    @Test
    void anEmptyObjectIsAnEmptyList() {
        assertThat(canonical("[]")).isEqualTo("[]");
        assertThat(canonical("{}")).isEqualTo("[]");
        assertThat(canonical("{\"a\":{}}")).isEqualTo("{\"a\":[]}");
    }

    @Test
    void integerKeysInOrderMakeAList() {
        assertThat(canonical("{\"0\":\"a\",\"1\":\"b\"}")).isEqualTo("[\"a\",\"b\"]");
        assertThat(PhpArrays.isList(decoded("{\"0\":\"a\",\"1\":\"b\"}"))).isTrue();
        assertThat(canonical("{\"1\":\"a\"}")).isEqualTo("{\"1\":\"a\"}");
        assertThat(PhpArrays.isList(decoded("{\"1\":\"a\"}"))).isFalse();
        assertThat(PhpArrays.isList(NODES.textNode("x"))).isFalse();
    }

    @Test
    void ha21ReversedKeysHaveIndexZeroButAreNoList() {
        JsonNode reversed = decoded("{\"1\":\"a\",\"0\":\"b\"}");
        assertThat(PhpArrays.isList(reversed)).isFalse();
        assertThat(PhpArrays.hasIndexZero(reversed)).isTrue();
        assertThat(PhpArrays.hasIndexZero(decoded("[]"))).isTrue();
        assertThat(PhpArrays.hasIndexZero(decoded("{\"theme\":[]}"))).isFalse();
        assertThat(PhpArrays.hasIndexZero(decoded("[null,1]"))).isFalse();
    }

    @Test
    void repeatedKeysKeepTheirFirstPositionAndLastValue() {
        assertThat(canonical("{\"a\":1,\"b\":2,\"a\":3}")).isEqualTo("{\"a\":3,\"b\":2}");
        assertThat(canonical("{\"x\":{\"a\":1,\"a\":{\"b\":2}},\"x\":{\"c\":3,\"c\":4}}"))
                .isEqualTo("{\"x\":{\"c\":4}}");
    }

    @Test
    void more511NestedContainersAreUndecodable() {
        assertThat(PhpArrays.JSON_DEPTH).isEqualTo(512);
        assertThat(PhpArrays.decode("[".repeat(511) + "]".repeat(511)).value()).isPresent();
        assertThat(error("[".repeat(512) + "]".repeat(512))).isEqualTo("Maximum stack depth exceeded");
        assertThat(PhpArrays.decode("{\"a\":".repeat(510) + "{}" + "}".repeat(510))
                        .value())
                .isPresent();
        assertThat(error("{\"a\":".repeat(511) + "{}" + "}".repeat(511))).isEqualTo("Maximum stack depth exceeded");
        assertThat(error("[".repeat(512) + "x")).isEqualTo("Maximum stack depth exceeded");
    }

    @Test
    void loneSurrogateEscapesAndAByteOrderMarkAreUndecodable() {
        assertThat(error("\"\\ud800\"")).isEqualTo("Single unpaired UTF-16 surrogate in unicode escape");
        assertThat(error("\"\\udc00\"")).isEqualTo("Single unpaired UTF-16 surrogate in unicode escape");
        assertThat(error("[1 \"\\ud800\"]")).isEqualTo("Single unpaired UTF-16 surrogate in unicode escape");
        assertThat(decoded("\"\\ud83d\\ude00\"").textValue()).isEqualTo("\ud83d\ude00");
        assertThat(error("\ufeff{}")).isEqualTo("Syntax error");
        assertThat(error("\"a\u0001b\"")).isEqualTo("Control character error, possibly incorrectly encoded");
        for (String control :
                List.of("\u0001", "[1]\u0001", "\f[1]", "\u000b[1]", "[1,\u001f2]", "\"abc", "\"a\n", "{\"a")) {
            assertThat(error(control)).as(control).isEqualTo("Control character error, possibly incorrectly encoded");
        }
        assertThat(error("\"\\")).isEqualTo("Syntax error");
        assertThat(error("")).isEqualTo("Syntax error");
        assertThat(error("[1,]")).isEqualTo("Syntax error");
        assertThat(error("01")).isEqualTo("Syntax error");
    }

    @Test
    void scalarsDecodeAtTheTopLevel() {
        assertThat(decoded("null").isNull()).isTrue();
        assertThat(decoded("\"x\"").textValue()).isEqualTo("x");
        assertThat(decoded("5").longValue()).isEqualTo(5);
        assertThat(decoded(" [1] \n").toString()).isEqualTo("[1]");
    }

    @Test
    void numbersBeyondIntegersAreFloats() {
        assertThat(decoded("9223372036854775807").isIntegralNumber()).isTrue();
        assertThat(decoded("-9223372036854775808").longValue()).isEqualTo(Long.MIN_VALUE);
        assertThat(decoded("9223372036854775808").doubleValue()).isEqualTo(9.223372036854775808e18);
        assertThat(decoded("1e999").doubleValue()).isEqualTo(Double.POSITIVE_INFINITY);
        assertThat(decoded("1" + "0".repeat(2000)).doubleValue()).isEqualTo(Double.POSITIVE_INFINITY);
        JsonNode minusZero = decoded("-0");
        assertThat(minusZero.isIntegralNumber()).isTrue();
        assertThat(minusZero.longValue()).isZero();
        assertThat(Double.doubleToRawLongBits(decoded("-0.0").doubleValue()))
                .isEqualTo(Double.doubleToRawLongBits(-0.0));
    }

    @Test
    void keysOfAnyLengthDecode() {
        String key = "k".repeat(60_000);
        assertThat(decoded("{\"" + key + "\":1}").has(key)).isTrue();
    }

    @Test
    void emptyAsPhpSeesIt() {
        for (JsonNode empty : List.<JsonNode>of(
                NODES.textNode("0"),
                NODES.numberNode(0),
                NODES.numberNode(0.0),
                NODES.textNode(""),
                NODES.arrayNode(),
                NODES.objectNode(),
                NODES.booleanNode(false),
                NODES.nullNode(),
                NODES.missingNode())) {
            assertThat(PhpArrays.isEmpty(empty)).as(empty.toString()).isTrue();
        }
        for (JsonNode full : List.<JsonNode>of(
                NODES.textNode("0.0"), NODES.textNode(" "), NODES.arrayNode().add(0), NODES.booleanNode(true))) {
            assertThat(PhpArrays.isEmpty(full)).as(full.toString()).isFalse();
        }
        assertThat(PhpArrays.isSet(NODES.nullNode())).isFalse();
        assertThat(PhpArrays.isSet(NODES.missingNode())).isFalse();
        assertThat(PhpArrays.isSet(NODES.booleanNode(false))).isTrue();
    }

    // expected texts: WordPress's php_string answers for the same floats
    @Test
    void stringCastOfFloatsAsPhp() {
        double[] values = {1.5, 1.0, 0.1, 1e25, -0.0, 1.0 / 3, 1.2345678901235e17, 1e15, 1e14, 0.00001, 0.1 + 0.2};
        String[] texts = {
            "1.5",
            "1",
            "0.1",
            "1.0E+25",
            "-0",
            "0.33333333333333",
            "1.2345678901235E+17",
            "1.0E+15",
            "1.0E+14",
            "1.0E-5",
            "0.3"
        };
        for (int i = 0; i < values.length; i++) {
            assertThat(PhpArrays.toPhpString(NODES.numberNode(values[i])))
                    .as("%s", values[i])
                    .isEqualTo(texts[i]);
        }
        assertThat(PhpArrays.toPhpString(NODES.numberNode(Double.POSITIVE_INFINITY)))
                .isEqualTo("INF");
        assertThat(PhpArrays.toPhpString(NODES.booleanNode(true))).isEqualTo("1");
        assertThat(PhpArrays.toPhpString(NODES.booleanNode(false))).isEmpty();
        assertThat(PhpArrays.toPhpString(NODES.nullNode())).isEmpty();
        assertThat(PhpArrays.toPhpString(NODES.numberNode(-7L))).isEqualTo("-7");
        assertThat(PhpArrays.toPhpString(NODES.textNode("x"))).isEqualTo("x");
    }

    @Test
    void jsonFloatsAndRoundingAsPhp() {
        assertThat(PhpText.json(9.223372036854776e18)).isEqualTo("9.223372036854776e+18");
        assertThat(PhpText.json(1e15)).isEqualTo("1000000000000000");
        assertThat(PhpText.json(1.0)).isEqualTo("1");
        assertThat(PhpText.json(Double.MIN_VALUE)).isEqualTo("5.0e-324");
        assertThat(PhpText.json(1e-5)).isEqualTo("1.0e-5");
        assertThat(PhpText.json(0.1 + 0.2)).isEqualTo("0.30000000000000004");
        assertThat(PhpText.round(0.285, 2)).isEqualTo(0.29);
        assertThat(PhpText.round(1.955, 2)).isEqualTo(1.96);
        assertThat(PhpText.round(-0.5, 0)).isEqualTo(-1.0);
        assertThat(PhpText.round(1234.5678, -2)).isEqualTo(1200.0);
        assertThat(PhpText.round(0.49999999999999994, 0)).isEqualTo(0.0);
        assertThat(Double.doubleToRawLongBits(PhpText.round(-0.4, 0))).isEqualTo(Double.doubleToRawLongBits(-0.0));
    }
}
