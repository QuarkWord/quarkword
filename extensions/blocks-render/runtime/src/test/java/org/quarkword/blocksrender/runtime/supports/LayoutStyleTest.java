package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * {@code wp_get_layout_style} and {@code wp_sanitize_block_gap_value} called directly (BS29, BS38): BS-G184–BS-G189
 * and BS-G192 as reader C recorded them on theme {@code block}, the returned CSS and the store's after the call.
 */
class LayoutStyleTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    private record Call(String result, String stored) {}

    private static Call call(String layout, boolean gapSupport, JsonNode gap, boolean skip, JsonNode fallback) {
        StyleStores stores = new StyleStores();
        String result = LayoutStyle.of(
                ".x", json(layout), gapSupport, gap, skip, fallback, null, LayoutStyle.LayoutOptions.NONE, stores);
        String stored = StyleEngine.stylesheetFromContext(
                stores, "block-supports", StylesheetOptions.defaults().withPrettify(false));
        return new Call(result, stored);
    }

    private static void assertRecorded(Call call, int line) {
        assertThat(call.result())
                .isEqualTo(ReaderItems.callResult("block", line).asText());
        assertThat(call.stored()).isEqualTo(call.result());
    }

    private static final TextNode HALF_EM = TextNode.valueOf("0.5em");

    @Test
    void flowGapWithSupport() {
        // BS-G184
        Call c = call("{\"type\":\"default\"}", true, TextNode.valueOf("1em"), false, HALF_EM);
        assertThat(c.result())
                .isEqualTo(
                        ".x > *{margin-block-start:0;margin-block-end:0;}.x > * + *{margin-block-start:1em;margin-block-end:0;}");
        assertRecorded(c, 149);
    }

    @Test
    void flowGapWithoutSupport() {
        // BS-G185
        Call c = call("{\"type\":\"default\"}", false, TextNode.valueOf("1em"), false, HALF_EM);
        assertThat(c.result()).isEmpty();
        assertRecorded(c, 150);
    }

    @Test
    void flexSkipsGapSerialization() {
        // BS-G186
        Call c =
                call("{\"type\":\"flex\",\"justifyContent\":\"center\"}", true, TextNode.valueOf("1em"), true, HALF_EM);
        assertThat(c.result()).isEqualTo(".x{justify-content:center;}");
        assertRecorded(c, 151);
    }

    @Test
    void flexGapMapWithMapFallback() {
        // BS-G187
        Call c = call(
                "{\"type\":\"flex\"}",
                true,
                json("{\"left\":\"2px\"}"),
                false,
                json("{\"top\":\"7px\",\"left\":\"8px\"}"));
        assertThat(c.result()).isEqualTo(".x{gap:7px 2px;}");
        assertRecorded(c, 152);
    }

    @Test
    void gridFormulaTakesTheFallbackLeft() {
        // BS-G188
        Call c = call(
                "{\"type\":\"grid\",\"columnCount\":2,\"minimumColumnWidth\":\"9rem\"}",
                false,
                null,
                false,
                json("{\"top\":\"7px\",\"left\":\"8px\"}"));
        assertThat(c.result())
                .isEqualTo(
                        ".x{grid-template-columns:repeat(auto-fill, minmax(max(min(9rem, 100%), (100% - (8px * (2 - 1))) /2), 1fr));container-type:inline-size;}");
        assertRecorded(c, 153);
    }

    @Test
    void nothingGivesTheEmptyString() {
        // BS-G189
        Call c = call("{\"type\":\"constrained\"}", false, null, false, HALF_EM);
        assertThat(c.result()).isEmpty();
        assertRecorded(c, 154);
    }

    @Test
    void sanitizeBlockGapValue() {
        // BS-G192: [input, output] pairs
        JsonNode pairs = ReaderItems.callResult("block", 157);
        assertThat(pairs.size()).isEqualTo(12);
        for (JsonNode pair : pairs) {
            JsonNode out = GapValues.sanitize(pair.get(0));
            assertThat(out == null ? NullNode.getInstance() : out)
                    .as(pair.get(0).toString())
                    .isEqualTo(pair.get(1));
        }
    }

    @Test
    void presetGapConversion() {
        assertThat(GapValues.toCss("var:preset|spacing|aB")).isEqualTo("var(--wp--preset--spacing--a-b)");
        assertThat(GapValues.toCss("x var:preset|spacing|a|50")).isEqualTo("var(--wp--preset--spacing--50)");
        assertThat(GapValues.toCss("2rem")).isEqualTo("2rem");
    }
}
