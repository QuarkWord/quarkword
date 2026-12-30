package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The duotone {@code :root} rule of the front end's global styles. Unit tests run on own presets; the parity methods
 * ({@code -Pwp-parity}) render blocks in WordPress and compare the whole {@code global-styles} items.
 */
class DuotoneRootTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** User presets over the own theme's {@code ink}: an own slug not in kebab case, text colours, a replaced slug. */
    private static final String USER = "{\"version\":3,\"settings\":{\"color\":{\"duotone\":["
            + "{\"slug\":\"inkTwo\",\"colors\":[\"#111\",\"#eee\"],\"name\":\"x\"},"
            + "{\"slug\":\"str\",\"colors\":\"unset\",\"name\":\"s\"},"
            + "{\"slug\":\"ink\",\"colors\":\"url(#user)\",\"name\":\"user ink\"},"
            + "{\"slug\":\"num\",\"colors\":5,\"name\":\"n\"},"
            + "{\"slug\":\"Has Space\",\"colors\":[\"#000\",\"#fff\"],\"name\":\"h\"},"
            + "{\"colors\":[\"#000\",\"#fff\"],\"name\":\"noslug\"}]},"
            + "\"blocks\":{\"core/image\":{\"color\":{\"duotone\":"
            + "[{\"slug\":\"blk\",\"colors\":[\"#000\",\"#fff\"]}]}}}}}";

    /** The image block, so the user's block-level preset is kept. */
    private static final ThemeJsonEnvironment ENVIRONMENT = ThemeJsonEnvironment.of(
                    List.of(new BlockTypeData("core/image", null, null, List.of())), PhpSanitizeTitle.ascii())
            .withLimits(UserDataLimits.none());

    private static ThemeJson theme() throws Exception {
        return ENVIRONMENT.create(
                SheetFixtures.json(Files.readString(TestThemes.DIR.resolve("qwtj-full/theme.json"))), Origin.THEME);
    }

    private static ThemeJson withUser() throws Exception {
        ThemeJson merged = theme().merge(ENVIRONMENT.create(SheetFixtures.json(USER), Origin.CUSTOM));
        assertThat(merged.rawData()
                        .path("settings")
                        .path("blocks")
                        .path("core/image")
                        .path("color")
                        .path("duotone"))
                .isNotEmpty();
        return merged;
    }

    @Test
    void ha60UsedPresetsOnly() throws Exception {
        assertThat(DuotoneRoot.css(theme(), List.of("ink")))
                .isEqualTo(":root{--wp--preset--duotone--ink:url(#wp-duotone-ink);}");
        assertThat(DuotoneRoot.css(theme(), List.of("ink", "ink")))
                .isEqualTo(":root{--wp--preset--duotone--ink:url(#wp-duotone-ink);}");
        assertThat(DuotoneRoot.css(theme(), List.of())).isEmpty();
        assertThat(DuotoneRoot.css(theme(), List.of("missing"))).isEmpty();
    }

    @Test
    void ha60StringColors() throws Exception {
        ThemeJson merged = withUser();
        assertThat(DuotoneRoot.css(merged, List.of("str"))).isEqualTo(":root{--wp--preset--duotone--str:unset;}");
        // a later origin's preset of the same slug replaces the earlier one's value
        assertThat(DuotoneRoot.css(merged, List.of("ink"))).isEqualTo(":root{--wp--preset--duotone--ink:url(#user);}");
        assertThat(DuotoneRoot.css(merged, List.of("num")))
                .isEqualTo(":root{--wp--preset--duotone--num:url(#wp-duotone-num);}");
        // first-use order
        assertThat(DuotoneRoot.css(merged, List.of("str", "ink", "str")))
                .isEqualTo(":root{--wp--preset--duotone--str:unset;--wp--preset--duotone--ink:url(#user);}");
    }

    @Test
    void ha60SlugsMatchTheKebabCaseKey() throws Exception {
        ThemeJson merged = withUser();
        assertThat(DuotoneRoot.css(merged, List.of("inkTwo"))).isEmpty();
        assertThat(DuotoneRoot.css(merged, List.of("ink-two")))
                .isEqualTo(":root{--wp--preset--duotone--inkTwo:url(#wp-duotone-ink-two);}");
        assertThat(DuotoneRoot.css(merged, List.of("Has Space"))).isEmpty();
        assertThat(DuotoneRoot.css(merged, List.of("has-space")))
                .isEqualTo(":root{--wp--preset--duotone--Has Space:url(#wp-duotone-has-space);}");
        // a preset without a slug answers the empty slug; block-level presets are never used
        assertThat(DuotoneRoot.css(merged, List.of(""))).isEqualTo(":root{--wp--preset--duotone--:url(#wp-duotone-);}");
        assertThat(DuotoneRoot.css(merged, List.of("blk"))).isEmpty();
    }

    /** An own theme's two presets, one slug not in kebab case. */
    private static final String DUOTONE_THEME = "{\"version\":3,\"settings\":{\"color\":{\"duotone\":["
            + "{\"slug\":\"qw-ink\",\"colors\":[\"#111111\",\"#eeeeee\"],\"name\":\"QW Ink\"},"
            + "{\"slug\":\"qwSea\",\"colors\":[\"#003355\",\"rgba(0, 170, 255, 0.5)\"],\"name\":\"QW Sea\"}]}}}";

    /**
     * A user's presets over it: a slug not in kebab case, text and number colours, the theme's {@code qw-ink} replaced,
     * a slug with a space, no slug, a colour that is a number.
     */
    private static final String DUOTONE_USER = "{\"version\":3,\"settings\":{\"color\":{\"duotone\":["
            + "{\"slug\":\"inkTwo\",\"colors\":[\"#111\",\"#eee\"],\"name\":\"x\"},"
            + "{\"slug\":\"str\",\"colors\":\"unset\",\"name\":\"s\"},"
            + "{\"slug\":\"qw-ink\",\"colors\":[\"#ff0000\",\"#00ff00\"],\"name\":\"user ink\"},"
            + "{\"slug\":\"num\",\"colors\":5,\"name\":\"n\"},"
            + "{\"slug\":\"Has Space\",\"colors\":[\"#000\",\"red\",\"#fff\"],\"name\":\"h\"},"
            + "{\"colors\":[\"#000\",\"#fff\"],\"name\":\"noslug\"},"
            + "{\"slug\":\"num2\",\"colors\":[1,\"#abc\"],\"name\":\"n2\"}]}}}";

    private static ThemeJson duotoneTheme() {
        return ENVIRONMENT.create(SheetFixtures.json(DUOTONE_THEME), Origin.THEME);
    }

    private static ThemeJson duotoneWithUser() {
        return duotoneTheme().merge(ENVIRONMENT.create(SheetFixtures.json(DUOTONE_USER), Origin.CUSTOM));
    }

    /**
     * The editor's duotone variables print every preset of every origin in table order, used or not; WordPress's
     * bytes for the same own presets, after core's.
     */
    @Test
    void allPresetsCssPrintsEveryPreset() {
        assertThat(DuotoneRoot.allPresetsCss(duotoneTheme()))
                .isEqualTo(":root{--wp--preset--duotone--qw-ink:url(#wp-duotone-qw-ink);"
                        + "--wp--preset--duotone--qwSea:url(#wp-duotone-qw-sea);}");
        assertThat(DuotoneRoot.allPresetsCss(duotoneWithUser()))
                .isEqualTo(":root{--wp--preset--duotone--qw-ink:url(#wp-duotone-qw-ink);"
                        + "--wp--preset--duotone--qwSea:url(#wp-duotone-qw-sea);"
                        + "--wp--preset--duotone--inkTwo:url(#wp-duotone-ink-two);"
                        + "--wp--preset--duotone--str:unset;"
                        + "--wp--preset--duotone--num:url(#wp-duotone-num);"
                        + "--wp--preset--duotone--Has Space:url(#wp-duotone-has-space);"
                        + "--wp--preset--duotone--:url(#wp-duotone-);"
                        + "--wp--preset--duotone--num2:url(#wp-duotone-num-2);}");
        assertThat(DuotoneRoot.allPresetsCss(ENVIRONMENT.create(SheetFixtures.json("{\"version\":3}"), Origin.THEME)))
                .isEmpty();
    }

    /** The SVG filter of every preset: its id and its colours as PHP writes them, none for colours that are no list. */
    @Test
    void allPresetFiltersListEveryPresetsColours() {
        assertThat(DuotoneRoot.allPresetFilters(duotoneWithUser()))
                .containsExactly(
                        new DuotoneRoot.PresetFilter("wp-duotone-qw-ink", List.of("#ff0000", "#00ff00")),
                        new DuotoneRoot.PresetFilter("wp-duotone-qw-sea", List.of("#003355", "rgba(0, 170, 255, 0.5)")),
                        new DuotoneRoot.PresetFilter("wp-duotone-ink-two", List.of("#111", "#eee")),
                        new DuotoneRoot.PresetFilter("wp-duotone-str", List.of()),
                        new DuotoneRoot.PresetFilter("wp-duotone-num", List.of()),
                        new DuotoneRoot.PresetFilter("wp-duotone-has-space", List.of("#000", "red", "#fff")),
                        new DuotoneRoot.PresetFilter("wp-duotone-", List.of("#000", "#fff")),
                        new DuotoneRoot.PresetFilter("wp-duotone-num-2", List.of("1", "#abc")));
        // a colour that is itself a list is left out, as the block supports leave it out (WordPress stops with a type
        // error there)
        ThemeJson nested = ENVIRONMENT.create(
                SheetFixtures.json("{\"version\":3,\"settings\":{\"color\":{\"duotone\":[{\"slug\":\"nest\","
                        + "\"colors\":[[\"#000\"],\"#fff\"],\"name\":\"n\"}]}}}"),
                Origin.THEME);
        assertThat(DuotoneRoot.allPresetFilters(nested))
                .containsExactly(new DuotoneRoot.PresetFilter("wp-duotone-nest", List.of("#fff")));
    }

    // parity

    /**
     * Blocks rendered after the front end's global styles: WordPress's {@code global-styles} items, the duotone item
     * last, equal the library's front-end items followed by its duotone rule. The default origin's presets print
     * although the default theme does not offer them (its first and last core preset are used).
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha60DefaultPresetsDespiteGate() throws Exception {
        JsonNode core = OracleJson.MAPPER.readTree(Functions.coreText());
        JsonNode presets = core.path("settings").path("color").path("duotone");
        String firstCore = presets.get(0).path("slug").asText();
        String lastCore = presets.get(presets.size() - 1).path("slug").asText();
        assertThat(firstCore).isNotEqualTo(lastCore);
        compare("tt5-duotone", List.of(image(firstCore), cover(lastCore)), List.of(firstCore, lastCore), 2);
        // the own theme styles every image with its own preset: an image without the attribute uses it too
        String own = compare("full-duotone", List.of(image("ink"), plainImage()), List.of("ink", "ink"), 1);
        assertThat(own).isEqualTo(":root{--wp--preset--duotone--ink:url(#wp-duotone-ink);}");
        compare("full", List.of(image(firstCore), image("ink"), image(firstCore)), List.of(firstCore, "ink"), 2);
        compare("full", List.of(plainImage()), List.of("ink"), 1);
        compare("u-palette", List.of(image("missing")), List.of("missing"), 0);
    }

    /**
     * WordPress's items for the blocks against the library's for the used slugs; returns the duotone item, which holds
     * {@code presets} declarations (none: there is no duotone item).
     */
    private static String compare(String id, List<String> blocks, List<String> used, int presets) throws Exception {
        GlobalStylesheetTest.Caller caller = GlobalStylesheetTest.caller(id);
        ObjectNode in = caller.in().put("onDemand", true);
        ArrayNode markup = in.putArray("blocks");
        blocks.forEach(markup::add);
        JsonNode wordpress = ParityCases.runEach(List.of(caller.parity("duotone", "duotone_page", in)))
                .get("duotone")
                .value();
        // the blocks rendered after the items were added enqueue their styles: the items saw an empty queue
        in.putArray("queue");
        ArrayNode slugs = in.putArray("usedDuotone");
        used.forEach(slugs::add);
        JsonNode ours = Functions.ours("duotone_page", in, caller.environment());
        assertThat(ours.path("parts")).as(id).isEqualTo(wordpress.path("parts"));
        String last =
                wordpress.path("parts").get(wordpress.path("parts").size() - 1).asText();
        List<String> declarations = new ArrayList<>(List.of(last.split("--wp--preset--duotone--", -1)));
        if (presets == 0) {
            assertThat(last).as(id).doesNotStartWith(":root{--wp--preset--duotone--");
            return "";
        }
        assertThat(last).as(id).startsWith(":root{");
        assertThat(declarations).as(id).hasSize(presets + 1);
        return last;
    }

    private static String image(String slug) {
        ObjectNode attributes = NODES.objectNode();
        attributes.putObject("style").putObject("color").put("duotone", "var:preset|duotone|" + slug);
        return "<!-- wp:image " + attributes + " --><figure class=\"wp-block-image\"><img src=\"x.png\" alt=\"\"/>"
                + "</figure><!-- /wp:image -->";
    }

    private static String plainImage() {
        return "<!-- wp:image --><figure class=\"wp-block-image\"><img src=\"y.png\" alt=\"\"/></figure>"
                + "<!-- /wp:image -->";
    }

    private static String cover(String slug) {
        ObjectNode attributes = NODES.objectNode();
        attributes.putObject("style").putObject("color").put("duotone", "var:preset|duotone|" + slug);
        return "<!-- wp:cover " + attributes + " --><div class=\"wp-block-cover\"></div><!-- /wp:cover -->";
    }
}
