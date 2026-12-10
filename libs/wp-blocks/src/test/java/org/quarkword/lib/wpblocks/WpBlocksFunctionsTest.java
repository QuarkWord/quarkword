package org.quarkword.lib.wpblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.Test;

class WpBlocksFunctionsTest {

    @Test
    void hasBlocksIsWordPressesSubstringTest() { // D18
        assertThat(WpBlocks.hasBlocks("<!-- wp:Bad -->x")).isTrue();
        assertThat(WpBlocks.hasBlocks("<!-- wp:1a /-->")).isTrue();
        assertThat(WpBlocks.hasBlocks("<!-- wp:a/b/c /-->")).isTrue();
        assertThat(WpBlocks.hasBlocks("<!-- wp:a/-->")).isTrue();
        assertThat(WpBlocks.hasBlocks("text <!-- wp: only")).isTrue();
        assertThat(WpBlocks.hasBlocks("<!-- wp:a {\"k\":")).isTrue();
        assertThat(WpBlocks.hasBlocks("<!--\twp:a /-->")).isFalse();
        assertThat(WpBlocks.hasBlocks("<!--\fwp:a\f/-->")).isFalse();
        assertThat(WpBlocks.hasBlocks("<!-- /wp:a -->")).isFalse();
        assertThat(WpBlocks.hasBlocks("<!-- /wp:a /-->")).isFalse();
        assertThat(WpBlocks.hasBlocks("<p>x</p>")).isFalse();
        assertThat(WpBlocks.hasBlocks("")).isFalse();
    }

    @Test
    void hasBlockLooksForTheQualifiedOrTheShortOpener() {
        String doc = "<!-- wp:paragraph {\"a\":1} -->x<!-- /wp:paragraph --><!-- wp:acme/hero /-->"
                + "<!-- wp:core/quote -->q<!-- /wp:core/quote -->";
        assertThat(WpBlocks.hasBlock(doc, "core/paragraph")).isTrue();
        assertThat(WpBlocks.hasBlock(doc, "paragraph")).isTrue();
        assertThat(WpBlocks.hasBlock(doc, "acme/hero")).isTrue();
        assertThat(WpBlocks.hasBlock(doc, "core/quote")).isTrue();
        assertThat(WpBlocks.hasBlock(doc, "quote")).isTrue();
        assertThat(WpBlocks.hasBlock(doc, "a")).isFalse();
        assertThat(WpBlocks.hasBlock(doc, "core/a")).isFalse();
        assertThat(WpBlocks.hasBlock("<!-- wp:a {\"x\":1e400} /-->", "a")).isTrue();
        assertThat(WpBlocks.hasBlock("<!--\twp:a /-->", "a")).isFalse();
        assertThat(WpBlocks.hasBlock("x<!-- /wp:a -->y<!-- wp:b /-->z", "a")).isFalse();
    }

    @Test
    void hasBlockComparesNamesExactly() { // Review Focus 5
        String doc = "<!-- wp:paragraph -->x<!-- /wp:paragraph -->";
        assertThat(WpBlocks.hasBlock(doc, "Paragraph")).isFalse();
        assertThat(WpBlocks.hasBlock(doc, "paragraph ")).isFalse();
        assertThat(WpBlocks.hasBlock(doc, "para")).isFalse();
        assertThat(WpBlocks.hasBlock(doc, "paragraph")).isTrue();
    }

    @Test
    void stripCoreNamespaceDropsOnlyCore() {
        assertThat(WpBlocks.stripCoreNamespace("core/paragraph")).isEqualTo("paragraph");
        assertThat(WpBlocks.stripCoreNamespace("acme/hero")).isEqualTo("acme/hero");
        assertThat(WpBlocks.stripCoreNamespace("paragraph")).isEqualTo("paragraph");
        assertThat(WpBlocks.stripCoreNamespace("core/")).isEmpty();
        assertThat(WpBlocks.stripCoreNamespace("Core/x")).isEqualTo("Core/x");
        assertThatThrownBy(() -> WpBlocks.stripCoreNamespace(null)).isInstanceOf(NullPointerException.class);
    }

    /** Values of PHP 8.4's {@code json_decode(text, true)} for the same texts. */
    @Test
    void decodeJsonAsPhpDecodes() {
        JsonNode list = WpBlocks.decodeJson(" [1, 2.0, 12345678901234567890, -0.0, true] ")
                .orElseThrow();
        assertThat(list.get(0).isInt()).isTrue();
        assertThat(list.get(1).isDouble()).isTrue();
        assertThat(list.get(2).isDouble()).isTrue();
        assertThat(list.get(2).doubleValue()).isEqualTo(1.2345678901234567e19);
        assertThat(list.get(3).doubleValue()).isEqualTo(-0.0);
        assertThat(list.get(4).booleanValue()).isTrue();
        // a repeated key keeps its first place and takes the last value
        assertThat(WpBlocks.decodeJson("{\"a\":1,\"b\":2,\"a\":3}")
                        .orElseThrow()
                        .toString())
                .isEqualTo("{\"a\":3,\"b\":2}");
        assertThat(WpBlocks.decodeJson("[\"\\ud83d\\ude00\"]")
                        .orElseThrow()
                        .get(0)
                        .textValue())
                .isEqualTo("\ud83d\ude00");
        assertThat(WpBlocks.decodeJson("\"s\"").orElseThrow().textValue()).isEqualTo("s");
        assertThat(WpBlocks.decodeJson("\t{}\n").orElseThrow().isObject()).isTrue();
        assertThat(WpBlocks.decodeJson("{\"a\":1e400}").orElseThrow().get("a").doubleValue())
                .isEqualTo(Double.POSITIVE_INFINITY);
        // PHP's null: not one document, a lone surrogate escape, and the document null itself
        for (String text : List.of("null", " ", "", "[1] x", "01", "[1,]", "[\"\\ud800\"]", "{\"\\udc00\":1}")) {
            assertThat(WpBlocks.decodeJson(text)).as(text).isEmpty();
        }
        assertThatThrownBy(() -> WpBlocks.decodeJson(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void decodeJsonHasNoLengthLimit() {
        // like PHP: a five-megabyte string, and a million-digit integer read as the nearest double (infinite)
        String text = "a".repeat(5 << 20);
        assertThat(WpBlocks.decodeJson("[\"" + text + "\"]")
                        .orElseThrow()
                        .get(0)
                        .textValue())
                .isEqualTo(text);
        JsonNode big = WpBlocks.decodeJson("[" + "9".repeat(1_000_000) + "]")
                .orElseThrow()
                .get(0);
        assertThat(big.isDouble()).isTrue();
        assertThat(big.doubleValue()).isEqualTo(Double.POSITIVE_INFINITY);
    }

    @Test
    void decodeJsonNestsAsDeepAsPhp() {
        // PHP's default depth of 512 takes 511 nested lists and refuses 512
        assertThat(WpBlocks.decodeJson("[".repeat(511) + "]".repeat(511))).isPresent();
        assertThat(WpBlocks.decodeJson("[".repeat(512) + "]".repeat(512))).isEmpty();
        assertThat(WpBlocks.decodeJson("[".repeat(100_000) + "]".repeat(100_000)))
                .isEmpty();
    }
}
