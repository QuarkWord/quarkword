package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.blocksrender.runtime.Bounded.bounded;

import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsHarness;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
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

    // Task 2: the wrapper path on many, long and deeply nested inputs. The exact outputs are WordPress's, recorded
    // through the parity driver's supports_render on the same inputs (theme qwclassic): length and MD5 of the html.

    /** 10,000 extra attributes on one wrapper, printed in the caller's order. */
    @Test
    void tenThousandExtraAttributes() {
        Map<String, Object> extra = new LinkedHashMap<>();
        for (int i = 0; i < 10_000; i++) {
            extra.put("data-" + i, "v" + i);
        }
        String html = bounded(
                "10,000 extras", 180_000, () -> SupportsHarness.doBlocksWithExtra("<!-- wp:qw/dyn /-->", extra));
        assertThat(html)
                .hasSize(177_815)
                .startsWith("<div class=\"wp-block-qw-dyn\" data-0=\"v0\" data-1=\"v1\"")
                .endsWith("data-9999=\"v9999\"></div>");
        assertThat(md5(html)).isEqualTo("a660f38e3f56f7910918b4a5cc5cf132");
    }

    /** A 1 MB className of 100,000 copies of one token: the merge keeps the first and stays linear. */
    @Test
    void megabyteClassNameOfDuplicateTokens() {
        String markup = "<!-- wp:qw/dyn {\"className\":\"" + "abcdefghi ".repeat(100_000) + "\"} /-->";
        String html = bounded("1 MB className", markup.length(), () -> SupportsHarness.doBlocks(markup));
        assertThat(html).isEqualTo("<div class=\"abcdefghi wp-block-qw-dyn\"></div>");
        assertThat(md5(html)).isEqualTo("7db1e360ba6bbe38e60972b74021acb5");
    }

    /** Extras with 1 MB values: a data attribute full of characters to escape, a 1 MB class list, a 1 MB style. */
    @Test
    void megabyteExtraValues() {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("data-x", "x\"<&>'".repeat(1_000_000 / 6));
        extra.put("class", "ab ".repeat(1_000_000 / 3));
        extra.put("style", "color:red;".repeat(100_000));
        String html = bounded(
                "1 MB extras", 3_000_000, () -> SupportsHarness.doBlocksWithExtra("<!-- wp:qw/dyn /-->", extra));
        assertThat(html)
                .hasSize(5_333_372)
                .startsWith("<div style=\"color:red;color:red;")
                .contains("\" class=\"ab wp-block-qw-dyn\" data-x=\"x&quot;&lt;&amp;&gt;&#039;x&quot;")
                .endsWith("x&quot;&lt;&amp;&gt;&#039;\"></div>");
        assertThat(md5(html)).isEqualTo("b3a5823be9aca01c5c27b8ed73f6d9e5");
    }

    /** 64 nested dynamic blocks, each writing its own wrapper and restoring the parent's. */
    @Test
    void sixtyFourNestedWrappers() {
        StringBuilder markup = new StringBuilder();
        for (int i = 0; i < 64; i++) {
            markup.append("<!-- wp:qw/dyn {\"className\":\"c")
                    .append(i)
                    .append("\",\"anchor\":\"a")
                    .append(i)
                    .append("\"} -->");
        }
        markup.append("<!-- wp:qw/dyn {\"className\":\"leaf\"} /-->");
        markup.append("<!-- /wp:qw/dyn -->".repeat(64));
        String in = markup.toString();
        String html = bounded("64 nested wrappers", in.length(), () -> SupportsHarness.doBlocks(in));
        assertThat(html)
                .hasSize(3_092)
                .startsWith("<div class=\"c0 wp-block-qw-dyn\" id=\"a0\"><div class=\"c1 wp-block-qw-dyn\" id=\"a1\">")
                .contains(
                        "<div class=\"c63 wp-block-qw-dyn\" id=\"a63\"><div class=\"leaf wp-block-qw-dyn\"></div></div>")
                .endsWith("</div></div></div>");
        assertThat(md5(html)).isEqualTo("93cc83dd4bff5d9db78a8d0531536fc9");
        ScopeAccess.run(() -> {
            assertThat(SupportsHarness.WRAPPER.attributes()).isEmpty();
            return null;
        });
    }

    // Task 3: the font-size rewrite and the inline note markers on large inputs. The exact outputs are WordPress's,
    // recorded through the parity driver's supports_render and supports_call on theme block, except where WordPress's
    // own output is its many-marker defect (README D17): there every marker is unwrapped.

    private static final String FLUID_2REM = "clamp(1.25rem, 1.25rem + ((1vw - 0.2rem) * 1.364), 2rem)";

    private static String fontSizeParagraph(String size, String html) {
        return "<!-- wp:paragraph {\"style\":{\"typography\":{\"fontSize\":\"" + size + "\"}}} -->" + html
                + "<!-- /wp:paragraph -->";
    }

    /** 1 MB of {@code font-size:} occurrences of which only the last matches; then 66,667 matching ones. */
    @Test
    void manyFontSizeOccurrences() {
        String scan = fontSizeParagraph("2rem", "<p>" + "font-size:".repeat(100_000) + "2rem</p>");
        assertThat(bounded(
                        "100,000 font-size occurrences",
                        scan.length(),
                        () -> SupportsPipelines.doBlocks("block", scan)))
                .isEqualTo("<p class=\"wp-block-paragraph\">" + "font-size:".repeat(99_999) + "font-size:" + FLUID_2REM
                        + ";</p>");
        String many = fontSizeParagraph("2rem", "<p style=\"x\">" + "font-size:2rem;".repeat(66_667) + "</p>");
        String html =
                bounded("66,667 matching occurrences", many.length(), () -> SupportsPipelines.doBlocks("block", many));
        assertThat(html)
                .startsWith("<p class=\"wp-block-paragraph\" style=\"x\">font-size:" + FLUID_2REM + ";font-size:2rem;");
        assertThat(md5(html)).isEqualTo("989395082d557e59a89cbed0a47a5e9f");
    }

    /** A 1 MB custom size and a size of 10,000 digits: WordPress leaves both as they are. */
    @Test
    void hugeCustomSizes() {
        String custom = "2".repeat(1_000_000) + "px";
        String in = fontSizeParagraph(custom, "<p style=\"font-size:" + custom + "\">x</p>");
        String html = bounded("1 MB custom size", in.length(), () -> SupportsPipelines.doBlocks("block", in));
        assertThat(html).isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:" + custom + "\">x</p>");
        assertThat(md5(html)).isEqualTo("abf671cea03c98e3e70d250c292713c4");
        DefaultFluidTypography fluid =
                new DefaultFluidTypography(ThemeFixture.load("block").globalSettings());
        for (String digits : new String[] {"1".repeat(10_000) + "px", "0." + "1".repeat(10_000) + "rem"}) {
            ObjectNode preset = SupportTestBlocks.object("{}");
            preset.put("size", digits);
            assertThat(bounded(
                            "10,000-digit size",
                            digits.length(),
                            () -> ScopeAccess.run(() -> fluid.fontSizeValue(preset, NullNode.getInstance()))))
                    .contains(digits);
        }
    }

    /** 10,000 sibling and 10,000 nested notes, and 1 MB of text that holds {@code wp-note} and no mark. */
    @Test
    void manyNoteMarkers() {
        String marker = "<mark class=\"wp-note\">a</mark>";
        String siblings = marker.repeat(10_000);
        assertThat(bounded("10,000 sibling notes", siblings.length(), () -> InlineNoteMarkersFilter.strip(siblings)))
                .isEqualTo("a".repeat(10_000));
        String nested = "<mark class=\"wp-note\">".repeat(10_000) + "a" + "</mark>".repeat(10_000);
        assertThat(bounded("10,000 nested notes", nested.length(), () -> InlineNoteMarkersFilter.strip(nested)))
                .isEqualTo("a");
        String text = "wp-note ".repeat(131_072);
        assertThat(bounded("1 MB of wp-note text", text.length(), () -> InlineNoteMarkersFilter.strip(text)))
                .isSameAs(text);
        String users = "<mark>a</mark>".repeat(10_000) + "<mark class=\"wp-note\">b</mark>";
        assertThat(bounded(
                        "10,000 user marks and one note", users.length(), () -> InlineNoteMarkersFilter.strip(users)))
                .isEqualTo("<mark>a</mark>".repeat(10_000) + "b");
    }

    private static String md5(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
