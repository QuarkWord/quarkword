package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.WpIds;

/**
 * WordPress's generated ids (RP18): the request-wide counters (RP-G81, RP-G88), the content hashes of
 * {@code wp_unique_id_from_values} (RP-G85) and the {@code wp_json_encode} text they hash. Values not in the reader
 * document were recorded with php on WordPress 7.1.3.
 */
class IdsTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static JsonNode json(String text) {
        return TestBlocks.json(text, JsonNode.class);
    }

    /** RP-G81: one shared counter for every prefix; the prefixed ids count per prefix. */
    @Test
    void oneSharedCounterAndOnePerPrefix() {
        Ids ids = new Ids();
        assertThat(ids.uniqueId("x-")).isEqualTo("x-1");
        assertThat(ids.uniqueId("y-")).isEqualTo("y-2");
        assertThat(List.of(ids.uniqueId("a-"), ids.uniqueId("b-"), ids.uniqueId("")))
                .containsExactly("a-3", "b-4", "5");
        assertThat(List.of(
                        ids.uniquePrefixedId("a-"),
                        ids.uniquePrefixedId("a-"),
                        ids.uniquePrefixedId("b-"),
                        ids.uniquePrefixedId("wp-elements-")))
                .containsExactly("a-1", "a-2", "b-1", "wp-elements-1");
        // RP-G81's wp-elements-7 is the seventh value of the shared counter, not of the elements counter
        assertThat(ids.uniqueId("wp-elements-")).isEqualTo("wp-elements-6");
        assertThat(ids.uniqueId("wp-elements-")).isEqualTo("wp-elements-7");
        assertThat(ids.uniquePrefixedId("wp-elements-")).isEqualTo("wp-elements-2");
        assertThat(ids.nextGalleryInstance()).isEqualTo(1);
        assertThat(ids.nextGalleryInstance()).isEqualTo(2);
    }

    /** RP-G88: a prefix WordPress treats as {@code ""} gives the bare counter value. */
    @Test
    void emptyPrefixGivesTheBareNumber() {
        Ids ids = new Ids();
        assertThat(ids.uniquePrefixedId("")).isEqualTo("1");
        assertThat(ids.uniquePrefixedId("")).isEqualTo("2");
        assertThat(ids.uniqueId("")).isEqualTo("1");
        assertThatThrownBy(() -> ids.uniqueId(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ids.uniquePrefixedId(null)).isInstanceOf(NullPointerException.class);
    }

    /** The scope delegates to one set of counters. */
    @Test
    void theScopeUsesTheCounters() {
        RequestRenderScope scope = new RequestRenderScope();
        assertThat(scope.uniqueId("a-")).isEqualTo("a-1");
        assertThat(scope.uniquePrefixedId("a-")).isEqualTo("a-1");
        assertThat(scope.uniqueId("")).isEqualTo("2");
        assertThat(scope.nextGalleryInstance()).isEqualTo(1);
    }

    /** Hazard 8: two posts rendered in one scope continue the counters, as two posts of one WordPress request do. */
    @Test
    void countersSurviveAcrossPosts() {
        BlockOutputFilter numbering = (content, parsed, block, scope) ->
                content + "[" + scope.uniqueId("wp-container-") + "," + scope.uniquePrefixedId("wp-elements-") + "]";
        Pipeline pipeline = new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of(numbering)));
        RequestRenderScope scope = new RequestRenderScope();
        String content =
                "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --><!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->";
        String first = ScopeAccess.runIn(scope, () -> pipeline.doBlocks(content, TestBlocks.Context.of(1, "post")));
        String second = ScopeAccess.runIn(scope, () -> pipeline.doBlocks(content, TestBlocks.Context.of(2, "post")));
        assertThat(first)
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p>[wp-container-1,wp-elements-1]"
                        + "<p class=\"wp-block-paragraph\">b</p>[wp-container-2,wp-elements-2]");
        assertThat(second)
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p>[wp-container-3,wp-elements-3]"
                        + "<p class=\"wp-block-paragraph\">b</p>[wp-container-4,wp-elements-4]");
        // a fresh scope starts again
        assertThat(ScopeAccess.run(() -> pipeline.doBlocks(content, TestBlocks.Context.NONE)))
                .isEqualTo(first);
    }

    /** RP-G85: the prefix and the first 8 hex digits of the MD5 of {@code wp_json_encode(data)}. */
    @Test
    void hashOfTheJsonText() {
        assertThat(WpIds.fromValues(json("{\"a\":1}"), "p-")).isEqualTo("p-bb6cb5c6");
        assertThat(WpIds.fromValues(json("{\"a\":1}"), "")).isEqualTo("bb6cb5c6");
        // php: wp_unique_id_from_values(array(array(1)), 'p-')
        assertThat(WpIds.fromValues(json("[[1]]"), "p-")).isEqualTo("p-f0a54eaa");
        // php: an empty array is _doing_it_wrong, and still hashes "[]"
        assertThat(WpIds.fromValues(json("{}"), "p-")).isEqualTo("p-d7517139");
        assertThat(WpIds.fromValues(json("[]"), "p-")).isEqualTo("p-d7517139");
        // php: WordPress accepts only an array
        assertThatThrownBy(() -> WpIds.fromValues(json("\"x\""), "p-")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WpIds.fromValues(json("1"), "p-")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WpIds.fromValues(null, "p-")).isInstanceOf(NullPointerException.class);
    }

    /** php: 512 nested arrays encode, a scalar inside them too; a 513th array is too deep, json_encode gives false and md5('') is hashed. */
    @Test
    void tooDeepDataHashesTheEmptyString() {
        assertThat(WpIds.fromValues(nested(511), "p-")).isEqualTo("p-032d62a5");
        assertThat(WpIds.fromValues(nested(512), "p-")).isEqualTo("p-9ee394b8");
        assertThat(WpIds.fromValues(nested(601), "p-")).isEqualTo("p-d41d8cd9");
        assertThat(WpIds.fromValues(nestedEmpty(512), "p-")).isEqualTo("p-f871d787");
        assertThat(WpIds.fromValues(nestedEmpty(513), "p-")).isEqualTo("p-d41d8cd9");
        assertThat(PhpJsonEncode.tryEncode(nestedEmpty(513))).isEmpty();
        assertThat(PhpJsonEncode.tryEncode(nested(512))).isPresent();
        assertThatThrownBy(() -> PhpJsonEncode.encode(nestedEmpty(513))).isInstanceOf(IllegalArgumentException.class);
    }

    /** {@code count} arrays, the innermost empty. */
    private static JsonNode nestedEmpty(int count) {
        JsonNode node = NODES.arrayNode();
        for (int i = 1; i < count; i++) {
            ArrayNode outer = NODES.arrayNode();
            outer.add(node);
            node = outer;
        }
        return node;
    }

    /** {@code count} arrays around the string {@code x}. */
    private static JsonNode nested(int count) {
        JsonNode node = NODES.textNode("x");
        for (int i = 0; i < count; i++) {
            ArrayNode outer = NODES.arrayNode();
            outer.add(node);
            node = outer;
        }
        return node;
    }

    /** php: wp_json_encode with the default flags, serialize_precision -1. */
    @Test
    void floatsFollowPhp() {
        assertThat(encode("2.0")).isEqualTo("2");
        assertThat(encode("0.1")).isEqualTo("0.1");
        assertThat(encode("-0.0")).isEqualTo("-0");
        assertThat(encode("0.0001")).isEqualTo("0.0001");
        assertThat(encode("0.00001")).isEqualTo("1.0e-5");
        assertThat(encode("9.5e-5")).isEqualTo("9.5e-5");
        assertThat(encode("1e14")).isEqualTo("100000000000000");
        assertThat(encode("1e16")).isEqualTo("10000000000000000");
        assertThat(encode("12345678901234568.0")).isEqualTo("12345678901234568");
        assertThat(encode("1e17")).isEqualTo("1.0e+17");
        assertThat(encode("123456789012345680.0")).isEqualTo("1.2345678901234568e+17");
        assertThat(encode("1e25")).isEqualTo("1.0e+25");
        assertThat(encode("1.5e-7")).isEqualTo("1.5e-7");
        assertThat(encode("5e-324")).isEqualTo("5.0e-324");
        assertThat(encode("1.7976931348623157e308")).isEqualTo("1.7976931348623157e+308");
        assertThat(encode("0.30000000000000004")).isEqualTo("0.30000000000000004");
        assertThat(encode("1234567890123456.7")).isEqualTo("1234567890123456.8");
        assertThat(encode("-1.5")).isEqualTo("-1.5");
        // an integer beyond 64 bits is a float to PHP's json_decode
        assertThat(encode("12345678901234567890")).isEqualTo("1.2345678901234567e+19");
        assertThat(encode("9223372036854775807")).isEqualTo("9223372036854775807");
        assertThat(encode("-9223372036854775808")).isEqualTo("-9223372036854775808");
        assertThat(PhpJsonEncode.encode(NODES.numberNode(new BigInteger("100000000000000000000"))))
                .isEqualTo("1.0e+20");
        // PHP's json_encode cannot write NaN or infinities
        assertThat(PhpJsonEncode.tryEncode(NODES.numberNode(Double.NaN))).isEmpty();
        assertThat(PhpJsonEncode.tryEncode(NODES.numberNode(Double.POSITIVE_INFINITY)))
                .isEmpty();
    }

    /** php: slashes and non-ASCII are escaped, control characters as \\u00XX, DEL and quotes' neighbours kept. */
    @Test
    void stringsFollowPhp() {
        assertThat(encode("\"a/b\"")).isEqualTo("\"a\\/b\"");
        assertThat(encode("\"\u00e9\"")).isEqualTo("\"\\u00e9\"");
        assertThat(encode("\"\ud83d\ude00\"")).isEqualTo("\"\\ud83d\\ude00\"");
        assertThat(encode("\"\u2028\"")).isEqualTo("\"\\u2028\"");
        assertThat(encode("\"\u007f\"")).isEqualTo("\"\u007f\"");
        assertThat(encode("\"\\u001f\"")).isEqualTo("\"\\u001f\"");
        assertThat(encode("\"\\u0000\"")).isEqualTo("\"\\u0000\"");
        assertThat(encode("\"\\\"q\\\\\"")).isEqualTo("\"\\\"q\\\\\"");
        assertThat(encode("\"\\b\\f\\n\\r\\t\"")).isEqualTo("\"\\b\\f\\n\\r\\t\"");
        assertThat(encode("\"<>&'\"")).isEqualTo("\"<>&'\"");
        assertThat(encode("\"\udbff\udfff\"")).isEqualTo("\"\\udbff\\udfff\"");
        assertThat(encode("\"\uffff\"")).isEqualTo("\"\\uffff\"");
        // a lone surrogate cannot come from WordPress's JSON; it is written as its own escape
        assertThat(PhpJsonEncode.encode(NODES.textNode("\ud800"))).isEqualTo("\"\\ud800\"");
    }

    /** php: a decoded object is a PHP array, so a map keyed 0..n-1 in order is a list and {} is []. */
    @Test
    void arraysFollowPhp() {
        assertThat(encode("{\"0\":\"a\",\"1\":\"b\"}")).isEqualTo("[\"a\",\"b\"]");
        assertThat(encode("{}")).isEqualTo("[]");
        assertThat(encode("[]")).isEqualTo("[]");
        assertThat(encode("{\"1\":\"a\"}")).isEqualTo("{\"1\":\"a\"}");
        assertThat(encode("{\"1\":\"a\",\"0\":\"b\"}")).isEqualTo("{\"1\":\"a\",\"0\":\"b\"}");
        assertThat(encode("{\"-1\":\"a\"}")).isEqualTo("{\"-1\":\"a\"}");
        assertThat(encode("{\"01\":\"a\"}")).isEqualTo("{\"01\":\"a\"}");
        assertThat(encode("{\"0\":\"a\",\"2\":\"b\"}")).isEqualTo("{\"0\":\"a\",\"2\":\"b\"}");
        assertThat(encode("{\"a\":{},\"b\":[[]]}")).isEqualTo("{\"a\":[],\"b\":[[]]}");
        assertThat(encode("{\"\":1}")).isEqualTo("{\"\":1}");
        assertThat(encode("{\"a\":1.0,\"b\":-0.0,\"c\":1e2,\"d\":12345678901234567890}"))
                .isEqualTo("{\"a\":1,\"b\":-0,\"c\":100,\"d\":1.2345678901234567e+19}");
        assertThat(encode("{\"k/\u00e9\":[true,false,null]}")).isEqualTo("{\"k\\/\\u00e9\":[true,false,null]}");
        // the key order is kept
        ObjectNode ordered = NODES.objectNode();
        ordered.put("z", 1);
        ordered.put("a", 2);
        ordered.put("0", 3);
        assertThat(PhpJsonEncode.encode(ordered)).isEqualTo("{\"z\":1,\"a\":2,\"0\":3}");
        assertThat(PhpJsonEncode.encode(NODES.nullNode())).isEqualTo("null");
        assertThat(PhpJsonEncode.encode(NODES.booleanNode(true))).isEqualTo("true");
    }

    private static String encode(String json) {
        return PhpJsonEncode.encode(json(json));
    }
}
