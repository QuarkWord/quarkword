package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.PhpJsonEncode;

/**
 * PHP's {@code json_encode} with {@code JSON_HEX_TAG} and {@code JSON_UNESCAPED_SLASHES}, alone and together, as the
 * dropdown scripts of WordPress's archives and categories blocks encode their arguments. Every expected text was
 * written by php 8.4 for {@code json_decode(<the same JSON>, true)}, so an empty object is an empty array.
 */
class JsonEncodeFlagsTest {

    /** The values php encoded, in its order. */
    private static final List<String> VALUES = List.of(
            "[\"wp-block-archives-1\",\"http://wp.test\"]",
            "\"</script><!--\"",
            "\"a/b\\\\c\\\"d\"",
            "\"\u00e9\u20ac\ud83d\ude00\"",
            "\"<>&'\\\"\"",
            "{\"k/<\":\">\"}",
            "\"\\u0001\\u001f\u007f\"",
            "1.5",
            "[]",
            "{}");

    @Test
    void defaultFlags() {
        assertThat(encoded(false, false))
                .containsExactly(
                        "[\"wp-block-archives-1\",\"http:\\/\\/wp.test\"]",
                        "\"<\\/script><!--\"",
                        "\"a\\/b\\\\c\\\"d\"",
                        "\"\\u00e9\\u20ac\\ud83d\\ude00\"",
                        "\"<>&'\\\"\"",
                        "{\"k\\/<\":\">\"}",
                        "\"\\u0001\\u001f\u007f\"",
                        "1.5",
                        "[]",
                        "[]");
    }

    @Test
    void hexTag() {
        assertThat(encoded(true, false))
                .containsExactly(
                        "[\"wp-block-archives-1\",\"http:\\/\\/wp.test\"]",
                        "\"\\u003C\\/script\\u003E\\u003C!--\"",
                        "\"a\\/b\\\\c\\\"d\"",
                        "\"\\u00e9\\u20ac\\ud83d\\ude00\"",
                        "\"\\u003C\\u003E&'\\\"\"",
                        "{\"k\\/\\u003C\":\"\\u003E\"}",
                        "\"\\u0001\\u001f\u007f\"",
                        "1.5",
                        "[]",
                        "[]");
    }

    @Test
    void unescapedSlashes() {
        assertThat(encoded(false, true))
                .containsExactly(
                        "[\"wp-block-archives-1\",\"http://wp.test\"]",
                        "\"</script><!--\"",
                        "\"a/b\\\\c\\\"d\"",
                        "\"\\u00e9\\u20ac\\ud83d\\ude00\"",
                        "\"<>&'\\\"\"",
                        "{\"k/<\":\">\"}",
                        "\"\\u0001\\u001f\u007f\"",
                        "1.5",
                        "[]",
                        "[]");
    }

    @Test
    void hexTagAndUnescapedSlashes() {
        assertThat(encoded(true, true))
                .containsExactly(
                        "[\"wp-block-archives-1\",\"http://wp.test\"]",
                        "\"\\u003C/script\\u003E\\u003C!--\"",
                        "\"a/b\\\\c\\\"d\"",
                        "\"\\u00e9\\u20ac\\ud83d\\ude00\"",
                        "\"\\u003C\\u003E&'\\\"\"",
                        "{\"k/\\u003C\":\"\\u003E\"}",
                        "\"\\u0001\\u001f\u007f\"",
                        "1.5",
                        "[]",
                        "[]");
        // php: an infinity cannot be encoded, whatever the flags
        assertThat(PhpJsonEncode.tryEncode(TestBlocks.json("[1e400]", JsonNode.class), true, true))
                .isEmpty();
    }

    private static List<String> encoded(boolean hexTag, boolean unescapedSlashes) {
        return VALUES.stream()
                .map(text -> PhpJsonEncode.tryEncode(TestBlocks.json(text, JsonNode.class), hexTag, unescapedSlashes)
                        .orElseThrow())
                .toList();
    }
}
