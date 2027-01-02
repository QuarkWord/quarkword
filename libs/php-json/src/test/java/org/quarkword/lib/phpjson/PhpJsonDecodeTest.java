package org.quarkword.lib.phpjson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * PHP's {@code json_decode($text, true)}: the values and the {@code json_last_error_msg} texts are php 8.4's for the
 * same texts ({@link PhpJsonParityTest} asks php for each).
 */
class PhpJsonDecodeTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static JsonNode decoded(String text) {
        PhpJson.Decoded d = PhpJson.decode(text);
        assertThat(d.error()).as(text).isEmpty();
        return d.value().orElseThrow();
    }

    private static String error(String text) {
        PhpJson.Decoded d = PhpJson.decode(text);
        assertThat(d.value()).as(text).isEmpty();
        return d.error().orElseThrow();
    }

    /** The text {@code json_encode} gives the decoded value: the PHP array's shape. */
    private static Optional<String> shape(String text) {
        return PhpJson.encode(decoded(text), Set.of());
    }

    @Test
    void anEmptyObjectIsAnEmptyArray() {
        assertThat(shape("[]")).contains("[]");
        assertThat(shape("{}")).contains("[]");
        assertThat(PhpJson.isList(decoded("{}"))).isTrue();
        assertThat(shape("{\"a\":{}}")).contains("{\"a\":[]}");
    }

    @Test
    void integerKeysInOrderMakeAList() {
        assertThat(shape("{\"0\":\"a\",\"1\":\"b\"}")).contains("[\"a\",\"b\"]");
        assertThat(PhpJson.isList(decoded("{\"0\":\"a\",\"1\":\"b\"}"))).isTrue();
        assertThat(shape("{\"1\":\"a\"}")).contains("{\"1\":\"a\"}");
        assertThat(PhpJson.isList(decoded("{\"1\":\"a\"}"))).isFalse();
        assertThat(PhpJson.isList(decoded("{\"1\":\"a\",\"0\":\"b\"}"))).isFalse();
        assertThat(PhpJson.isList(NODES.textNode("x"))).isFalse();
    }

    @Test
    void repeatedKeysKeepTheirFirstPositionAndLastValue() {
        assertThat(shape("{\"a\":1,\"b\":2,\"a\":3}")).contains("{\"a\":3,\"b\":2}");
        assertThat(shape("{\"x\":{\"a\":1,\"a\":{\"b\":2}},\"x\":{\"c\":3,\"c\":4}}"))
                .contains("{\"x\":{\"c\":4}}");
    }

    @Test
    void more511NestedContainersAreUndecodable() {
        assertThat(PhpJson.DEPTH).isEqualTo(512);
        assertThat(PhpJson.decode("[".repeat(511) + "]".repeat(511)).value()).isPresent();
        assertThat(error("[".repeat(512) + "]".repeat(512))).isEqualTo("Maximum stack depth exceeded");
        assertThat(PhpJson.decode("{\"a\":".repeat(510) + "{}" + "}".repeat(510))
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
    void aClosingBracketOfTheOtherKindIsAStateMismatch() {
        assertThat(error("[1}")).isEqualTo("State mismatch (invalid or malformed JSON)");
        assertThat(error("{\"a\":1]")).isEqualTo("State mismatch (invalid or malformed JSON)");
        assertThat(error("[}")).isEqualTo("State mismatch (invalid or malformed JSON)");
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
        assertThat(decoded("9223372036854775808").isFloatingPointNumber()).isTrue();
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
    void nullArgumentsThrow() {
        assertThatThrownBy(() -> PhpJson.decode(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("text");
        assertThatThrownBy(() -> PhpJson.isList(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("v");
    }
}
