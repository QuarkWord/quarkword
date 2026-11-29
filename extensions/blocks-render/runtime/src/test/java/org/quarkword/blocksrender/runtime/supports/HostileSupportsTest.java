package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.blocksrender.runtime.Bounded.bounded;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.lib.phpserialize.PhpArray;
import org.quarkword.lib.phpserialize.PhpSerialize;
import org.quarkword.lib.wpblocks.Block;

/**
 * Hostile inputs for the block supports (R14): each task adds its own methods, every one through
 * {@code Bounded.bounded} (10 seconds, {@code 200 * size + 10 MB}); the size unit is one character of input unless a
 * method says otherwise.
 */
class HostileSupportsTest {

    // Task 1: the parsed-block hashes on deep, wide and heavy trees

    /**
     * A tree 1,024 blocks deep (the parser's limit): PHP's array, its JSON and the id WordPress gives it ({@code
     * json_encode} fails past 512 nested containers and {@code wp_unique_id_from_values} hashes {@code false} as the
     * empty string); the presets class is pinned at 256 blocks deep, where the tree also sits exactly at the JSON
     * depth limit. Every expected value is WordPress's (recorded through the parity driver's {@code supports_call}).
     */
    @Test
    void deepTreeHashes() {
        String markup = deepMarkup(1023);
        Block block = ParsedBlockHashTest.parsed(markup);
        assertThat(depth(block)).isEqualTo(1024);
        PhpArray php = bounded("1024-deep toPhp", markup.length(), () -> ParsedBlocks.toPhp(block));
        assertThat(php.size()).isEqualTo(5);
        ObjectNode json = bounded("1024-deep toJson", markup.length(), () -> ParsedBlocks.toJson(block));
        assertThat(json.get("innerBlocks")).hasSize(1);
        assertThat(bounded("1024-deep id", markup.length(), () -> WpIds.fromValues(json, "p-")))
                .isEqualTo("p-d41d8cd9");

        String half = deepMarkup(511);
        Block halfBlock = ParsedBlockHashTest.parsed(half);
        // the presets class of a tree this deep is WordPress's wp-settings-a94e64b4a1f0bac2525e699f9b1c165c (and
        // wp-settings-93fbe6cc17fc848209f87d0bd1993ff7 at 1,024); PHP's serialize() of it overflows a 1 MB thread
        // stack in lib-php-serialize's writer, so the class is pinned at 256 blocks deep below
        assertThat(bounded("512-deep id", half.length(), () -> WpIds.fromValues(ParsedBlocks.toJson(halfBlock), "p-")))
                .isEqualTo("p-d41d8cd9");

        String quarter = deepMarkup(255);
        Block quarterBlock = ParsedBlockHashTest.parsed(quarter);
        assertThat(bounded("256-deep presets class", quarter.length(), () -> ParsedBlocks.presetsClass(quarterBlock)))
                .isEqualTo("wp-settings-3e4fde134101c95708984b55cb175fd8");
        assertThat(bounded(
                        "256-deep id",
                        quarter.length(),
                        () -> WpIds.fromValues(ParsedBlocks.toJson(quarterBlock), "p-")))
                .isEqualTo("p-f929ec25");
    }

    private static String deepMarkup(int groups) {
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < groups; i++) {
            in.append("<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} --><div>");
        }
        in.append("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
        for (int i = 0; i < groups; i++) {
            in.append("</div><!-- /wp:group -->");
        }
        return in.toString();
    }

    /** 10,000 sibling blocks inside one group. */
    @Test
    void wideTreeHashes() {
        int siblings = 10_000;
        StringBuilder in = new StringBuilder("<!-- wp:group --><div>");
        for (int i = 0; i < siblings; i++) {
            in.append("<!-- wp:paragraph {\"n\":").append(i).append("} --><p>x</p><!-- /wp:paragraph -->");
        }
        in.append("</div><!-- /wp:group -->");
        String markup = in.toString();
        Block block = ParsedBlockHashTest.parsed(markup);
        assertThat(block.innerBlocks()).hasSize(siblings);
        byte[] serialized = bounded(
                "10k siblings serialize", markup.length(), () -> PhpSerialize.serialize(ParsedBlocks.toPhp(block)));
        assertThat(new String(serialized, StandardCharsets.UTF_8))
                .contains("s:11:\"innerBlocks\";a:10000:{")
                .contains("s:1:\"n\";i:9999;");
        assertThat(bounded("10k siblings presets class", markup.length(), () -> ParsedBlocks.presetsClass(block)))
                .isEqualTo("wp-settings-0eac4d981d0aa66ff71b6c0b7358950c");
        ObjectNode json = bounded("10k siblings JSON node", markup.length(), () -> ParsedBlocks.toJson(block));
        assertThat(json.get("innerBlocks")).hasSize(siblings);
        assertThat(json.get("innerContent")).hasSize(siblings + 2);
        assertThat(bounded("10k siblings id", markup.length(), () -> WpIds.fromValues(json, "p-")))
                .isEqualTo("p-fe64ffd4");
    }

    /** A 1 MB attribute string, with the bytes the encoders escape, through both hashes. */
    @Test
    void megabyteAttributeHashes() {
        int size = 1_000_000;
        String text = "é/\"\\ab".repeat(size / 6);
        ObjectNode attrs = SupportTestBlocks.object("{}");
        attrs.put("css", text);
        Block block = Block.builder("core/paragraph")
                .attributes(attrs)
                .text("<p>x</p>")
                .build();
        String presets = bounded("1 MB attribute presets class", text.length(), () -> ParsedBlocks.presetsClass(block));
        assertThat(presets).isEqualTo("wp-settings-5e3fd666114c84eaf8c2d0b6c0981bc8");
        // the serialization counts UTF-8 bytes: the two-byte e-acute makes the string longer than its characters
        byte[] serialized = bounded(
                "1 MB attribute serialize", text.length(), () -> PhpSerialize.serialize(ParsedBlocks.toPhp(block)));
        assertThat(new String(serialized, StandardCharsets.UTF_8))
                .contains("s:3:\"css\";s:" + text.getBytes(StandardCharsets.UTF_8).length + ":\"");
        // the JSON escapes every e-acute as six characters and the slash, quote and backslash as two each
        String json =
                bounded("1 MB attribute JSON", text.length(), () -> PhpJsonEncode.encode(ParsedBlocks.toJson(block)));
        assertThat(json).contains("\"css\":\"" + "\\u00e9\\/\\\"\\\\ab".repeat(size / 6) + "\"");
        assertThat(bounded(
                        "1 MB attribute id", text.length(), () -> WpIds.fromValues(ParsedBlocks.toJson(block), "p-")))
                .isEqualTo("p-57ec914e");
    }

    private static int depth(Block block) {
        int deepest = 0;
        for (Block child : block.innerBlocks()) {
            deepest = Math.max(deepest, depth(child));
        }
        return 1 + deepest;
    }
}
