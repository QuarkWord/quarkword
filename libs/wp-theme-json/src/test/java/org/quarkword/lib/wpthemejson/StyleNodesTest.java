package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Setting and style nodes in WordPress's order. Unit expectations are WordPress's answers for the same input on the
 * own block types of {@code style-cases.json} (registered in the php session the same way); the parity methods
 * compare whole theme chains with a booted WordPress.
 */
class StyleNodesTest {

    /** A document with root, element, viewport, pseudo class and variation styles on own block types. */
    static final String DOCUMENT = "{\"version\":3,\"settings\":{\"viewport\":{\"mobile\":\"600px\",\"tablet\":"
            + "\"900px\"},\"color\":{\"palette\":[{\"slug\":\"own\",\"color\":\"#1\"}]},\"blocks\":{\"qwtj/feat\":"
            + "{\"color\":{\"palette\":[{\"slug\":\"f\",\"color\":\"#f\"}]}},\"qwtj/multi\":{\"custom\":{\"a\":1}}}},"
            + "\"styles\":{\"color\":{\"text\":\"#000\"},\"elements\":{\"h1\":{\"color\":{\"text\":\"#000\"},"
            + "\"@mobile\":{\"color\":{\"text\":\"#000\"}}},\"link\":{\"color\":{\"text\":\"#000\"},\":visited\":"
            + "{\"color\":{\"text\":\"#000\"}},\":hover\":{\"color\":{\"text\":\"#000\"}}},\"button\":{\":focus\":"
            + "{\"color\":{\"text\":\"#000\"}}}},\"blocks\":{\"qwtj/feat\":{\"color\":{\"text\":\"#000\"},\"@tablet\":"
            + "{\"color\":{\"text\":\"#000\"}},\"@mobile\":{\"color\":{\"text\":\"#000\"},\"elements\":{\"cite\":"
            + "{\"color\":{\"text\":\"#000\"}},\"link\":{\":hover\":{\"color\":{\"text\":\"#000\"}}}}},\"elements\":"
            + "{\"link\":{\"color\":{\"text\":\"#000\"},\":hover\":{\"color\":{\"text\":\"#000\"}},\":focus\":"
            + "{\"color\":{\"text\":\"#000\"}}},\"heading\":{\"color\":{\"text\":\"#000\"}}}},\"qwtj/multi\":"
            + "{\"color\":{\"text\":\"#000\"},\"variations\":{\"v\":{\"color\":{\"text\":\"#000\"}}}}}}}";

    private static String element(String name) {
        for (String[] element : BlockMetadata.ELEMENTS) {
            if (element[0].equals(name)) {
                return element[1];
            }
        }
        throw new IllegalArgumentException(name);
    }

    /** The own block types of {@code style-cases.json}, as the php sessions register them. */
    static ThemeJsonEnvironment ownEnvironment() {
        try {
            JsonNode all = OracleJson.MAPPER.readTree(ThemeJsonParityTest.STYLE_CASES.toFile());
            List<BlockTypeData> types = new ArrayList<>();
            for (JsonNode type : all.path("blockTypes")) {
                List<String> styles = new ArrayList<>();
                type.path("styles").forEach(s -> styles.add(s.asText()));
                types.add(new BlockTypeData(type.path("name").asText(), type.path("selectors"), null, styles));
            }
            return ThemeJsonEnvironment.of(types, PhpSanitizeTitle.ascii());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Each node as {@code path | selector | media query}. */
    private static List<String> lines(List<StyleNode> nodes) {
        List<String> out = new ArrayList<>();
        for (StyleNode n : nodes) {
            out.add(String.join(".", n.path()) + " | " + n.selector() + " | " + n.mediaQuery());
        }
        return out;
    }

    @Test
    void ha30SettingNodes() {
        List<StyleNode> nodes = ownEnvironment()
                .create(SanitizerTest.json(DOCUMENT), Origin.THEME)
                .settingNodes();
        assertThat(lines(nodes))
                .containsExactly(
                        "settings | :root | null",
                        "settings.blocks.qwtj/feat | .f | null",
                        "settings.blocks.qwtj/multi | .m1, .m2 | null");
        assertThat(nodes.get(0).selectors()).isNull();
        assertThat(nodes.get(1).selectors())
                .hasToString("{\"root\":\".f\",\"color\":\".fc\",\"typography\":{\"root\":\".ft\",\"textIndent\":"
                        + "\".fi\"},\"dimensions\":{\"width\":\".fw\"},\"spacing\":{\"root\":\".f\"},"
                        + "\"border\":\".fb\"}");
        assertThat(ownEnvironment()
                        .create(SanitizerTest.json("{\"version\":3}"), Origin.THEME)
                        .settingNodes())
                .isEmpty();
    }

    @Test
    void ha31OrderOfOwnBlockNodes() {
        ThemeJson document = ownEnvironment().create(SanitizerTest.json(DOCUMENT), Origin.THEME);
        String link = element("link");
        String mobile = "@media (width <= 600px)";
        assertThat(lines(document.styleNodes(false, false)))
                .containsExactly(
                        "styles | body | null",
                        "styles.elements.link | " + link + " | null",
                        "styles.elements.link | " + link + ":visited | null",
                        "styles.elements.link | " + link + ":hover | null",
                        "styles.elements.h1 | h1 | null",
                        "styles.elements.button | " + Selectors.append(element("button"), "") + " | null",
                        "styles.elements.button | " + Selectors.append(element("button"), ":focus") + " | null",
                        "styles.blocks.qwtj/feat | .f | null",
                        "styles.blocks.qwtj/feat.@mobile | .f | " + mobile,
                        "styles.blocks.qwtj/feat.@tablet | .f | @media (600px < width <= 900px)",
                        "styles.blocks.qwtj/feat.elements.link | .f " + link + " | null",
                        "styles.blocks.qwtj/feat.@mobile.elements.link | .f " + link + " | " + mobile,
                        "styles.blocks.qwtj/feat.elements.link | .f " + link + ":hover | null",
                        "styles.blocks.qwtj/feat.@mobile.elements.link | .f " + link + ":hover | " + mobile,
                        "styles.blocks.qwtj/feat.elements.link | .f " + link + ":focus | null",
                        "styles.blocks.qwtj/feat.elements.heading | .f h1, .f h2, .f h3, .f h4, .f h5, .f h6 | null",
                        "styles.blocks.qwtj/feat.@mobile.elements.cite | .f cite | " + mobile,
                        "styles.blocks.qwtj/multi | .m1, .m2 | null");
        StyleNode block = document.styleNodes(false, false).get(7);
        assertThat(block.name()).isEqualTo("qwtj/feat");
        assertThat(block.selectors()).isEqualTo(document.settingNodes().get(1).selectors());
        assertThat(block.variations()).isEmpty();
    }

    @Test
    void ha31RootElementsHaveNoViewportNodes() {
        ThemeJson document = ownEnvironment()
                .create(
                        SanitizerTest.json("{\"version\":3,\"styles\":{\"elements\":{\"h1\":{\"color\":{\"text\":"
                                + "\"red\"},\"@mobile\":{\"color\":{\"text\":\"blue\"}}}}}}"),
                        Origin.THEME);
        // the schema keeps the viewport style, but no node prints it
        assertThat(document.rawData()
                        .at("/styles/elements/h1/@mobile/color/text")
                        .asText())
                .isEqualTo("blue");
        assertThat(lines(document.styleNodes(false, false)))
                .containsExactly("styles | body | null", "styles.elements.h1 | h1 | null");
    }

    @Test
    void blockStyleVariationsListedOnlyWhenAsked() {
        ThemeJson document = ownEnvironment().create(SanitizerTest.json(DOCUMENT), Origin.THEME);
        List<StyleNode> with = document.styleNodes(true, false);
        StyleNode multi = with.get(with.size() - 1);
        assertThat(multi.variations()).hasSize(1);
        StyleNode variation = multi.variations().get(0);
        assertThat(variation.path()).containsExactly("styles", "blocks", "qwtj/multi", "variations", "v");
        assertThat(variation.name()).isEqualTo("v");
        assertThat(variation.selector()).isEqualTo(".m1.is-style-v, .m2.is-style-v");
        assertThat(document.styleNodes(false, false).get(with.size() - 1).variations())
                .isEmpty();
    }

    @Test
    void blockNodesLeftOutWhenAsked() {
        ThemeJson document = ownEnvironment().create(SanitizerTest.json(DOCUMENT), Origin.THEME);
        assertThat(lines(document.styleNodes(false, true)))
                .containsExactlyElementsOf(
                        lines(document.styleNodes(false, false)).subList(0, 7));
    }

    /** Whole theme chains with pseudo classes, states and viewports on WordPress's block types. */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha31Order() throws Exception {
        for (String theme : List.of("qwtj-full", "qwtj-viewport")) {
            ThemeJsonParityTest.OriginContext context = ThemeJsonParityTest.originContext(
                    "nodes-" + theme, theme, theme, null, null, null, null, false, false);
            Map<String, JsonNode> ours = OriginsParity.assertMatch(OriginsParity.cases(
                    context,
                    OriginsParity.calls(
                            "nodes",
                            OriginsParity.call("nodes", "merged", true, "includeVariations", true),
                            "nodes-without-blocks",
                            OriginsParity.call("nodes", "merged", true, "excludeBlockNodes", true))));
            JsonNode nodes = ours.get("nodes-" + theme + "-nodes").path("style");
            // a block's pseudo class and viewport nodes follow the block's own node
            assertThat(nodes.get(0).path("selector").asText()).isEqualTo("body");
            List<String> paths = new ArrayList<>();
            nodes.forEach(n -> paths.add(n.path("path").toString()));
            for (int i = 1; i < paths.size(); i++) {
                String path = paths.get(i);
                if (path.contains("\"@mobile\"") || path.contains("\":hover\"")) {
                    assertThat(paths.subList(0, i)).anyMatch(p -> path.startsWith(p.substring(0, p.length() - 1)));
                }
            }
            assertThat(ours.get("nodes-" + theme + "-nodes-without-blocks").path("style"))
                    .allMatch(n -> !n.path("path").toString().contains("\"blocks\""));
        }
    }
}
