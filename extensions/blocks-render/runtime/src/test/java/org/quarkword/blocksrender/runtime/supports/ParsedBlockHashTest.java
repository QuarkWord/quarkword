package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.runtime.ZeroChunks;
import org.quarkword.lib.phpserialize.PhpArray;
import org.quarkword.lib.phpserialize.PhpSerialize;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * The parsed block as PHP serializes and hashes it (BT5, BT-G118; BS37 and hazard 7 for the number forms). Every
 * expected value is WordPress's: {@code /supports-cases/parsed-block-hashes.json} holds what
 * {@code serialize(parse_blocks(markup)[0])} and {@code _wp_get_presets_class_name(parse_blocks(markup)[0])} answered
 * through the parity driver's {@code supports_call}. The blocks go through {@link ZeroChunks} first, as they do in
 * the pipeline before any filter sees them (the parser keeps the {@code 0} chunks WordPress drops).
 */
class ParsedBlockHashTest {

    static final Map<String, JsonNode> CASES = load();

    private static Map<String, JsonNode> load() {
        try (InputStream in =
                ParsedBlockHashTest.class.getResourceAsStream("/supports-cases/parsed-block-hashes.json")) {
            if (in == null) {
                throw new IllegalStateException("missing test resource /supports-cases/parsed-block-hashes.json");
            }
            Map<String, JsonNode> cases = new java.util.LinkedHashMap<>();
            new ObjectMapper().readTree(in).get("cases").properties().forEach(e -> cases.put(e.getKey(), e.getValue()));
            return cases;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The first block of {@code markup}, normalised as the pipeline normalises it. */
    static Block parsed(String markup) {
        return ZeroChunks.normalise(WpBlocks.parse(markup)).get(0);
    }

    static String serialized(Block block) {
        return new String(PhpSerialize.serialize(ParsedBlocks.toPhp(block)), StandardCharsets.UTF_8);
    }

    private static void matchesPhp(String id) {
        JsonNode c = CASES.get(id);
        assertThat(c).as("case %s", id).isNotNull();
        Block block = parsed(c.get("markup").asText());
        assertThat(serialized(block))
                .as("serialize %s", id)
                .isEqualTo(c.get("serialize").asText());
        assertThat(ParsedBlocks.presetsClass(block))
                .as("class %s", id)
                .isEqualTo(c.get("class").asText());
    }

    /** BT-G118: the class is {@code wp-settings-} and the full MD5 of {@code serialize($block)}. */
    @Test
    void presetsClassHashesPhpSerialize() {
        Block block = Block.builder("core/group")
                .attributes(SupportTestBlocks.object("{\"settings\":{\"a\":1}}"))
                .build();
        assertThat(serialized(block))
                .isEqualTo(
                        "a:5:{s:9:\"blockName\";s:10:\"core/group\";s:5:\"attrs\";a:1:{s:8:\"settings\";a:1:{s:1:\"a\";i:1;}}"
                                + "s:11:\"innerBlocks\";a:0:{}s:9:\"innerHTML\";s:0:\"\";s:12:\"innerContent\";a:0:{}}");
        assertThat(ParsedBlocks.presetsClass(block)).isEqualTo("wp-settings-79e30ffb4b62a4d46add1ef96cc61d06");
        matchesPhp("g118");
        // a free-form block has a null name and its text as the one chunk
        matchesPhp("freeform");
    }

    /** The keys are in PHP's order, with the extras after innerContent (DC1); empty attributes are an empty array. */
    @Test
    void phpArrayShape() {
        Block block = parsed(
                        "<!-- wp:group --><div><!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .withExtra("parentLayout", SupportTestBlocks.object("{}"));
        PhpArray php = ParsedBlocks.toPhp(block);
        List<String> keys = php.entries().keySet().stream()
                .map(k -> k instanceof PhpArray.Key.Str s ? s.value().text() : k.toString())
                .toList();
        assertThat(keys)
                .containsExactly("blockName", "attrs", "innerBlocks", "innerHTML", "innerContent", "parentLayout");
        assertThat(php.get("attrs")).isEqualTo(PhpArray.empty());
        assertThat(php.get("parentLayout")).isEqualTo(PhpArray.empty());
        assertThat(((PhpArray) php.get("innerContent")).size()).isEqualTo(3);
        assertThat(((PhpArray) php.get("innerBlocks")).size()).isEqualTo(1);
        assertThat(serialized(block)).endsWith("s:12:\"parentLayout\";a:0:{}}");
    }

    /** F10: a {@code 0} chunk before an inner block, at the end of a top-level block and as a nested block's last chunk. */
    @Test
    void zeroChunksAsWordPressParsesThem() {
        matchesPhp("zero-before-inner");
        matchesPhp("zero-end-top");
        matchesPhp("zero-nested-last");
        matchesPhp("zero-only");
        matchesPhp("zero-middle");
    }

    /**
     * Review Focus 2: the number forms {@code 1.0}, {@code 1e2}, {@code -0}, {@code 0.1}, an integer beyond 64 bits,
     * {@code "é"} and {@code "a\/b"} (plus {@code -0.0}, {@code 1e400}, integer-looking keys and nesting) through
     * {@code presetsClass}; the JSON hashes follow in the next part.
     */
    @Test
    void numberFormsMatchPhp() {
        for (String id : List.of(
                "n-1.0",
                "n-1e2",
                "n--0",
                "n-0.1",
                "n-big",
                "n-e",
                "n-slash",
                "n--0.0",
                "n-1e400",
                "n-key0",
                "n-nested")) {
            matchesPhp(id);
        }
        assertThat(CASES.keySet()).hasSize(18);
        // the wp_unique_id_from_values half: wp_json_encode of the parsed block and the 8-digit id, both php's
        for (String id : CASES.keySet()) {
            JsonNode c = CASES.get(id);
            Block block = parsed(c.get("markup").asText());
            ObjectNode json = ParsedBlocks.toJson(block);
            if (c.get("json").isBoolean()) {
                // 1e400: json_encode fails on INF, and WordPress hashes false as the empty string
                assertThat(PhpJsonEncode.tryEncode(json)).as("json %s", id).isEmpty();
            } else {
                assertThat(PhpJsonEncode.encode(json))
                        .as("json %s", id)
                        .isEqualTo(c.get("json").asText());
            }
            assertThat(WpIds.fromValues(json, "p-"))
                    .as("id %s", id)
                    .isEqualTo(c.get("id").asText());
        }
    }

    /** BS-G190: the layout hash input, a list with a map, booleans, nulls and a string, gives {@code 7387b849}. */
    @Test
    void containerHashInput() {
        JsonNode input =
                SupportTestBlocks.json("[{\"type\":\"flex\",\"flexWrap\":\"nowrap\"},true,null,false,\"24px\",null]");
        assertThat(PhpJsonEncode.encode(input))
                .isEqualTo("[{\"type\":\"flex\",\"flexWrap\":\"nowrap\"},true,null,false,\"24px\",null]");
        assertThat(WpIds.fromValues(input, "wp-container-core-group-is-layout-"))
                .isEqualTo("wp-container-core-group-is-layout-7387b849");
    }

    /** BS-G191: the child hash input holds {@code parentLayout} as an empty map, which PHP writes as {@code []}. */
    @Test
    void childHashEncodesEmptyMapAsList() {
        JsonNode input = SupportTestBlocks.json("{\"layout\":{\"selfStretch\":\"fill\"},\"parentLayout\":{}}");
        assertThat(PhpJsonEncode.encode(input))
                .isEqualTo("{\"layout\":{\"selfStretch\":\"fill\"},\"parentLayout\":[]}");
        assertThat(WpIds.fromValues(input, "wp-container-content-")).isEqualTo("wp-container-content-ceb7f5b3");
        // the same input as a block's extra, the way the parent-layout data filter leaves it
        Block block = Block.builder("core/group")
                .attributes(SupportTestBlocks.object("{\"layout\":{\"selfStretch\":\"fill\"}}"))
                .build()
                .withExtra("parentLayout", SupportTestBlocks.object("{}"));
        ObjectNode json = ParsedBlocks.toJson(block);
        assertThat(json.get("parentLayout").isObject()).isTrue();
        assertThat(PhpJsonEncode.encode(json)).endsWith(",\"innerContent\":[],\"parentLayout\":[]}");
    }

    /** BS-G294: a slash in a hash input is written {@code \/}; the id, the JSON text and the full MD5 are php's. */
    @Test
    void slashIsEscaped() {
        JsonNode input = SupportTestBlocks.json(
                "[{\"type\":\"constrained\",\"contentSize\":\"calc(100% / 2)\"},true,null,false,\"1rem\",null]");
        String json = PhpJsonEncode.encode(input);
        assertThat(json)
                .isEqualTo(
                        "[{\"type\":\"constrained\",\"contentSize\":\"calc(100% \\/ 2)\"},true,null,false,\"1rem\",null]");
        assertThat(ParsedBlocks.md5Hex(json.getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("599e1037b17a0574072e6aa6d15a31cc");
        assertThat(WpIds.fromValues(input, "p-")).isEqualTo("p-599e1037");
    }

    /** BT-G163: the custom-CSS class hashes the JSON of the parsed block; G118's input gives {@code 024ef401}. */
    @Test
    void customCssHashesJson() {
        Block block = parsed(
                "<!-- wp:paragraph {\"style\":{\"css\":\"color: red; padding: 4px;\"}} --><p>a</p><!-- /wp:paragraph -->");
        ObjectNode json = ParsedBlocks.toJson(block);
        assertThat(PhpJsonEncode.encode(json))
                .isEqualTo(
                        "{\"blockName\":\"core\\/paragraph\",\"attrs\":{\"style\":{\"css\":\"color: red; padding: 4px;\"}},"
                                + "\"innerBlocks\":[],\"innerHTML\":\"<p>a<\\/p>\",\"innerContent\":[\"<p>a<\\/p>\"]}");
        assertThat(WpIds.fromValues(json, "wp-custom-css-")).isEqualTo("wp-custom-css-024ef401");
    }

    /** The JSON shape: PHP's key order, a null name, empty attributes as a list, null chunks, the extras last. */
    @Test
    void jsonShape() {
        Block block = parsed(
                        "<!-- wp:group {\"a\":1.0,\"b\":1} --><div><!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .withExtra("parentLayout", SupportTestBlocks.object("{\"type\":\"constrained\"}"));
        ObjectNode json = ParsedBlocks.toJson(block);
        List<String> keys = new java.util.ArrayList<>();
        json.fieldNames().forEachRemaining(keys::add);
        assertThat(keys)
                .containsExactly("blockName", "attrs", "innerBlocks", "innerHTML", "innerContent", "parentLayout");
        // the parsed node types survive: 1.0 is a double and 1 an integer
        assertThat(json.get("attrs").get("a").isFloatingPointNumber()).isTrue();
        assertThat(json.get("attrs").get("b").isIntegralNumber()).isTrue();
        assertThat(json.get("innerContent").get(1).isNull()).isTrue();
        assertThat(json.get("innerBlocks").get(0).get("attrs").isArray()).isTrue();
        assertThat(json.get("innerBlocks").get(0).get("attrs")).isEmpty();
        ObjectNode freeform = ParsedBlocks.toJson(parsed("plain text"));
        assertThat(freeform.get("blockName").isNull()).isTrue();
        assertThat(PhpJsonEncode.encode(freeform))
                .isEqualTo(
                        "{\"blockName\":null,\"attrs\":[],\"innerBlocks\":[],\"innerHTML\":\"plain text\",\"innerContent\":[\"plain text\"]}");
        // toJson copies: changing the result leaves the block alone
        json.put("blockName", "x");
        assertThat(block.name()).isEqualTo("core/group");
    }
}
