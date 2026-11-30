package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * The block-level presets (BT40–BT44): the pre-render bean that prints the stylesheet of a block's own presets, scoped
 * to the presets class of the block before the data filters, and the render filter that adds the presets class of
 * the block after them. The verification items as WordPress 7.1.3 recorded them (reader D), then inputs settled with
 * php through the parity driver ({@code supports_render} with the {@code support_styles} probe, theme
 * {@code twentytwentyfive}). Deliberate difference (README D43): a preset whose value or slug holds a brace, a
 * semicolon or a CSS escape of one is dropped, where WordPress prints it.
 */
class PresetsTest {

    private static final String THEME = "twentytwentyfive";

    @ParameterizedTest(name = "BT-G{0}")
    @ValueSource(ints = {111, 112, 113, 114, 115, 117})
    void itemsRenderAsWordPressRecordedThem(int g) {
        JsonNode item = ReaderItems.readerD(g);
        SupportsPipelines.Styled styled =
                SupportsPipelines.styled(THEME, item.path("markup").asText());
        assertThat(styled.html())
                .as("BT-G" + g + " html")
                .isEqualTo(item.path("html").asText());
        assertThat(styled.css())
                .as("BT-G" + g + " stored CSS")
                .isEqualTo(item.path("css").asText());
        // the head's bare style tags (a block theme prints the support styles there)
        String head =
                item.path("after_out").isNull() ? "" : item.path("after_out").asText();
        assertThat(String.join("\n", tags(styled.supportStyles())))
                .as("BT-G" + g + " support styles")
                .isEqualTo(head);
    }

    @Test
    void theClassHashesTheSerializedBlock() {
        // BT-G118: parse_blocks gives the recorded array for this markup
        Block block = ParsedBlockHashTest.parsed("<!-- wp:group {\"settings\":{\"a\":1}} /-->");
        assertThat(ParsedBlocks.presetsClass(block))
                .isEqualTo(ReaderItems.readerD(118).path("result").asText())
                .isEqualTo("wp-settings-79e30ffb4b62a4d46add1ef96cc61d06");
    }

    @Test
    void aClassicThemePrintsTheStylesInTheFooter() {
        // BT-G167 on qwclassic: the group's inner container, and the presets CSS among the footer's support styles
        // (the page renderer places the bare tags: a classic theme's footer, a block theme's head)
        JsonNode item = ReaderItems.readerD(167);
        assertThat(item.path("theme").asText()).isEqualTo("qwclassic");
        assertThat(item.path("after_out").asText()).isEqualTo("head has it: 0; footer has it: 1");
        SupportsPipelines.Styled styled =
                SupportsPipelines.styled("qwclassic", item.path("markup").asText());
        assertThat(styled.html()).isEqualTo(item.path("html").asText());
        assertThat(tags(styled.supportStyles()))
                .containsExactly(".wp-settings-49514daa713857c580982cd737d2f60f :root{--wp--preset--color--brand:"
                        + " #123456;}:where(.wp-settings-49514daa713857c580982cd737d2f60f"
                        + " :root).has-brand-color{color: var(--wp--preset--color--brand)"
                        + " !important;}:where(.wp-settings-49514daa713857c580982cd737d2f60f"
                        + " :root).has-brand-background-color{background-color: var(--wp--preset--color--brand)"
                        + " !important;}:where(.wp-settings-49514daa713857c580982cd737d2f60f"
                        + " :root).has-brand-border-color{border-color: var(--wp--preset--color--brand)"
                        + " !important;}");
    }

    @Test
    @Disabled("README D43: BT-G116's injected body{display:none} rule is WordPress's; its entry is dropped here, see"
            + " unsafePresetValuesAreDropped")
    void wordPressPrintsAnInjectingPaletteValue() {
        JsonNode item = ReaderItems.readerD(116);
        assertThat(String.join(
                        "\n",
                        tags(SupportsPipelines.styled(THEME, item.path("markup").asText())
                                .supportStyles())))
                .isEqualTo(item.path("after_out").asText());
    }

    @Test
    void unsafePresetValuesAreDropped() {
        // BT-G116 under D43: the class is WordPress's, the only entry is dropped, so no style is printed
        JsonNode item = ReaderItems.readerD(116);
        SupportsPipelines.Styled g116 =
                SupportsPipelines.styled(THEME, item.path("markup").asText());
        assertThat(g116.html()).isEqualTo(item.path("html").asText());
        assertThat(g116.supportStyles()).isEmpty();

        // a palette and font sizes with one injecting entry each: WordPress's stylesheet (php) without the two
        // entries' variables and classes
        String markup = group(
                "{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"brand\",\"color\":\"#123456\",\"name\":"
                        + "\"n\"},{\"slug\":\"bad\",\"color\":\"red;}body{display:none\",\"name\":\"n\"},{\"slug\":\"ok\","
                        + "\"color\":\"#abcdef\",\"name\":\"n\"}]}},\"typography\":{\"fontSizes\":{\"custom\":[{\"slug\":\"x\","
                        + "\"size\":\"1rem;}p{color:red\",\"name\":\"n\"},{\"slug\":\"y\",\"size\":\"2rem\",\"name\":\"n\"}]}}}");
        String h = ".wp-settings-67009391769fa32016397c42230ef654";
        String wordPress = h + " :root{--wp--preset--color--brand: #123456;--wp--preset--color--bad: red;}body{display:"
                + "none;--wp--preset--color--ok: #abcdef;--wp--preset--font-size--x: 1rem;}p{color:red;"
                + "--wp--preset--font-size--y: 2rem;}"
                + classes(h, "color", "color", "color", "brand", "bad", "ok")
                + classes(h, "background-color", "background-color", "color", "brand", "bad", "ok")
                + classes(h, "border-color", "border-color", "color", "brand", "bad", "ok")
                + classes(h, "font-size", "font-size", "font-size", "x", "y");
        String ours = wordPress
                .replace("--wp--preset--color--bad: red;}body{display:none;", "")
                .replace("--wp--preset--font-size--x: 1rem;}p{color:red;", "")
                .replace(classes(h, "color", "color", "color", "bad"), "")
                .replace(classes(h, "background-color", "background-color", "color", "bad"), "")
                .replace(classes(h, "border-color", "border-color", "color", "bad"), "")
                .replace(classes(h, "font-size", "font-size", "font-size", "x"), "");
        SupportsPipelines.Styled styled = SupportsPipelines.styled(THEME, markup);
        assertThat(styled.html()).contains("wp-settings-67009391769fa32016397c42230ef654");
        assertThat(tags(styled.supportStyles())).containsExactly(ours);
        assertThat(ours).doesNotContain("body{").doesNotContain("p{").doesNotContain("bad");
    }

    @Test
    void escapedBracesAreDropped() {
        assertThat(PresetStylesheet.breaksOut("red\\7b")).isTrue();
        assertThat(PresetStylesheet.breaksOut("red\\7D body")).isTrue();
        assertThat(PresetStylesheet.breaksOut("red\\00003b x")).isTrue();
        assertThat(PresetStylesheet.breaksOut("red\\3B")).isTrue();
        assertThat(PresetStylesheet.breaksOut("a\\00007bx")).isTrue();
        // a seventh hex digit is not part of the escape
        assertThat(PresetStylesheet.breaksOut("a\\0000007b")).isFalse();
        assertThat(PresetStylesheet.breaksOut("\\7a \\3c \\5c")).isFalse();
        assertThat(PresetStylesheet.breaksOut("red")).isFalse();
        assertThat(PresetStylesheet.breaksOut("x;y")).isTrue();

        // php: WordPress keeps "red{" (a) and "blue" (d) and drops the escapes (b, c: safecss refuses a backslash);
        // here "red{" is dropped too
        String h = ".wp-settings-529a73260f7897a711eec74cb844bf49";
        SupportsPipelines.Styled escapes = SupportsPipelines.styled(
                THEME,
                group(
                        "{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"a\",\"color\":\"red{\",\"name\":\"n\"},{\"slug\":"
                                + "\"b\",\"color\":\"\\\\7d body\\\\7b x:y\",\"name\":\"n\"},{\"slug\":\"c\",\"color\":"
                                + "\"red\\\\3b x\",\"name\":\"n\"},{\"slug\":\"d\",\"color\":\"blue\",\"name\":\"n\"}]}}}"));
        assertThat(escapes.html()).contains(h.substring(1));
        assertThat(tags(escapes.supportStyles()))
                .containsExactly(h + " :root{--wp--preset--color--d: blue;}"
                        + classes(h, "color", "color", "color", "d")
                        + classes(h, "background-color", "background-color", "color", "d")
                        + classes(h, "border-color", "border-color", "color", "d"));

        // php: WordPress keeps b "x;y:z", c "red {x" and the gradient that ends its rule; only d is kept here
        String k = ".wp-settings-6e5ac718aa0c67a351a886fa83b1fcf9";
        SupportsPipelines.Styled breaking = SupportsPipelines.styled(
                THEME,
                group(
                        "{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"a\",\"color\":\"red}\",\"name\":\"n\"},{\"slug\":"
                                + "\"b\",\"color\":\"x;y:z\",\"name\":\"n\"},{\"slug\":\"c\",\"color\":\"red {x\",\"name\":\"n\"},"
                                + "{\"slug\":\"d\",\"color\":\"green\",\"name\":\"n\"}]},\"gradients\":{\"custom\":[{\"slug\":\"g\","
                                + "\"gradient\":\"linear-gradient(red,blue);}a{b:c\",\"name\":\"n\"}]}}}"));
        assertThat(tags(breaking.supportStyles()))
                .containsExactly(k + " :root{--wp--preset--color--d: green;}"
                        + classes(k, "color", "color", "color", "d")
                        + classes(k, "background-color", "background-color", "color", "d")
                        + classes(k, "border-color", "border-color", "color", "d"));
    }

    @Test
    void presetKindsOriginsAndValueForms() {
        // php: every kind WordPress prints, the variables in kind order and the classes of palette, gradients,
        // font sizes and font families; duotone presets print nothing
        String h = "." + ParsedBlocks.presetsClass(ParsedBlockHashTest.parsed(ALL_KINDS));
        assertThat(tags(SupportsPipelines.styled(THEME, ALL_KINDS).supportStyles()))
                .containsExactly(h + " :root{--wp--preset--aspect-ratio--ar: 1/1;--wp--preset--color--c: #111;"
                        + "--wp--preset--gradient--g: linear-gradient(red,blue);--wp--preset--font-size--fs: 12px;"
                        + "--wp--preset--font-family--ff: serif;--wp--preset--spacing--sp: 3px;"
                        + "--wp--preset--shadow--sh: 1px 1px red;--wp--preset--border-radius--r: 4px;"
                        + "--wp--preset--dimension--ds: 10px;}"
                        + classes(h, "color", "color", "color", "c")
                        + classes(h, "background-color", "background-color", "color", "c")
                        + classes(h, "border-color", "border-color", "color", "c")
                        + classes(h, "gradient-background", "background", "gradient", "g")
                        + classes(h, "font-size", "font-size", "font-size", "fs")
                        + classes(h, "font-family", "font-family", "font-family", "ff"));
        // php: the origins in WordPress's order, a later entry with the same kebab-case slug replacing an earlier one
        // in place, a value-less entry keeping its classes, booleans and arrays declaring nothing printable
        String origins = group("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"a\",\"color\":\"#c1\",\"name\":\"n\"},"
                + "{\"slug\":\"b\",\"color\":\"#c2\",\"name\":\"n\"}],\"default\":[{\"slug\":\"b\",\"color\":\"#d1\","
                + "\"name\":\"n\"}],\"theme\":[{\"slug\":\"a\",\"color\":\"#t1\",\"name\":\"n\"},{\"slug\":\"a\","
                + "\"color\":\"#t2\",\"name\":\"n\"}]}}}");
        String o = "." + ParsedBlocks.presetsClass(ParsedBlockHashTest.parsed(origins));
        assertThat(tags(SupportsPipelines.styled(THEME, origins).supportStyles()))
                .containsExactly(o + " :root{--wp--preset--color--b: #c2;--wp--preset--color--a: #c1;}"
                        + classes(o, "color", "color", "color", "b", "a")
                        + classes(o, "background-color", "background-color", "color", "b", "a")
                        + classes(o, "border-color", "border-color", "color", "b", "a"));
        String forms = group("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"t\",\"color\":true,\"name\":\"n\"},"
                + "{\"slug\":\"r\",\"color\":\"red\",\"name\":\"n\"},{\"slug\":\"o\",\"color\":{\"a\":1},\"name\":\"n\"},"
                + "{\"slug\":\"m\",\"name\":\"n\"},{\"slug\":\"f\",\"color\":1.5,\"name\":\"n\"}]}}}");
        String f = "." + ParsedBlocks.presetsClass(ParsedBlockHashTest.parsed(forms));
        assertThat(tags(SupportsPipelines.styled(THEME, forms).supportStyles()))
                .containsExactly(f + " :root{--wp--preset--color--r: red;--wp--preset--color--f: 1.5;}"
                        + classes(f, "color", "color", "color", "t", "r", "o", "m", "f")
                        + classes(f, "background-color", "background-color", "color", "t", "r", "o", "m", "f")
                        + classes(f, "border-color", "border-color", "color", "t", "r", "o", "m", "f"));
    }

    @Test
    void entriesWordPressRefuses() {
        // php: a name HTML escaping changes, slugs with other characters than letters, digits, _ and -, values
        // safecss refuses for one of the kind's properties, a missing name, a number slug: nothing is kept
        String refused =
                group("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"x\",\"color\":\"#1\",\"name\":\"a'b\"},"
                        + "{\"slug\":\"a b\",\"color\":\"#1\",\"name\":\"n\"},{\"slug\":\"\\u00e9\",\"color\":\"#1\",\"name\":\"n\"},"
                        + "{\"slug\":\"c\",\"color\":\"rgb(1,2,3)\",\"name\":\"n\"},{\"slug\":\"d\",\"color\":\"url(x)\",\"name\":"
                        + "\"n\"},{\"slug\":\"e\",\"color\":\"#1\"},{\"slug\":5,\"color\":\"#1\",\"name\":\"n\"}]}}}");
        SupportsPipelines.Styled styled = SupportsPipelines.styled(THEME, refused);
        assertThat(styled.supportStyles()).isEmpty();
        assertThat(styled.html()).contains(ParsedBlocks.presetsClass(ParsedBlockHashTest.parsed(refused)));
    }

    @Test
    void entriesWordPressStopsOnAreLeftOut() {
        // README D44: a text entry and a list slug stop WordPress with a PHP type error; they are left out here
        String typeErrors = group("{\"color\":{\"palette\":{\"custom\":[\"abc\",{\"slug\":[\"x\"],\"color\":\"#1\","
                + "\"name\":\"n\"},{\"slug\":\"k\",\"color\":\"#2\",\"name\":\"n\"}]}}}");
        String t = "." + ParsedBlocks.presetsClass(ParsedBlockHashTest.parsed(typeErrors));
        assertThat(tags(SupportsPipelines.styled(THEME, typeErrors).supportStyles()))
                .containsExactly(t + " :root{--wp--preset--color--k: #2;}"
                        + classes(t, "color", "color", "color", "k")
                        + classes(t, "background-color", "background-color", "color", "k")
                        + classes(t, "border-color", "border-color", "color", "k"));
    }

    @Test
    void fontSizesAreFluidOnlyWhenThePresetAsks() {
        // php: the theme's fluid typography does not reach block-level font sizes; a preset's own fluid does
        String sizes = group("{\"typography\":{\"fontSizes\":{\"custom\":[{\"slug\":\"big\",\"size\":\"2rem\","
                + "\"fluid\":true,\"name\":\"B\"},{\"slug\":\"f2\",\"size\":\"32px\",\"name\":\"F\"},{\"slug\":\"f3\","
                + "\"size\":\"32px\",\"name\":\"F\",\"fluid\":{\"min\":\"10px\",\"max\":\"40px\"}}]}}}");
        String s = "." + ParsedBlocks.presetsClass(ParsedBlockHashTest.parsed(sizes));
        assertThat(tags(SupportsPipelines.styled(THEME, sizes).supportStyles()))
                .containsExactly(s + " :root{--wp--preset--font-size--big: clamp(1.25rem, 1.25rem + ((1vw - 0.2rem) *"
                        + " 1.176), 2rem);--wp--preset--font-size--f-2: 32px;--wp--preset--font-size--f-3: clamp(10px,"
                        + " 0.625rem + ((1vw - 3.2px) * 2.941), 40px);}"
                        + classes(s, "font-size", "font-size", "font-size", "big", "f-2", "f-3"));
    }

    @Test
    void preRenderPassesThePreviousAnswerOnAndStillAddsItsStyle() {
        PresetsPreRender bean = new PresetsPreRender(
                name -> CoreBlockFixtures.types().stream()
                        .filter(type -> type.name().equals(name))
                        .findFirst(),
                new DefaultFluidTypography(ThemeFixture.load(THEME).globalSettings()));
        Block block = ParsedBlockHashTest.parsed(
                ReaderItems.readerD(111).path("markup").asText());
        String printed = ScopeAccess.run(() -> {
            assertThat(bean.preRender(Optional.of("answer"), block, Optional.empty(), ScopeAccess.current()))
                    .contains("answer");
            assertThat(bean.preRender(Optional.empty(), block, Optional.empty(), ScopeAccess.current()))
                    .isEmpty();
            return ScopeAccess.current().assets().printSupportStyles();
        });
        // one tag per call, as WordPress adds one action per block
        assertThat(tags(printed)).hasSize(2).allMatch(css -> css.startsWith(".wp-settings-3b6697ae"));
    }

    @Test
    void twoEqualBlocksPrintTwoTags() {
        // php: two equal groups add two equal tags
        String one = ReaderItems.readerD(111).path("markup").asText();
        assertThat(tags(SupportsPipelines.styled(THEME, one + one).supportStyles()))
                .hasSize(2)
                .containsOnly(ReaderItems.readerD(111).path("after_out").asText());
    }

    /**
     * The fix round's php probes (theme twentytwentyfive, {@code /supports-cases/presets-probes.jsonl}): presets under
     * {@code settings.blocks}, whose kinds with a feature selector on the block type (core/image shadow, border,
     * dimensions; core/button dimensions) print their variables unscoped under that selector, and font-family origin
     * maps, which keep every entry only when every key is a PHP integer key and else only the entry at key 0.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("probeIds")
    void reviewProbesRenderAsWordPress(String id) {
        JsonNode probe = PROBES.stream()
                .filter(p -> p.path("id").asText().equals(id))
                .findFirst()
                .orElseThrow();
        SupportsPipelines.Styled styled =
                SupportsPipelines.styled(THEME, probe.path("markup").asText());
        assertThat(styled.html()).as(id + " html").isEqualTo(probe.path("html").asText());
        List<String> expected = new ArrayList<>();
        probe.path("supportStyles").forEach(t -> expected.add(t.asText()));
        if (probe.has("note")) {
            // README D43: WordPress's only entry injects a top-level rule; it is dropped here
            assertThat(expected).singleElement().asString().contains("}body{display:none;}");
            assertThat(tags(styled.supportStyles())).isEmpty();
            return;
        }
        assertThat(tags(styled.supportStyles())).as(id + " support styles").isEqualTo(expected);
    }

    static List<String> probeIds() {
        return PROBES.stream().map(p -> p.path("id").asText()).toList();
    }

    private static final List<JsonNode> PROBES = probes();

    private static List<JsonNode> probes() {
        try (InputStream in = PresetsTest.class.getResourceAsStream("/supports-cases/presets-probes.jsonl")) {
            List<JsonNode> out = new ArrayList<>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .toList()) {
                if (!line.isBlank()) {
                    out.add(new ObjectMapper().readTree(line));
                }
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void colourAndTypographyFeatureSelectorsTakeTheVariablesButNotTheClasses() {
        // php (a registered qw/selc with selectors root .x-root, color .x-color, typography {root .x-typo}): the
        // colour and typography variables print under the feature selectors, unscoped; the classes stay scoped
        ObjectMapper json = new ObjectMapper();
        try {
            BlockType selc = BlockType.builder("qw/selc")
                    .selectors((ObjectNode) json.readTree(
                            "{\"root\":\".x-root\",\"color\":\".x-color\",\"typography\":{\"root\":\".x-typo\","
                                    + "\"fontSize\":\".x-fs\"}}"))
                    .build();
            JsonNode settings = json.readTree("{\"blocks\":{\"qw/selc\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":"
                    + "\"c\",\"name\":\"N\",\"color\":\"red\"}]},\"gradients\":{\"theme\":[{\"slug\":\"g\",\"name\":"
                    + "\"N\",\"gradient\":\"linear-gradient(red,blue)\"}]}},\"typography\":{\"fontSizes\":{\"theme\":"
                    + "[{\"slug\":\"f\",\"name\":\"N\",\"size\":\"2px\"}]},\"fontFamilies\":{\"theme\":[{\"slug\":"
                    + "\"ff\",\"name\":\"N\",\"fontFamily\":\"serif\"}]}},\"spacing\":{\"spacingSizes\":{\"theme\":"
                    + "[{\"slug\":\"sp\",\"name\":\"N\",\"size\":\"3px\"}]}}}}}");
            PresetStylesheet stylesheet = new PresetStylesheet(
                    new DefaultFluidTypography(ThemeFixture.load(THEME).globalSettings()),
                    name -> name.equals("qw/selc") ? Optional.of(selc) : Optional.empty());
            String css = ScopeAccess.run(() -> stylesheet.css(".H", settings));
            // the helper scopes classes as a descendant :root; a block node's classes use its own selector
            String classRules = (classes(".H .x-root", "color", "color", "color", "c")
                            + classes(".H .x-root", "background-color", "background-color", "color", "c")
                            + classes(".H .x-root", "border-color", "border-color", "color", "c")
                            + classes(".H .x-root", "gradient-background", "background", "gradient", "g")
                            + classes(".H .x-root", "font-size", "font-size", "font-size", "f")
                            + classes(".H .x-root", "font-family", "font-family", "font-family", "ff"))
                    .replace(" :root)", ")");
            assertThat(css)
                    .isEqualTo(".H .x-root{--wp--preset--spacing--sp: 3px;}.x-color{--wp--preset--color--c: red;"
                            + "--wp--preset--gradient--g: linear-gradient(red,blue);}.x-typo{--wp--preset--font-size--f:"
                            + " 2px;--wp--preset--font-family--ff: serif;}"
                            + classRules);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void phpIntegerKeys() {
        for (String key : new String[] {"0", "7", "-1", "12", "9223372036854775807", "-9223372036854775808"}) {
            assertThat(PresetStylesheet.phpIntegerKey(key)).as(key).isTrue();
        }
        for (String key :
                new String[] {"", "k", "01", "-0", " 1", "1.0", "9223372036854775808", "99999999999999999999", "-"}) {
            assertThat(PresetStylesheet.phpIntegerKey(key)).as(key).isFalse();
        }
    }

    static final String ALL_KINDS = group("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"c\",\"color\":\"#111\","
            + "\"name\":\"n\"}]},\"gradients\":{\"custom\":[{\"slug\":\"g\",\"gradient\":\"linear-gradient(red,blue)\","
            + "\"name\":\"n\"}]},\"duotone\":{\"custom\":[{\"slug\":\"d\",\"colors\":[\"#000\",\"#fff\"],\"name\":\"n\"}]}},"
            + "\"typography\":{\"fontSizes\":{\"custom\":[{\"slug\":\"fs\",\"size\":\"12px\",\"name\":\"n\"}]},"
            + "\"fontFamilies\":{\"custom\":[{\"slug\":\"ff\",\"fontFamily\":\"serif\",\"name\":\"n\"}]}},"
            + "\"spacing\":{\"spacingSizes\":{\"custom\":[{\"slug\":\"sp\",\"size\":\"3px\",\"name\":\"n\"}]}},"
            + "\"shadow\":{\"presets\":{\"custom\":[{\"slug\":\"sh\",\"shadow\":\"1px 1px red\",\"name\":\"n\"}]}},"
            + "\"border\":{\"radiusSizes\":{\"custom\":[{\"slug\":\"r\",\"size\":\"4px\",\"name\":\"n\"}]}},"
            + "\"dimensions\":{\"aspectRatios\":{\"custom\":[{\"slug\":\"ar\",\"ratio\":\"1/1\",\"name\":\"n\"}]},"
            + "\"dimensionSizes\":{\"custom\":[{\"slug\":\"ds\",\"size\":\"10px\",\"name\":\"n\"}]}}}");

    /** A {@code core/group} with {@code settings}, as the readers wrote them. */
    static String group(String settings) {
        return "<!-- wp:group {\"settings\":" + settings
                + "} --><div class=\"wp-block-group\"></div><!-- /wp:group -->";
    }

    /** The class rules of one class suffix for {@code slugs}, as WordPress prints them. */
    static String classes(String scope, String suffix, String property, String variable, String... slugs) {
        StringBuilder out = new StringBuilder();
        for (String slug : slugs) {
            out.append(":where(")
                    .append(scope)
                    .append(" :root).has-")
                    .append(slug)
                    .append('-')
                    .append(suffix)
                    .append('{')
                    .append(property)
                    .append(": var(--wp--preset--")
                    .append(variable)
                    .append("--")
                    .append(slug)
                    .append(") !important;}");
        }
        return out.toString();
    }

    /** The CSS of each bare style tag printed support styles hold. */
    static List<String> tags(String printed) {
        List<String> out = new ArrayList<>();
        int at = 0;
        while ((at = printed.indexOf("<style>", at)) >= 0) {
            int end = printed.indexOf("</style>\n", at);
            out.add(printed.substring(at + 7, end));
            at = end + 9;
        }
        return out;
    }
}
