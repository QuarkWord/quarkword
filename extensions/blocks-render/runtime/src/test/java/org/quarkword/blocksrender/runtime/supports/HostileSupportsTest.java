package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.blocksrender.runtime.Bounded.bounded;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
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
 * Hostile inputs for the block supports, every method through
 * {@code Bounded.bounded} (10 seconds, {@code 200 * size + 10 MB}); the size unit is one character of input unless a
 * method says otherwise.
 */
class HostileSupportsTest {

    // the parsed-block hashes on deep, wide and heavy trees

    /**
     * A tree 1,024 blocks deep (the parser's limit): PHP's array, its JSON and the id WordPress gives it ({@code
     * json_encode} fails past 512 nested containers and {@code wp_unique_id_from_values} hashes {@code false} as the
     * empty string); the presets class (PHP's {@code serialize()}) at 1,024, 512 and 256 blocks deep, where the
     * 256-deep tree also sits exactly at the JSON depth limit. Every expected value is WordPress's (recorded through
     * the parity driver's {@code supports_call}).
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
        assertThat(bounded("1024-deep presets class", markup.length(), () -> ParsedBlocks.presetsClass(block)))
                .isEqualTo("wp-settings-93fbe6cc17fc848209f87d0bd1993ff7");

        String half = deepMarkup(511);
        Block halfBlock = ParsedBlockHashTest.parsed(half);
        assertThat(bounded("512-deep id", half.length(), () -> WpIds.fromValues(ParsedBlocks.toJson(halfBlock), "p-")))
                .isEqualTo("p-d41d8cd9");
        assertThat(bounded("512-deep presets class", half.length(), () -> ParsedBlocks.presetsClass(halfBlock)))
                .isEqualTo("wp-settings-a94e64b4a1f0bac2525e699f9b1c165c");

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

    // the wrapper path on many, long and deeply nested inputs. The exact outputs are WordPress's, recorded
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
        // a small nest first, so the bound measures the 64 wrappers and not the first use of the pipeline
        SupportsHarness.doBlocks("<!-- wp:qw/dyn {\"className\":\"w\",\"anchor\":\"w\"} -->"
                + "<!-- wp:qw/dyn {\"className\":\"leaf\"} /--><!-- /wp:qw/dyn -->");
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

    // the font-size rewrite and the inline note markers on large inputs. The exact outputs are WordPress's,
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

    // the colour, typography, border, spacing and dimensions supports on wide and long style values. The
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

    // the layout support and the classic group and image fix-ups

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

    /**
     * 10,000 sibling flex groups with distinct gaps: one class and one stored rule each, as WordPress gives them. A
     * render of 500 such groups first loads the theme fixture and its pipeline and lets the JIT compile the layout path
     * (see {@link #tenThousandStickyGroups}), so the bound measures the steady per-block work whichever test runs
     * first in the JVM.
     */
    @Test
    void tenThousandSiblingFlexGroups() {
        SupportsPipelines.render("block", flexGroups(500));
        String markup = flexGroups(10_000);
        SupportsPipelines.Rendered out =
                bounded("10,000 sibling flex groups", markup.length(), () -> SupportsPipelines.render("block", markup));
        // one stored rule per group
        assertThat(out.css().chars().filter(ch -> ch == '{').count()).isEqualTo(10_000);
        assertThat(out.html()).hasSize(1_570_000);
        assertThat(md5(out.html())).isEqualTo("cc01dbd109e2ac4364f65accefe3b08f");
        assertThat(out.css()).hasSize(558_890);
        assertThat(md5(out.css())).isEqualTo("e3c4b0d5f47859a317839ba9e3ebafc3");
    }

    /** {@code count} sibling flex groups, each with its own gap. */
    private static String flexGroups(int count) {
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < count; i++) {
            in.append("<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":\"")
                    .append(i)
                    .append("px\"}},\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\">")
                    .append(LAYOUT_P)
                    .append("</div><!-- /wp:group -->");
        }
        return in.toString();
    }

    /**
     * 10,000 sibling vertical flex groups with a centred justification and distinct gaps: the everyday Stack shape,
     * whose class values repeat across blocks. WordPress's length and MD5.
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

    // position, aspect ratio and background on many blocks and megabyte values. The exact outputs are
    // WordPress's, recorded through the parity driver's supports_render.

    /**
     * 10,000 sibling sticky groups with distinct top offsets: one {@code wp-container-N} and one stored rule each on
     * theme {@code block}, the counter and the store growing linearly; on {@code classic} (no sticky) every group still
     * takes a number and nothing is stored. One small render on each theme runs before its bound: it loads the theme
     * fixture and its pipeline and lets the JIT compile the render path, whose allocation differs before and after
     * compilation; the bound measures the steady per-block work.
     */
    @Test
    void tenThousandStickyGroups() {
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            in.append("<!-- wp:group {\"style\":{\"position\":{\"type\":\"sticky\",\"top\":\"")
                    .append(i)
                    .append("px\"}}} --><div class=\"wp-block-group\">")
                    .append("<!-- wp:paragraph --><p>One</p><!-- /wp:paragraph -->")
                    .append("</div><!-- /wp:group -->");
        }
        String markup = in.toString();
        String warmUp = "<!-- wp:group {\"style\":{\"position\":{\"type\":\"sticky\",\"top\":\"1px\"}}} -->"
                + "<div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group -->";
        SupportsPipelines.render("block", warmUp);
        SupportsPipelines.Rendered block =
                bounded("10,000 sticky groups", markup.length(), () -> SupportsPipelines.render("block", markup));
        assertThat(block.css().chars().filter(ch -> ch == '{').count()).isEqualTo(10_000);
        assertThat(block.html()).hasSize(1_528_894);
        assertThat(md5(block.html())).isEqualTo("e1a36a3872de91d77b01cf7725b87e3f");
        assertThat(block.css()).hasSize(1_147_784);
        assertThat(md5(block.css())).isEqualTo("71c031487831b6440b3b59b482cd44d9");
        assertThat(block.html())
                .endsWith("wp-container-10000 is-position-sticky\"><p class=\"wp-block-paragraph\">One</p></div>");
        SupportsPipelines.render("classic", "<!-- wp:paragraph --><p>One</p><!-- /wp:paragraph -->");
        SupportsPipelines.Rendered classic = bounded(
                "10,000 classic sticky groups", markup.length(), () -> SupportsPipelines.render("classic", markup));
        assertThat(classic.html()).hasSize(1_670_000);
        assertThat(md5(classic.html())).isEqualTo("9d88f906175552c235468441014c7c44");
        assertThat(classic.css()).isEmpty();
    }

    /**
     * A background image URL of about 1 MB made of quotes, {@code )} and {@code ;}: the style engine copies it into
     * {@code url('...')} and the tag processor encodes the attribute (style engine README, Security notes), as
     * WordPress does; its 1 KB neighbour too.
     */
    @Test
    void megabyteBackgroundUrlWithQuotes() {
        String piece = "a'b\\\"c)d;e";
        for (Object[] c : new Object[][] {
            {110_000, 2_090_161, "b8a7b1c439080e248ec253f9a75aace1"}, {100, 2_061, "b5b413d4fb0b9e5f26b5f1a14278c657"}
        }) {
            String markup = "<!-- wp:group {\"style\":{\"background\":{\"backgroundImage\":{\"url\":\""
                    + piece.repeat((Integer) c[0])
                    + "\"}}}} --><div class=\"wp-block-group\">x</div><!-- /wp:group -->";
            SupportsPipelines.Rendered out = bounded(
                    "background URL x" + c[0], markup.length(), () -> SupportsPipelines.render("block", markup));
            assertThat(out.html()).hasSize((Integer) c[1]);
            assertThat(md5(out.html())).isEqualTo(c[2]);
            assertThat(out.html()).startsWith("<div style=\"background-image:url(&apos;a&apos;b&quot;c)d;ea&apos;");
            assertThat(out.css()).isEmpty();
        }
    }

    /**
     * A saved {@code style} attribute of 1 MB that does not end in {@code ;}: the background and the aspect ratio
     * append a {@code ;} and their CSS once, without rescanning the value.
     */
    @Test
    void megabyteStyleAttributeWithoutSemicolon() {
        String style = "color:red;".repeat(99_999) + "color:blue";
        String background = "<!-- wp:group {\"style\":{\"background\":{\"backgroundImage\":{\"url\":\"u\"}}}} -->"
                + "<div class=\"wp-block-group\" style=\"" + style + "\">x</div><!-- /wp:group -->";
        String html = bounded(
                "1 MB style, background", background.length(), () -> SupportsPipelines.doBlocks("block", background));
        assertThat(html).hasSize(1_000_163);
        assertThat(md5(html)).isEqualTo("007e2d4bd6a704b9db740e32c0ed9682");
        assertThat(html).endsWith("color:blue;background-image:url(&apos;u&apos;);background-size:cover;\">x</div>");
        String ratio = "<!-- wp:cover {\"style\":{\"dimensions\":{\"aspectRatio\":\"16/9\"}}} -->"
                + "<div class=\"wp-block-cover\" style=\"" + style + "\">x</div><!-- /wp:cover -->";
        html = bounded("1 MB style, aspect ratio", ratio.length(), () -> SupportsPipelines.doBlocks("block", ratio));
        assertThat(html).hasSize(1_000_155);
        assertThat(md5(html)).isEqualTo("8820036b85bb61cf8188e1445fd3a79a");
        assertThat(html).endsWith("color:blue;aspect-ratio:16/9;height:unset;min-height:unset;\">x</div>");
    }

    // child layouts and breakpoints. The exact outputs are WordPress's, recorded through the parity driver's
    // supports_render on theme block.

    private static final String CLOSE_STYLE = "</style><script>x</script>";

    /**
     * A {@code flexSize}, a {@code minimumColumnWidth} and a {@code columnSpan} that try to close the
     * style element, at the base and in a breakpoint. The stored rules are WordPress's (its sanitiser drops or cuts
     * them), and the printed {@code core-block-supports} style never holds a {@code </style} but its own closer.
     */
    @Test
    void layoutValuesCannotCloseTheStyleTag() {
        String child = "<!-- wp:paragraph {\"style\":%s} --><p>A</p><!-- /wp:paragraph -->";
        Map<String, String[]> cases = new LinkedHashMap<>();
        cases.put(
                layoutGroup(
                        "{\"type\":\"flex\"}",
                        child.formatted(
                                layoutStyle("{\"selfStretch\":\"fixed\",\"flexSize\":\"" + CLOSE_STYLE + "\"}"))),
                new String[] {
                    "<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"><p class=\"wp-block-paragraph\">A</p></div>",
                    ""
                });
        cases.put(
                layoutGroup(
                        "{\"type\":\"grid\",\"minimumColumnWidth\":\"" + CLOSE_STYLE + "\"}",
                        child.formatted(layoutStyle("{\"columnSpan\":2}"))),
                new String[] {
                    "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-6818719b wp-block-group-is-layout-grid\"><p class=\"wp-container-content-78a29a49 wp-block-paragraph\">A</p></div>",
                    ".wp-container-content-78a29a49{grid-column:span 2;}@container (max-width: 25.5rem ){.wp-container-content-78a29a49{grid-column:1/-1;grid-row:auto;}}.wp-container-core-group-is-layout-6818719b{grid-template-columns:repeat(auto-fill, minmax(min(, 100%), 1fr));container-type:inline-size;}"
                });
        cases.put(
                layoutGroup(
                        "{\"type\":\"grid\"}",
                        child.formatted(layoutStyle("{\"columnSpan\":\"" + CLOSE_STYLE + "\"}"))),
                new String[] {
                    "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-5a23bf8e wp-block-group-is-layout-grid\"><p class=\"wp-container-content-a2eb8947 wp-block-paragraph\">A</p></div>",
                    ".wp-container-content-a2eb8947{grid-column:span;}@container (max-width: 24.5rem ){.wp-container-content-a2eb8947{grid-column:1/-1;grid-row:auto;}}.wp-container-core-group-is-layout-5a23bf8e{grid-template-columns:repeat(auto-fill, minmax(min(12rem, 100%), 1fr));container-type:inline-size;}"
                });
        cases.put(
                layoutGroup(
                        "{\"type\":\"grid\"}",
                        child.formatted(layoutStyle("{\"columnSpan\":\"2" + CLOSE_STYLE + "\"}"))),
                new String[] {
                    "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-5a23bf8e wp-block-group-is-layout-grid\"><p class=\"wp-container-content-189f40a6 wp-block-paragraph\">A</p></div>",
                    ".wp-container-content-189f40a6{grid-column:span 2;}@container (max-width: 25.5rem ){.wp-container-content-189f40a6{grid-column:1/-1;grid-row:auto;}}.wp-container-core-group-is-layout-5a23bf8e{grid-template-columns:repeat(auto-fill, minmax(min(12rem, 100%), 1fr));container-type:inline-size;}"
                });
        cases.put(
                layoutGroup(
                        "{\"type\":\"flex\"}",
                        child.formatted(
                                "{\"@mobile\":{\"layout\":{\"selfStretch\":\"fixed\",\"flexSize\":\"" + CLOSE_STYLE
                                        + "\"}},\"@tablet\":{\"layout\":{\"columnSpan\":\"" + CLOSE_STYLE + "\"}}}")),
                new String[] {
                    "<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"><p class=\"wp-container-content-c5a341c6 wp-block-paragraph\">A</p></div>",
                    "@media (480px < width <= 782px){.wp-container-content-c5a341c6{grid-column:span;}}"
                });
        cases.put(
                layoutGroup(
                        "{\"type\":\"grid\",\"minimumColumnWidth\":\"8rem\"}",
                        child.formatted(layoutStyle(
                                "{\"columnSpan\":2,\"flexSize\":\"1px;}</style>\",\"selfStretch\":\"fixed\"}"))),
                new String[] {
                    "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-afcc4047 wp-block-group-is-layout-grid\"><p class=\"wp-container-content-f27d3432 wp-block-paragraph\">A</p></div>",
                    ".wp-container-content-f27d3432{flex-basis:1px;grid-column:span 2;}@container (max-width: 17.5rem ){.wp-container-content-f27d3432{grid-column:1/-1;grid-row:auto;}}.wp-container-core-group-is-layout-afcc4047{grid-template-columns:repeat(auto-fill, minmax(min(8rem, 100%), 1fr));container-type:inline-size;}"
                });
        // a small grid first, so the bound measures each case and not the first use of the layout support
        ScopeAccess.run(() -> {
            SupportsPipelines.doBlocks(
                    "block", layoutGroup("{\"type\":\"grid\"}", child.formatted(layoutStyle("{\"columnSpan\":2}"))));
            return ScopeAccess.current().assets().printStoredStyles();
        });
        cases.forEach((markup, expected) -> {
            String[] out = bounded(
                    "style closer " + markup.length(),
                    markup.length(),
                    () -> ScopeAccess.run(() -> {
                        String html = SupportsPipelines.doBlocks("block", markup);
                        return new String[] {
                            html, ScopeAccess.current().assets().printStoredStyles()
                        };
                    }));
            assertThat(out[0]).isEqualTo(expected[0]);
            String printed = expected[1].isEmpty()
                    ? ""
                    : "<style id=\"core-block-supports-inline-css\">\n" + expected[1]
                            + "\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n";
            assertThat(out[1]).isEqualTo(printed);
            assertThat(out[1].indexOf("</style")).isEqualTo(out[1].lastIndexOf("</style"));
        });
    }

    /** 10,000 breakpoint-like keys next to {@code @mobile} in a child's style: only the theme's breakpoints count. */
    @Test
    void tenThousandBreakpointLikeKeys() {
        StringBuilder style = new StringBuilder("{");
        for (int i = 0; i < 10_000; i++) {
            style.append("\"@m").append(i).append("\":{\"layout\":{\"selfStretch\":\"fill\"}},");
        }
        style.append("\"@mobile\":{\"layout\":{\"selfStretch\":\"fill\"}}}");
        String markup = layoutGroup(
                "{\"type\":\"flex\"}", "<!-- wp:paragraph {\"style\":" + style + "} --><p>A</p><!-- /wp:paragraph -->");
        SupportsPipelines.Rendered out =
                bounded("10,000 breakpoint keys", markup.length(), () -> SupportsPipelines.render("block", markup));
        assertThat(out)
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"><p class=\"wp-container-content-308c0611 wp-block-paragraph\">A</p></div>",
                        "@media (width <= 480px){.wp-container-content-308c0611{flex-grow:1;}}"));
    }

    /**
     * A {@code columnSpan} of 10,000 digits as text (it goes into the CSS as it is, and PHP's float of it is
     * infinite), and long JSON numbers. WordPress's lengths, MD5s and bytes.
     */
    @Test
    void columnSpanOfTenThousandDigits() {
        String digits = "9".repeat(10_000);
        // a small span first, so the bound measures the long values and not the first use of the layout support
        SupportsPipelines.render(
                "block",
                layoutGroup(
                        "{\"type\":\"grid\"}",
                        "<!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":\"9\"}}} --><p>A</p><!-- /wp:paragraph -->"));
        String text = layoutGroup(
                "{\"type\":\"grid\"}",
                "<!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":\"" + digits
                        + "\"}}} --><p>A</p><!-- /wp:paragraph -->");
        SupportsPipelines.Rendered asText =
                bounded("10,000-digit span text", text.length(), () -> SupportsPipelines.render("block", text));
        assertThat(asText.html()).hasSize(187);
        assertThat(md5(asText.html())).isEqualTo("659eacd1437d473f1a0c5a84a5fb1c8b");
        assertThat(asText.css()).hasSize(10_289);
        assertThat(md5(asText.css())).isEqualTo("c84dd4817d8f2079dd41afb258684573");
        // as a JSON number of 1,000 digits: PHP's float of it is infinite, and wp_json_encode fails on it, so the
        // content hash is that of the empty string
        String number = layoutGroup(
                "{\"type\":\"grid\"}",
                "<!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":" + "9".repeat(1_000)
                        + "}}} --><p>A</p><!-- /wp:paragraph -->");
        SupportsPipelines.Rendered asNumber =
                bounded("1,000-digit span number", number.length(), () -> SupportsPipelines.render("block", number));
        assertThat(asNumber)
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-5a23bf8e wp-block-group-is-layout-grid\"><p class=\"wp-container-content-d41d8cd9 wp-block-paragraph\">A</p></div>",
                                ".wp-container-content-d41d8cd9{grid-column:span INF;}@container (max-width: INFrem ){.wp-container-content-d41d8cd9{grid-column:1/-1;grid-row:auto;}}.wp-container-core-group-is-layout-5a23bf8e{grid-template-columns:repeat(auto-fill, minmax(min(12rem, 100%), 1fr));container-type:inline-size;}"));
        // a 10,000-digit JSON number is the same infinite float, so the same output
        String longer = layoutGroup(
                "{\"type\":\"grid\"}",
                "<!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":" + digits
                        + "}}} --><p>A</p><!-- /wp:paragraph -->");
        SupportsPipelines.Rendered asLonger =
                bounded("10,000-digit span number", longer.length(), () -> SupportsPipelines.render("block", longer));
        assertThat(asLonger).isEqualTo(asNumber);
    }

    private static String layoutGroup(String layout, String inner) {
        return "<!-- wp:group {\"layout\":" + layout + "} --><div class=\"wp-block-group\">" + inner
                + "</div><!-- /wp:group -->";
    }

    private static String layoutStyle(String layout) {
        return "{\"layout\":" + layout + "}";
    }

    // elements, custom CSS and block style variations on many blocks and megabyte values. The exact outputs
    // are WordPress's, recorded through the parity driver's supports_render on theme twentytwentyfive.

    /**
     * 10,000 paragraphs with distinct link colours: {@code wp-elements-1} … {@code wp-elements-10000}, one stored rule
     * each, the counter and the store growing linearly. A small render first warms the pipeline (see
     * {@link #tenThousandStickyGroups}).
     */
    @Test
    void tenThousandElementColours() {
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            in.append("<!-- wp:paragraph {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"")
                    .append(String.format("#%06x", i))
                    .append("\"}}}}} --><p>x</p><!-- /wp:paragraph -->");
        }
        String markup = in.toString();
        SupportsPipelines.render(
                "twentytwentyfive", markup.substring(0, markup.indexOf("<!-- /wp:paragraph -->") + 22));
        SupportsPipelines.Rendered out = bounded(
                "10,000 element colours", markup.length(), () -> SupportsPipelines.render("twentytwentyfive", markup));
        assertThat(out.html()).hasSize(518_894);
        assertThat(md5(out.html())).isEqualTo("6908cb840b8d010e7ebb8d9b1c8ebebe");
        assertThat(out.css()).hasSize(668_894);
        assertThat(md5(out.css())).isEqualTo("aca421e9286f1d8fc48e2155e7760fe6");
        assertThat(out.html()).endsWith("<p class=\"wp-elements-10000 wp-block-paragraph\">x</p>");
    }

    /**
     * About 1 MB of custom CSS in 10,000 {@code &} parts, root declarations and nested rules in turn: one scoped rule
     * per part, scanned once.
     */
    @Test
    void megabyteCustomCssOfTenThousandParts() {
        StringBuilder css = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            css.append(i == 0 ? "" : "&")
                    .append(i % 2 == 1 ? " .c" + i + "{width:" + "1".repeat(90) + "}" : "margin:" + "2".repeat(95));
        }
        String markup = "<!-- wp:paragraph {\"style\":{\"css\":\"" + css + "\"}} --><p>a</p><!-- /wp:paragraph -->";
        SupportsPipelines.Page out =
                bounded("1 MB custom CSS", markup.length(), () -> SupportsPipelines.page("twentytwentyfive", markup));
        assertThat(out.html()).isEqualTo("<p class=\"has-custom-css wp-custom-css-80d3348f wp-block-paragraph\">a</p>");
        String inline = out.inline().get("wp-block-custom-css");
        assertThat(inline).hasSize(1_414_445);
        assertThat(md5(inline)).isEqualTo("889ec6d96b38c18026364baa16bac5b7");
    }

    /**
     * A className of 100,000 {@code is-style-} classes that name no styled variation, then an instance class: the
     * variation names are read once and the instance class is found after them.
     */
    @Test
    void hundredThousandStyleClasses() {
        StringBuilder classes = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            classes.append("is-style-t").append(i).append(' ');
        }
        classes.append("is-style-z--7");
        String markup = "<!-- wp:paragraph {\"className\":\"" + classes + "\"} --><p>a</p><!-- /wp:paragraph -->";
        SupportsPipelines.Page out = bounded(
                "100,000 is-style- classes", markup.length(), () -> SupportsPipelines.page("twentytwentyfive", markup));
        assertThat(out.html()).isEqualTo("<p class=\"is-style-z--7 wp-block-paragraph\">a</p>");
        assertThat(out.inline()).isEmpty();
    }

    /**
     * A className of 100,000 {@code is-style-} without white space: the instance class is looked for once per run of
     * non-space characters (no class); with {@code is-style-a--1} after it, the whole run is the one class added.
     */
    @Test
    void hundredThousandStylePrefixesWithoutSpace() {
        String prefixes = "is-style-".repeat(100_000);
        String markup = "<!-- wp:paragraph {\"className\":\"" + prefixes + "\"} --><p>x</p><!-- /wp:paragraph -->";
        String html = bounded(
                "100,000 is-style- without space",
                markup.length(),
                () -> SupportsPipelines.doBlocks("twentytwentyfive", markup));
        assertThat(html).isEqualTo("<p class=\"wp-block-paragraph\">x</p>");
        String instance =
                "<!-- wp:paragraph {\"className\":\"" + prefixes + "is-style-a--1\"} --><p>x</p><!-- /wp:paragraph -->";
        html = bounded(
                "100,000 is-style- then an instance",
                instance.length(),
                () -> SupportsPipelines.doBlocks("twentytwentyfive", instance));
        assertThat(html).hasSize(900_049);
        assertThat(md5(html)).isEqualTo("abcdbd7fe01eeeb8728d0bd4d6fe5a3f");
        assertThat(html).isEqualTo("<p class=\"" + prefixes + "is-style-a--1 wp-block-paragraph\">x</p>");
    }

    // the duotone support on many images, a long colour list and a long selector. The exact outputs are
    // WordPress's, recorded through the parity driver's supports_render (do_blocks and WP_Duotone's collections) on
    // theme twentytwentyfive.

    /**
     * 10,000 images with custom colours: ids {@code -1} … {@code -10000}, one rule and one SVG filter each, the
     * collections and the printed SVG growing linearly. A small render first warms the pipeline (see
     * {@link #tenThousandStickyGroups}).
     */
    @Test
    void tenThousandDuotoneImages() {
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            in.append("<!-- wp:image {\"style\":{\"color\":{\"duotone\":[\"")
                    .append(String.format("#%06x", i))
                    .append(
                            "\",\"#ffffff\"]}}} --><figure class=\"wp-block-image\"><img src=\"a.jpg\" alt=\"\"/></figure>")
                    .append("<!-- /wp:image -->");
        }
        String markup = in.toString();
        duotoneRender(markup.substring(0, markup.indexOf("<!-- /wp:image -->") + 18));
        String[] out = bounded("10,000 duotone images", markup.length(), () -> duotoneRender(markup));
        assertThat(out[0]).hasSize(948_894);
        assertThat(md5(out[0])).isEqualTo("48ec0a930059177d7aad85ca8e4c4610");
        assertThat(out[0])
                .endsWith("<figure class=\"wp-block-image wp-duotone-00270f-ffffff-10000\"><img src=\"a.jpg\""
                        + " alt=\"\"/></figure>");
        assertThat(out[1]).hasSize(1_646_682);
        assertThat(md5(out[1])).isEqualTo("93dd5d9c2ac9977334aa05c218cd102d");
        assertThat(out[2]).hasSize(7_407_938);
        assertThat(md5(out[2])).isEqualTo("7d2bea426a4347fe03d70e3d537cdcfb");
    }

    /**
     * One image with a list of 10,000 colours: one id of all of them, four tables of 10,000 values each. A small
     * render first warms the pipeline.
     */
    @Test
    void tenThousandColourList() {
        StringBuilder colors = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            colors.append(i == 0 ? "" : ",")
                    .append('"')
                    .append(String.format("#%06x", i * 1677))
                    .append('"');
        }
        String markup = "<!-- wp:image {\"style\":{\"color\":{\"duotone\":[" + colors
                + "]}}} --><figure class=\"wp-block-image\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->";
        duotoneRender(markup.substring(0, markup.indexOf(','))
                + "]}}} --><figure class=\"wp-block-image\"></figure><!-- /wp:image -->");
        String[] out = bounded("10,000 colours", markup.length(), () -> duotoneRender(markup));
        assertThat(out[0]).hasSize(70_078);
        assertThat(md5(out[0])).isEqualTo("280270f2da007d1b6346478e89b119de");
        assertThat(out[1]).hasSize(210_114);
        assertThat(md5(out[1])).isEqualTo("02e0bba6dd759d6afed3fef5063713ed");
        assertThat(out[2]).hasSize(591_699);
        assertThat(md5(out[2])).isEqualTo("f875c1282ebaac00503e1d7177bdd786");
    }

    /**
     * A duotone selector of 100,000 commas ({@code qw/duo-commas}): 100,001 empty parts, each the bare id, split
     * once. The size unit is one character of the selector; a render of another duotone block first warms the
     * pipeline.
     */
    @Test
    void hundredThousandCommaSelector() {
        String markup = "<!-- wp:qw/duo-commas {\"style\":{\"color\":{\"duotone\":\"unset\"}}} /-->";
        duotoneRender("<!-- wp:qw/duo {\"style\":{\"color\":{\"duotone\":\"unset\"}}} /-->");
        String[] out = bounded("100,000 commas", 100_000, () -> duotoneRender(markup));
        assertThat(out[0]).isEqualTo("<div class=\"wp-block-qw-duo-commas wp-duotone-unset-1\"></div>");
        assertThat(out[1]).hasSize(2_100_034);
        assertThat(md5(out[1])).isEqualTo("5eb5155387f15cf170cf76409b401f62");
        assertThat(out[1])
                .startsWith(".wp-duotone-unset-1, .wp-duotone-unset-1,")
                .endsWith(".wp-duotone-unset-1{filter:unset;}");
    }

    /** The HTML, the rules' stylesheet and the SVG markup of one render in a fresh scope. */
    private static String[] duotoneRender(String markup) {
        return ScopeAccess.run(() -> {
            String html = SupportsPipelines.doBlocks("twentytwentyfive", markup);
            DuotoneState state = DuotoneState.of(ScopeAccess.current());
            return new String[] {html, state.rulesCss(false), state.svgMarkup(false)};
        });
    }

    private static String md5(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // block-level presets and block visibility on a long palette, megabyte preset values and a hidden block
    // of many images. The exact outputs are WordPress's, recorded through the parity driver's supports_render (with
    // the support_styles probe) on theme twentytwentyfive.

    /**
     * A palette of 10,000 entries: one style tag of every variable and 30,000 class rules. A small render first warms
     * the pipeline (see {@link #tenThousandStickyGroups}).
     */
    @Test
    void tenThousandPaletteEntries() {
        StringBuilder palette = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            palette.append(i == 0 ? "" : ",")
                    .append("{\"slug\":\"c")
                    .append(i)
                    .append("\",\"color\":\"")
                    .append(String.format("#%06x", i))
                    .append("\",\"name\":\"C")
                    .append(i)
                    .append("\"}");
        }
        String markup = PresetsTest.group("{\"color\":{\"palette\":{\"custom\":[" + palette + "]}}}");
        // a small render first warms the pipeline (see tenThousandStickyGroups): the bound means steady state
        SupportsPipelines.styled(
                THEME_10,
                PresetsTest.group("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"w\",\"color\":\"#000\","
                        + "\"name\":\"W\"}]}}}"));
        SupportsPipelines.Styled styled =
                bounded("10,000 palette entries", markup.length(), () -> SupportsPipelines.styled(THEME_10, markup));
        assertThat(styled.html())
                .isEqualTo("<div class=\"wp-block-group wp-settings-9f49507d99982a6d1bb40a64554b6b1b is-layout-flow"
                        + " wp-block-group-is-layout-flow\"></div>");
        List<String> tags = PresetsTest.tags(styled.supportStyles());
        assertThat(tags).hasSize(1);
        assertThat(tags.get(0)).hasSize(4_592_283);
        assertThat(md5(tags.get(0))).isEqualTo("f51604da9f78353fe3643d24509c9632");
    }

    /**
     * A one-megabyte palette value is printed as WordPress prints it; the same value with a semicolon in the middle
     * is dropped (README D43; WordPress prints its 1,000,486 bytes, MD5 303065d16183f106f2412840c1e34464).
     */
    @Test
    void megabytePresetValues() {
        String plain = PresetsTest.group("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"big\",\"color\":\""
                + "a".repeat(1_000_000) + "\",\"name\":\"n\"}]}}}");
        SupportsPipelines.Styled styled =
                bounded("1 MB preset value", plain.length(), () -> SupportsPipelines.styled(THEME_10, plain));
        assertThat(styled.html()).contains("wp-settings-50b4dd0615853d99bb7b7bd4c43f14fd");
        List<String> tags = PresetsTest.tags(styled.supportStyles());
        assertThat(tags).hasSize(1);
        assertThat(tags.get(0)).hasSize(1_000_485);
        assertThat(md5(tags.get(0))).isEqualTo("0139d59fa9682af742c8616b7a864551");

        String split = PresetsTest.group("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"big\",\"color\":\""
                + "a".repeat(500_000) + ";" + "b".repeat(500_000) + "\",\"name\":\"n\"}]}}}");
        SupportsPipelines.Styled dropped = bounded(
                "1 MB preset value with a semicolon", split.length(), () -> SupportsPipelines.styled(THEME_10, split));
        assertThat(dropped.html()).contains("wp-settings-31b7eaad49b5f89784cf0ffe044547a2");
        assertThat(dropped.supportStyles()).isEmpty();
    }

    /** A viewport-hidden group of 10,000 images: every one gets fetchpriority="auto", one rule is stored. */
    @Test
    void hiddenBlockOfTenThousandImages() {
        String markup = "<!-- wp:group {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"mobile\":false}}}} --><div"
                + " class=\"wp-block-group\">" + "<img src=\"x.jpg\" fetchpriority=\"high\">".repeat(10_000)
                + "</div><!-- /wp:group -->";
        SupportsPipelines.Rendered rendered = bounded(
                "hidden block of 10,000 images", markup.length(), () -> SupportsPipelines.render(THEME_10, markup));
        assertThat(rendered.html()).hasSize(380_102);
        assertThat(md5(rendered.html())).isEqualTo("799a3b360e67af5c113a22fede04b312");
        assertThat(rendered.html()).doesNotContain("\"high\"");
        assertThat(rendered.css())
                .isEqualTo("@media (width <= 480px){.wp-block-hidden-mobile{display:none !important;}}");
    }

    private static final String THEME_10 = "twentytwentyfive";

    // --- states ---------------------------------------------------------------------------------------

    private static final String STATES_THEME = "twentytwentyfive";

    /**
     * 10,000 buttons with the same states share one class and store one rule per selector (php: 1,110,000 bytes of
     * HTML, MD5 d38606e7569a92b0b36a72c83a38704d, and the two rules below).
     */
    @Test
    void tenThousandButtonsWithTheSameStates() {
        String button = "<!-- wp:button {\"style\":{\":hover\":{\"color\":{\"text\":\"#123123\",\"background\":"
                + "\"var:preset|color|base\"}},\"@mobile\":{\"border\":{\"top\":{\"width\":\"1px\"}}}}} --><div"
                + " class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\">Go</a></div><!--"
                + " /wp:button -->";
        String markup = button.repeat(10_000);
        // a small render first warms the pipeline (see tenThousandStickyGroups): the bound means steady state
        SupportsPipelines.render(STATES_THEME, button);
        SupportsPipelines.Rendered rendered = bounded(
                "10,000 buttons with the same states",
                markup.length(),
                () -> SupportsPipelines.render(STATES_THEME, markup));
        assertThat(rendered.html()).hasSize(1_110_000);
        assertThat(md5(rendered.html())).isEqualTo("d38606e7569a92b0b36a72c83a38704d");
        assertThat(rendered.css())
                .isEqualTo(".wp-states-dfe805a1 .wp-block-button__link:hover{color:#123123 !important;background-color:"
                        + "var(--wp--preset--color--base) !important;background-image:unset !important;}@media (width"
                        + " <= 480px){.wp-states-dfe805a1 .wp-block-button__link{border-top-width:1px !important;"
                        + "border-top-style:solid;}}");
    }

    /**
     * A state selector of 100,000 top-level parts is built in linear time (php: 2,199,998 bytes, MD5
     * f3da59f804d769e2fb0c54acbcb8a425); 100,000 open parentheses keep the whole selector one part.
     */
    @Test
    void stateSelectorOfAHundredThousandParts() {
        String parts = "a b,".repeat(100_000);
        String built = bounded(
                "state selector of 100,000 parts",
                parts.length(),
                () -> StateSelector.build(".wp-states-x", parts, ":hover"));
        assertThat(built).hasSize(2_199_998);
        assertThat(md5(built)).isEqualTo("f3da59f804d769e2fb0c54acbcb8a425");
        String open = "(".repeat(100_000) + "a,".repeat(100_000);
        assertThat(bounded(
                        "state selector inside 100,000 parentheses",
                        open.length(),
                        () -> StateSelector.build(".wp-states-x", open, ":hover")))
                .isEqualTo(".wp-states-x:hover");
    }

    /**
     * A state object nested 10,000 levels (and 64 levels) gives nothing, as in WordPress: the deep attributes do not
     * decode, and a nested pseudo state is not a state.
     */
    @Test
    void deeplyNestedStates() {
        // a small render first warms the pipeline (see tenThousandStickyGroups): the bound means steady state
        SupportsPipelines.render(
                STATES_THEME,
                "<!-- wp:button {\"style\":{\":hover\":{\"color\":{\"text\":\"red\"}}}} --><div"
                        + " class=\"wp-block-button\"><a class=\"wp-block-button__link\">Go</a></div><!-- /wp:button -->");
        for (int depth : new int[] {64, 10_000}) {
            String style = "{\":hover\":".repeat(depth) + "{\"color\":{\"text\":\"red\"}}" + "}".repeat(depth);
            String markup = "<!-- wp:button {\"style\":" + style + "} --><div class=\"wp-block-button\"><a"
                    + " class=\"wp-block-button__link\">Go</a></div><!-- /wp:button -->";
            SupportsPipelines.Rendered rendered = bounded(
                    "states nested " + depth + " levels",
                    markup.length(),
                    () -> SupportsPipelines.render(STATES_THEME, markup));
            assertThat(rendered)
                    .as("%d levels", depth)
                    .isEqualTo(new SupportsPipelines.Rendered(
                            "<div class=\"wp-block-button\"><a class=\"wp-block-button__link\">Go</a></div>", ""));
        }
        // preset normalisation walks any depth without recursion
        ObjectNode deep = JsonNodeFactory.instance.objectNode();
        ObjectNode at = deep;
        for (int i = 0; i < 100_000; i++) {
            at = at.putObject("a");
        }
        at.put("x", "var:preset|a|b");
        JsonNode leaf = bounded("normalise 100,000 levels", 100_000, () -> StateRules.normalizePresetVars(deep));
        for (int i = 0; i < 100_000; i++) {
            leaf = leaf.get("a");
        }
        assertThat(leaf.path("x").asText()).isEqualTo("var(--wp--preset--a--b)");
    }
}
