package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Block states: pseudo states of buttons and navigation links, the {@code @mobile} and {@code @tablet}
 * breakpoints with their elements and nested pseudo states, as {@code !important} rules on a {@code wp-states-*}
 * class with the fallback border styles. The verification items as WordPress 7.1.3 recorded them (bt.jsonl, Twenty
 * Twenty-Five), then inputs settled with php through the parity driver ({@code supports_render} and
 * {@code supports_call}, {@code /supports-cases/states-probes.jsonl}; theme {@code viewport} and theme.json viewport
 * overrides as written below).
 */
class StatesTest {

    private static final String THEME = "twentytwentyfive";
    private static final String BUTTON =
            "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\">Go</a></div>";
    private static final String PARAGRAPH_BREAKPOINTS =
            "<!-- wp:paragraph {\"style\":{\"@mobile\":{\"color\":{\"text\":"
                    + "\"m\"}},\"@tablet\":{\"color\":{\"text\":\"t\"}}}} --><p>a</p><!-- /wp:paragraph -->";

    @ParameterizedTest(name = "BT-G{0}")
    @ValueSource(ints = {143, 144, 145, 146, 147, 148, 149, 150, 151, 153, 154, 172})
    void itemsRenderAsWordPressRecordedThem(int g) {
        JsonNode item = ReaderItems.readerD(g);
        SupportsPipelines.Rendered rendered =
                SupportsPipelines.render(THEME, item.path("markup").asText());
        assertThat(rendered.html())
                .as("BT-G" + g + ": " + item.path("title").asText())
                .isEqualTo(item.path("html").asText());
        assertThat(rendered.css())
                .as("BT-G" + g + " stored CSS")
                .isEqualTo(item.path("css").asText());
    }

    @Test
    void aNavigationLinkStoresItsRuleOnTheInstanceClass() {
        // the class and the rule of the recorded item. WordPress renders the link with its core renderer, which only
        // the core blocks module has (README D1; its ElementsWithCoreBlocksTest compares the recorded item); with
        // saved markup the class lands on the first tag here, and php stores the same rule for the same attributes
        JsonNode item = ReaderItems.readerD(152);
        String markup =
                "<!-- wp:navigation-link {\"label\":\"Home\",\"url\":\"https://example.org/\",\"kind\":\"custom\","
                        + "\"style\":{\":hover\":{\"color\":{\"text\":\"#ff0000\"}}}} --><li class=\"wp-block-navigation-item\"><a"
                        + " href=\"https://example.org/\">Home</a></li><!-- /wp:navigation-link -->";
        SupportsPipelines.Rendered rendered = SupportsPipelines.render(THEME, markup);
        assertThat(rendered.css()).isEqualTo(item.path("css").asText());
        assertThat(rendered.html())
                .isEqualTo(
                        "<li class=\"wp-block-navigation-item wp-states-14fdbfcd\"><a href=\"https://example.org/\">Home"
                                + "</a></li>");
        assertThat(item.path("html").asText()).contains("wp-states-14fdbfcd");
    }

    @Test
    void stateSelectorsOfTheRecordedItem() {
        JsonNode item = ReaderItems.readerD(155);
        item.path("result")
                .properties()
                .forEach(e -> assertThat(StateSelector.build(".wp-states-x", e.getKey(), ":hover"))
                        .as(e.getKey())
                        .isEqualTo(e.getValue().asText()));
    }

    @Test
    void presetVariablesOfTheRecordedItem() {
        JsonNode item = ReaderItems.readerD(156);
        assertThat(StateRules.normalizePresetVars(
                        item.path("replay").path("args").path(0)))
                .isEqualTo(item.path("result"));
    }

    static Stream<JsonNode> renderProbes() {
        return rows().stream().filter(r -> r.has("markup"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("renderProbes")
    void probesRenderAsPhpAnswered(JsonNode row) {
        SupportsPipelines.Rendered rendered = SupportsPipelines.render(
                row.path("theme").asText(), row.path("markup").asText());
        assertThat(rendered.html())
                .as(row.path("id").asText())
                .isEqualTo(row.path("html").asText());
        assertThat(rendered.css())
                .as(row.path("id").asText() + " CSS")
                .isEqualTo(row.path("css").asText());
    }

    @Test
    void callsAnswerAsPhp() {
        // wp_build_state_selector with odd selectors (top-level commas, brackets, escapes, trimming, non-text) and
        // wp_normalize_state_preset_vars, compared as wp_json_encode writes the answers
        int calls = 0;
        for (JsonNode row : rows()) {
            if (!row.has("fn")) {
                continue;
            }
            JsonNode args = row.path("args");
            JsonNode ours;
            if ("wp_build_state_selector".equals(row.path("fn").asText())) {
                JsonNode selector = args.get(1);
                ours = OracleJson.MAPPER.valueToTree(StateSelector.build(
                        args.get(0).asText(),
                        selector.isTextual() ? selector.textValue() : null,
                        args.get(2).asText()));
            } else {
                ours = StateRules.normalizePresetVars(args.get(0));
            }
            assertThat(PhpJsonEncode.encode(ours))
                    .as(row.path("id").asText() + " " + args)
                    .isEqualTo(PhpJsonEncode.encode(row.path("result")));
            calls++;
        }
        assertThat(calls).isEqualTo(124);
    }

    @Test
    void theThemesBreakpointsAreTheStates() {
        // php, theme viewport (mobile 600px, tablet 1024px)
        assertThat(SupportsPipelines.render("viewport", PARAGRAPH_BREAKPOINTS))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<p class=\"wp-states-1be43713 wp-block-paragraph\">a</p>",
                        "@media (width <= 600px){.wp-states-1be43713{color:m !important;}}@media (600px < width <="
                                + " 1024px){.wp-states-1be43713{color:t !important;}}"));
    }

    @Test
    void aBreakpointTheThemeDropsIsNoState() {
        // php with a theme.json viewport of mobile 500px and an invalid tablet (only @mobile is kept), then of tablet
        // 50em alone (only @tablet)
        assertThat(renderWithViewport("{\"mobile\":\"500px\",\"tablet\":\"x\"}"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<p class=\"wp-states-5c6a1415 wp-block-paragraph\">a</p>",
                        "@media (width <= 500px){.wp-states-5c6a1415{color:m !important;}}"));
        assertThat(renderWithViewport("{\"tablet\":\"50em\"}"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<p class=\"wp-states-fd88d5a7 wp-block-paragraph\">a</p>",
                        "@media (width <= 50em){.wp-states-fd88d5a7{color:t !important;}}"));
    }

    @Test
    void aValueClosingTheStyleTagIsStoredAsWordPressStoresIt() {
        // php: the stored declaration keeps only what the sanitiser lets through
        assertThat(SupportsPipelines.render(
                                THEME,
                                "<!-- wp:button {\"style\":{\":hover\":{\"color\":{\"text\":\"red</style><script>x</script>\"}}}}"
                                        + " -->" + BUTTON + "<!-- /wp:button -->")
                        .css())
                .isEqualTo(".wp-states-f28cbed4 .wp-block-button__link:hover{color:red !important;}");
    }

    @Test
    void aTwoPostRequestSharesClassesAndRules() {
        // php (bt-151's shape): the same states in a second render of one scope reuse the class; the store holds one
        // rule
        String markup = "<!-- wp:button {\"style\":{\":hover\":{\"color\":{\"text\":\"#123123\"}}}} -->" + BUTTON
                + "<!-- /wp:button -->";
        JsonNode item = ReaderItems.readerD(151);
        SupportsPipelines.Rendered twice = SupportsPipelines.render(THEME, markup + markup);
        assertThat(twice.html()).isEqualTo(item.path("html").asText());
        assertThat(twice.css()).isEqualTo(item.path("css").asText());
    }

    @Test
    void equalStatesInAnotherKeyOrderAreOtherStates() {
        // php: the class hash and the rule order follow the key order, so two buttons of one render whose :hover
        // objects differ only in key order get two classes and two rule sets
        String markup = "<!-- wp:button {\"style\":{\":hover\":{\"color\":{\"text\":\"c\"},\"typography\":"
                + "{\"writingMode\":\"w\"}}}} -->" + BUTTON
                + "<!-- /wp:button --><!-- wp:button {\"style\":{\":hover\":"
                + "{\"typography\":{\"writingMode\":\"w\"},\"color\":{\"text\":\"c\"}}}} -->" + BUTTON
                + "<!-- /wp:button -->";
        assertThat(SupportsPipelines.render(THEME, markup))
                .isEqualTo(new SupportsPipelines.Rendered(
                        BUTTON.replace("wp-block-button\"", "wp-block-button wp-states-6240e1cd\"")
                                + BUTTON.replace("wp-block-button\"", "wp-block-button wp-states-de1b1145\""),
                        ".wp-states-6240e1cd .wp-block-button__link:hover{color:c !important;}.wp-states-6240e1cd:hover"
                                + "{writing-mode:w !important;}.wp-states-de1b1145:hover{writing-mode:w !important;}"
                                + ".wp-states-de1b1145 .wp-block-button__link:hover{color:c !important;}"));
    }

    @Test
    void fallbackBordersFollowTheDeclarations() {
        ObjectNode declarations = OracleJson.MAPPER.createObjectNode();
        declarations.put("border-width", "1px");
        declarations.put("border-top-color", "red");
        declarations.put("border-left-style", "dashed");
        declarations.put("border-left-color", "red");
        assertThat(StatesFilter.fallbackBorder(declarations))
                .containsExactly(Map.entry("border-style", "solid"), Map.entry("border-top-style", "solid"));
        declarations.put("border-style", "dotted");
        assertThat(StatesFilter.fallbackBorder(declarations)).isEmpty();
    }

    private static SupportsPipelines.Rendered renderWithViewport(String viewport) {
        ThemeFixture fixture = ThemeFixture.load(THEME);
        ObjectNode settings = (ObjectNode) fixture.globalSettings().settings();
        try {
            settings.set("viewport", OracleJson.MAPPER.readTree(viewport));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return SupportsPipelines.renderStates(
                new FixedGlobalSettings(settings, fixture.globalSettings().styles(), true), PARAGRAPH_BREAKPOINTS);
    }

    static List<JsonNode> rows() {
        List<JsonNode> rows = new ArrayList<>();
        try (InputStream in = StatesTest.class.getResourceAsStream("/supports-cases/states-probes.jsonl");
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    rows.add(OracleJson.MAPPER.readTree(line));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows;
    }
}
