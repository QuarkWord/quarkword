package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The block metadata: WordPress's answer for core block types and own ones (with {@code -Pwp-parity}; no core
 * selector is written here), and the quirks on own block types.
 */
class BlockMetadataTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** Core block types whose metadata covers every source of a selector. */
    static final List<String> CORE = List.of(
            "core/paragraph",
            "core/button",
            "core/image",
            "core/heading",
            "core/navigation-link",
            "core/table",
            "core/search",
            "core/group",
            "core/site-logo",
            "core/cover",
            "core/list-item",
            "core/icon",
            "core/pullquote");

    /** Own block types registered by the parity session: every way a block can give its selectors. */
    static final String OWN_TYPES = """
            [
              {"name": "qwtj/x", "selectors": {"root": ".wp-block-x, .y"}},
              {"name": "qwtj/feat", "supports": {"__experimentalSelector": ".f1, .f2",
                "color": {"__experimentalSelector": ".c1, .c2", "__experimentalDuotone": "img, .d"},
                "typography": {"__experimentalSelector": "p"}, "spacing": {"__experimentalSelector": ".s"},
                "__experimentalBorder": {"__experimentalSelector": ".b"},
                "dimensions": {"__experimentalSelector": ".dm"},
                "filter": {"duotone": true}, "shadow": {"__experimentalSelector": ".sh"}}},
              {"name": "qwtj/plain", "styles": ["one", "two"]},
              {"name": "qwtj/declared", "selectors": {"color": ".dc", "filter": {"duotone": ".dd"},
                "states": {"-current": ".cur"}}, "supports": {"__experimentalSelector": ".exp",
                "typography": {"__experimentalSelector": ".lost"}, "color": {"__experimentalDuotone": ".olddu"}}},
              {"name": "qwtj/paren", "selectors": {"root": ":is(.a,.b) .c, h1"}, "styles": ["s"]},
              {"name": "qwtj/emptyroot", "selectors": {"root": ""}, "styles": ["e"]},
              {"name": "qwtj/h1", "selectors": {"root": "h1"}},
              {"name": "qwtjcore/x"},
              {"name": "qwtj/duo-old", "supports": {"color": {"__experimentalDuotone": "img"}}},
              {"name": "qwtj/featonly", "selectors": {"typography": {"root": ".t", "letterSpacing": ".ls"},
                "filter": {"duotone": ""}}},
              {"name": "qwtj/nospace", "selectors": {"root": ".a,.b"}, "styles": ["v"]},
              {"name": "qwtj/filteronly", "supports": {"filter": {"duotone": true}}},
              {"name": "qwtj/rootfilter", "selectors": {"root": ".r", "filter": {"duotone": ".fd"}},
                "supports": {"filter": {"duotone": false}}},
              {"name": "qwtj/states-str", "selectors": {"root": ".st", "states": "x"}},
              {"name": "qwtj/spaced", "selectors": {"root": " .sp1 ,  .sp2 "}, "styles": ["z"]},
              {"name": "qwtj/comma-end", "selectors": {"root": ".ce,"}, "styles": ["w"]},
              {"name": "qwtj/heading", "selectors": {"root": "h1, h2, h3, h4, h5, h6"}},
              {"name": "qwtj/feat-root", "selectors": {"root": ".fr"},
                "supports": {"color": {"__experimentalSelector": ".lost2"}}},
              {"name": "qwtj/exp-list", "supports": {"__experimentalSelector": ".e1,.e2",
                "typography": {"__experimentalSelector": " .t1 , .t2"},
                "color": {"__experimentalDuotone": ":is(img,svg), .q"}}},
              {"name": "qwtj/zero", "selectors": {"root": "0"}, "styles": ["0", "zz"]}
            ]
            """;

    /** Block style registrations of the parity session, own and on a core block. */
    static final String OWN_STYLES = """
            {"qwtj/plain": ["reg", "one"], "qwtj/x": ["rx"], "core/group": ["grp-extra"]}
            """;

    static ParityCases.Session ownSession() throws Exception {
        return ParityCases.Session.of("qwtj-empty")
                .withBlockTypes((ArrayNode) OracleJson.MAPPER.readTree(OWN_TYPES))
                .withBlockStyles((ObjectNode) OracleJson.MAPPER.readTree(OWN_STYLES));
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void coreBlocksMatchWordPress() throws Exception {
        compare(ParityCases.Session.of("qwtj-empty"), CORE);
    }

    /** A theme whose style partials add block styles to core blocks. */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void coreBlocksUnderAThemeWithPartialsMatchWordPress() throws Exception {
        compare(ParityCases.Session.of("twentytwentyfive"), CORE);
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ownBlocksMatchWordPress() throws Exception {
        List<String> names = new ArrayList<>();
        OracleJson.MAPPER
                .readTree(OWN_TYPES)
                .forEach(t -> names.add(t.path("name").asText()));
        List<String> blocks = new ArrayList<>(names);
        blocks.add("core/group");
        compare(ownSession(), blocks);
    }

    private static void compare(ParityCases.Session session, List<String> blocks) throws Exception {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        for (String block : blocks) {
            cases.add(new ParityCases.ParityCase(
                    "meta-" + session.theme() + "-" + block,
                    "meta",
                    NODES.objectNode().put("block", block),
                    session));
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        ThemeJsonEnvironment environment = ParityCases.environment(session, PhpSanitizeTitle.ascii());
        for (ParityCases.ParityCase c : cases) {
            JsonNode wordpress = answers.get(c.id()).value();
            assertThat(wordpress.isObject()).as(c.id()).isTrue();
            assertThat(Functions.comparable(Functions.ours("meta", c.in(), environment)))
                    .as(c.id())
                    .isEqualTo(Functions.comparable(wordpress));
        }
    }

    private static BlockMetadata metadata(String json) throws Exception {
        JsonNode type = OracleJson.MAPPER.readTree(json);
        List<String> styles = new ArrayList<>();
        type.path("styles").forEach(s -> styles.add(s.asText()));
        BlockTypeData data =
                new BlockTypeData(type.path("name").asText(), type.get("selectors"), type.get("supports"), styles);
        return ThemeJsonEnvironment.of(List.of(data), PhpSanitizeTitle.ascii())
                .metadata(data.name())
                .orElseThrow();
    }

    @Test
    void ha29SecondPartElementsGetTwoSpaces() throws Exception {
        BlockMetadata m = metadata("{\"name\": \"qwtj/x\", \"selectors\": {\"root\": \".wp-block-x, .y\"}}");
        assertThat(m.selector()).isEqualTo(".wp-block-x, .y");
        assertThat(m.elements().get("heading"))
                .isEqualTo(".wp-block-x h1, .wp-block-x h2, .wp-block-x h3, .wp-block-x h4, .wp-block-x h5,"
                        + " .wp-block-x h6, .y h1,  .y h2,  .y h3,  .y h4,  .y h5,  .y h6");
        assertThat(m.elements().get("h1")).isEqualTo(".wp-block-x h1, .y h1");
        assertThat(m.elements().get("link"))
                .isEqualTo(".wp-block-x a:where(:not(.wp-element-button)), .y a:where(:not(.wp-element-button))");
        assertThat(m.elements().get("button"))
                .isEqualTo(".wp-block-x .wp-element-button, .wp-block-x .wp-block-button__link, .y .wp-element-button,"
                        + "  .y .wp-block-button__link");
    }

    @Test
    void ha29FeatureSelectorsLostWhenSelectorsExist() throws Exception {
        BlockMetadata declared = metadata("{\"name\": \"qwtj/feat-root\", \"selectors\": {\"root\": \".fr\"},"
                + " \"supports\": {\"color\": {\"__experimentalSelector\": \".lost2\"}}}");
        assertThat(Functions.comparable(Functions.metadata(declared).path("selectors")))
                .isEqualTo("{\"root\":\".fr\"}");
        BlockMetadata old = metadata("""
                {"name": "qwtj/feat", "supports": {"__experimentalSelector": ".f1, .f2",
                  "color": {"__experimentalSelector": ".c1, .c2", "__experimentalDuotone": "img, .d"},
                  "typography": {"__experimentalSelector": "p"}, "spacing": {"__experimentalSelector": ".s"},
                  "__experimentalBorder": {"__experimentalSelector": ".b"},
                  "dimensions": {"__experimentalSelector": ".dm"}, "shadow": {"__experimentalSelector": ".sh"}}}
                """);
        assertThat(Functions.comparable(Functions.metadata(old).path("selectors")))
                .isEqualTo("{\"root\":\".f1, .f2\",\"border\":{\"root\":\".f1 .b, .f2 .b\"},"
                        + "\"color\":{\"root\":\".f1 .c1, .f1 .c2, .f2 .c1, .f2 .c2\"},\"dimensions\":{\"root\":"
                        + "\".f1 .dm, .f2 .dm\"},\"spacing\":{\"root\":\".f1 .s, .f2 .s\"},\"typography\":{\"root\":"
                        + "\".f1 p, .f2 p\"}}");
        assertThat(old.duotone()).isEqualTo(".f1 img, .f1 .d, .f2 img, .f2 .d");
    }

    @Test
    void ha29ScalarRootAndDuotoneSelectorsReadAsTheirText() throws Exception {
        assertThat(metadata("{\"name\": \"qwtj/n\", \"selectors\": {\"root\": 5}}")
                        .selector())
                .isEqualTo("5");
        assertThat(metadata("{\"name\": \"qwtj/n\", \"selectors\": {\"root\": 1.5}}")
                        .selector())
                .isEqualTo("1.5");
        assertThat(metadata("{\"name\": \"qwtj/n\", \"selectors\": {\"root\": true}}")
                        .selector())
                .isEqualTo("1");
        assertThat(metadata("{\"name\": \"qwtj/n\", \"selectors\": {\"root\": false}}")
                        .selector())
                .isEmpty();
        assertThat(metadata("{\"name\": \"qwtj/n\", \"selectors\": {\"root\": null}}")
                        .selector())
                .isEqualTo(".wp-block-qwtj-n");
        // WordPress stops on a list: read as absent
        assertThat(metadata("{\"name\": \"qwtj/n\", \"selectors\": {\"root\": [\".a\"]}}")
                        .selector())
                .isEqualTo(".wp-block-qwtj-n");
        String duotone = "{\"name\": \"qwtj/d\", \"selectors\": {\"root\": \".q\"}, \"supports\": {\"color\":"
                + " {\"__experimentalDuotone\": %s}}}";
        assertThat(metadata(duotone.formatted("5")).duotone()).isEqualTo(".q 5");
        assertThat(metadata(duotone.formatted("true")).duotone()).isEqualTo(".q 1");
        assertThat(metadata(duotone.formatted("false")).duotone()).isNull();
        assertThat(metadata(duotone.formatted("0")).duotone()).isNull();
        assertThat(metadata(duotone.formatted("[\"img\"]")).duotone()).isNull();
    }

    @Test
    void variationSelectorsFromBlockJsonThenTheRegistry() throws Exception {
        BlockTypeData type = new BlockTypeData("qwtj/plain", null, null, List.of("one", "two"));
        BlockMetadata m = ThemeJsonEnvironment.of(List.of(type), PhpSanitizeTitle.ascii())
                .withRegisteredStyles(Map.of("qwtj/plain", List.of("reg", "one")))
                .metadata("qwtj/plain")
                .orElseThrow();
        assertThat(m.selector()).isEqualTo(".wp-block-qwtj-plain");
        assertThat(m.styleVariations())
                .containsExactly(
                        Map.entry("one", ".wp-block-qwtj-plain.is-style-one"),
                        Map.entry("two", ".wp-block-qwtj-plain.is-style-two"),
                        Map.entry("reg", ".wp-block-qwtj-plain.is-style-reg"));
        BlockMetadata paren = metadata(
                "{\"name\": \"qwtj/paren\", \"selectors\": {\"root\": \":is(.a,.b) .c, h1\"}, \"styles\": [\"s\"]}");
        assertThat(paren.styleVariations()).containsExactly(Map.entry("s", ":is(.a,.b).is-style-s .c, h1.is-style-s"));
        assertThat(paren.elements().get("h1")).isEqualTo(":is(.a h1,.b) .c h1, h1 h1");
        BlockMetadata zero =
                metadata("{\"name\": \"qwtj/zero\", \"selectors\": {\"root\": \"0\"}, \"styles\": [\"0\"]}");
        assertThat(zero.styleVariations()).containsExactly(Map.entry("0", ".is-style-0"));
        assertThat(metadata("{\"name\": \"qwtjcore/x\"}").selector()).isEqualTo(".wp-block-qwtjx");
        assertThat(metadata("{\"name\": \"qwtj/states-str\", \"selectors\": {\"root\": \".st\", \"states\": \"x\"}}")
                        .states())
                .isNull();
    }
}
