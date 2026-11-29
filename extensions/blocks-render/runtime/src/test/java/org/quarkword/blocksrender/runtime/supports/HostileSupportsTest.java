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
import org.quarkword.blocksrender.runtime.supports.wrapper.TypographySupport;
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

    // Task 4: the colour, typography, border, spacing and dimensions supports on wide and long style values. The
    // exact outputs are WordPress's, recorded through the parity driver's supports_render on theme block.

    /** A border object with 10,000 keys besides the four sides: only the sides and the shorthand are read. */
    @Test
    void manyBorderKeys() {
        StringBuilder in = new StringBuilder("<!-- wp:qw/all {\"style\":{\"border\":{");
        for (int i = 0; i < 10_000; i++) {
            in.append("\"s").append(i).append("\":{\"width\":\"1px\",\"color\":\"red\"},");
        }
        in.append("\"top\":{\"width\":\"2px\"},\"radius\":\"3px\"}}} /-->");
        String markup = in.toString();
        assertThat(bounded("10,000 border keys", markup.length(), () -> SupportsPipelines.doBlocks("block", markup)))
                .isEqualTo("<div style=\"border-radius:3px;border-top-width:2px\" class=\"wp-block-qw-all\"></div>");
    }

    /**
     * 1 MB colour values: a 500 KB text colour slug (a 750 KB class once kebab-cased), a 1 MB custom background and a
     * 1 MB gradient. WordPress drops the gradient declaration, because its sanitiser's regular expressions give up on
     * a value that long (lib-wp-kses difference 3: CSS of any size is processed); QuarkWord keeps it, in the place a
     * 1 KB one takes in WordPress's output, and everything else is WordPress's (length and MD5 of its page without
     * the gradient).
     */
    @Test
    void megabyteColourValues() {
        String background = "#" + "abcdef".repeat(166_667);
        String gradient = "linear-gradient(" + "red,".repeat(250_000) + "blue)";
        String markup = "<!-- wp:qw/all {\"textColor\":\"" + "aB".repeat(250_000)
                + "\",\"style\":{\"color\":{\"background\":\"" + background + "\",\"gradient\":\"" + gradient
                + "\"}}} /-->";
        String html = bounded("1 MB colour values", markup.length(), () -> SupportsPipelines.doBlocks("block", markup));
        String withoutGradient =
                "<div style=\"background-color:" + background + "\" class=\"wp-block-qw-all has-text-color has-"
                        + "a-b".repeat(250_000) + "-color has-background\"></div>";
        assertThat(withoutGradient).hasSize(1_750_105);
        assertThat(md5(withoutGradient)).isEqualTo("12f40c03a14979693812eccc7dd762aa");
        assertThat(html)
                .isEqualTo(withoutGradient.replace(
                        "background-color:" + background,
                        "background-color:" + background + ";background:" + gradient));
        // the 1 KB neighbour is WordPress's exactly
        String small = "<!-- wp:qw/all {\"textColor\":\"aB\",\"style\":{\"color\":{\"background\":\"#abcdef\","
                + "\"gradient\":\"linear-gradient(" + "red,".repeat(250) + "blue)\"}}} /-->";
        assertThat(SupportsPipelines.doBlocks("block", small))
                .isEqualTo("<div style=\"background-color:#abcdef;background:linear-gradient(" + "red,".repeat(250)
                        + "blue)\" class=\"wp-block-qw-all has-text-color has-a-b-color has-background\"></div>");
    }

    /**
     * A 1 MB legacy font-family preset and a 500 KB text-decoration preset of 250,000 bars: the slug after the last
     * bar is read. WordPress's sanitiser drops a {@code var()} declaration of about 8 KB or more (lib-wp-kses
     * difference 3); QuarkWord keeps the 1.5 MB one. The text-decoration part and the 2 KB neighbour are WordPress's.
     */
    @Test
    void megabyteTypographyPresets() {
        String markup = "<!-- wp:qw/all {\"style\":{\"typography\":{\"fontFamily\":\"var:preset|font-family|"
                + "xY".repeat(500_000) + "\",\"textDecoration\":\"var:preset|text-decoration|" + "q|".repeat(250_000)
                + "end\"}}} /-->";
        assertThat(bounded(
                        "1 MB typography presets", markup.length(), () -> SupportsPipelines.doBlocks("block", markup)))
                .isEqualTo(
                        "<div style=\"font-family:var(--wp--preset--font-family--" + "x-y".repeat(500_000)
                                + ");text-decoration:var(--wp--preset--text-decoration--end)\" class=\"wp-block-qw-all\"></div>");
        String small = "<!-- wp:qw/all {\"style\":{\"typography\":{\"fontFamily\":\"var:preset|font-family|"
                + "xY".repeat(1000) + "\"}}} /-->";
        assertThat(SupportsPipelines.doBlocks("block", small))
                .isEqualTo("<div style=\"font-family:var(--wp--preset--font-family--" + "x-y".repeat(1000)
                        + ")\" class=\"wp-block-qw-all\"></div>");
        assertThat(bounded(
                        "1 MB preset value",
                        1_000_023,
                        () -> TypographySupport.presetInlineValue(
                                "var:preset|font-family|" + "xY".repeat(500_000), "font-family")))
                .hasSize("var(--wp--preset--font-family--);".length() + 1_500_000);
    }

    // Task 5: the layout support and the classic group and image fix-ups

    private static final String LAYOUT_P = "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->";

    /**
     * 1,023 nested groups, each with its own constrained layout, around a paragraph (the parser's 1,024 levels): every
     * level gets its classes and its three rules, children before parents, on theme {@code block} and, with the inner
     * container at every level, on {@code classic}. Each level's filters see that level's whole HTML, so the size unit
     * is the sum of the nested outputs. Lengths and MD5s are WordPress's.
     */
    @Test
    void deeplyNestedLayoutGroups() {
        int depth = 1023;
        StringBuilder in = new StringBuilder();
        for (int i = 1; i <= depth; i++) {
            in.append("<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"")
                    .append(i)
                    .append("px\"}} --><div class=\"wp-block-group\">");
        }
        in.append(LAYOUT_P).append("</div><!-- /wp:group -->".repeat(depth));
        String markup = in.toString();
        long copied = (long) markup.length() * depth / 2;
        SupportsPipelines.Rendered block =
                bounded("1,023 nested layout groups", copied, () -> SupportsPipelines.render("block", markup));
        assertThat(block.html()).hasSize(158_600);
        assertThat(md5(block.html())).isEqualTo("5debaaa444ca87bc6c35429fe6d66ce7");
        assertThat(block.css()).hasSize(330_261);
        assertThat(md5(block.css())).isEqualTo("358357dc8932d3243cbf8852b597fe6f");
        SupportsPipelines.Rendered classic =
                bounded("1,023 nested classic groups", copied, () -> SupportsPipelines.render("classic", markup));
        assertThat(classic.html()).hasSize(191_336);
        assertThat(md5(classic.html())).isEqualTo("40141459b2d5976876f0484f8f9b1910");
        assertThat(md5(classic.css())).isEqualTo("d6c8ee7b0aed97ae56e55305ef73b560");
    }

    /** 10,000 sibling flex groups with distinct gaps: one class and one stored rule each, as WordPress gives them. */
    @Test
    void tenThousandSiblingFlexGroups() {
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            in.append("<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":\"")
                    .append(i)
                    .append("px\"}},\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\">")
                    .append(LAYOUT_P)
                    .append("</div><!-- /wp:group -->");
        }
        String markup = in.toString();
        SupportsPipelines.Rendered out =
                bounded("10,000 sibling flex groups", markup.length(), () -> SupportsPipelines.render("block", markup));
        // one stored rule per group
        assertThat(out.css().chars().filter(ch -> ch == '{').count()).isEqualTo(10_000);
        assertThat(out.html()).hasSize(1_570_000);
        assertThat(md5(out.html())).isEqualTo("cc01dbd109e2ac4364f65accefe3b08f");
        assertThat(out.css()).hasSize(558_890);
        assertThat(md5(out.css())).isEqualTo("e3c4b0d5f47859a317839ba9e3ebafc3");
    }

    /**
     * 10,000 sibling vertical flex groups with a centred justification and distinct gaps: the everyday Stack shape, whose
     * class values repeat across blocks. WordPress's length and MD5.
     */
    @Test
    void tenThousandSiblingStacks() {
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            in.append("<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":\"")
                    .append(i)
                    .append(
                            "px\"}},\"layout\":{\"type\":\"flex\",\"justifyContent\":\"center\",\"orientation\":\"vertical\"}} --><div class=\"wp-block-group\">")
                    .append(LAYOUT_P)
                    .append("</div><!-- /wp:group -->");
        }
        String markup = in.toString();
        SupportsPipelines.Rendered out =
                bounded("10,000 sibling stacks", markup.length(), () -> SupportsPipelines.render("block", markup));
        assertThat(out.html()).hasSize(2_010_000);
        assertThat(md5(out.html())).isEqualTo("6255ffcfc5d3c30ec87c840859dcf210");
        assertThat(out.css()).hasSize(968_890);
        assertThat(md5(out.css())).isEqualTo("a1f7fea8e644343f2cef301bc2eaea2c");
    }

    /** A 1 MB {@code justifyContent}: sanitize_title keeps 200 characters of it; no CSS for an unknown value. */
    @Test
    void megabyteJustifyContent() {
        String markup = "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"justifyContent\":\"" + "aB ".repeat(350_000)
                + "\"}} --><div class=\"wp-block-group\">" + LAYOUT_P + "</div><!-- /wp:group -->";
        SupportsPipelines.Rendered out =
                bounded("1 MB justifyContent", markup.length(), () -> SupportsPipelines.render("block", markup));
        assertThat(out.html()).hasSize(340);
        assertThat(md5(out.html())).isEqualTo("c7c7c44d98e10824d404bb7f27cdfab6");
        assertThat(out.css()).isEmpty();
    }

    /** A first chunk of 100,000 unclosed {@code <div>}s: the inner wrapper scan stays linear; WordPress's bytes. */
    @Test
    void hundredThousandUnclosedDivsInTheFirstChunk() {
        String markup =
                "<!-- wp:acme/box --><div class=\"q\">" + "<div>".repeat(100_000) + LAYOUT_P + "<!-- /wp:acme/box -->";
        String html =
                bounded("100,000 unclosed divs", markup.length(), () -> SupportsPipelines.doBlocks("block", markup));
        assertThat(html).hasSize(500_135);
        assertThat(md5(html)).isEqualTo("4f0ed5acc3c61c53eb4cb7e6a4293f95");
        assertThat(html)
                .startsWith(
                        "<div class=\"wp-block-acme-box\"><div class=\"q is-layout-flow wp-block-acme-box-is-layout-flow\"><div>");
    }

    /**
     * A 1 MB classic group without its closing tag: nothing is wrapped and the moved layout classes are lost, as
     * WordPress does up to 999,996 bytes after the opener (its exact bytes); from 999,997 bytes WordPress's expression
     * gives up and its page is empty (README D26), QuarkWord's stays the same shape.
     */
    @Test
    void megabyteGroupWithoutItsClosingTag() {
        String open = "<!-- wp:group --><div class=\"wp-block-group\">";
        for (int size : new int[] {999_996, 999_997}) {
            String markup = open + "x".repeat(size) + "<!-- /wp:group -->";
            String html = bounded(
                    "unclosed group " + size, markup.length(), () -> SupportsPipelines.doBlocks("classic", markup));
            assertThat(html).isEqualTo("<div class=\"wp-block-group\">" + "x".repeat(size));
        }
        // a line feed per kilobyte gives the wrap expression a line start at every line and a closer it cannot use:
        // still one linear scan here, where WordPress gives up again (an empty page, README D26)
        String lines = open + ("x".repeat(1023) + "\n").repeat(1024) + "</div>x<!-- /wp:group -->";
        String html = bounded(
                "unclosed group, 1,024 lines", lines.length(), () -> SupportsPipelines.doBlocks("classic", lines));
        assertThat(html)
                .isEqualTo("<div class=\"wp-block-group\">" + ("x".repeat(1023) + "\n").repeat(1024) + "</div>x");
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
