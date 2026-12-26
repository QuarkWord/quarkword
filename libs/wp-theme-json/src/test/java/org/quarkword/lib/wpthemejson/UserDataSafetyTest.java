package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * WordPress's global styles content filter on QuarkWord's own content: the stored bytes WordPress writes, the
 * content it leaves alone and the content it empties; and the PHP JSON encoding the stored bytes use.
 */
class UserDataSafetyTest {

    private static final ThemeJsonEnvironment ENVIRONMENT = InsecurePropertiesTest.ENVIRONMENT;
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** Hostile user styles saved as a user without {@code unfiltered_html} would save them. */
    static final String KSES_INPUT = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":{\"custom\":[{\"slug\":\"bad\",\"color\":\"red;}body{background:red\",\"name\":\"Bad\"},"
            + "{\"slug\":\"ok\",\"color\":\"#00ff00\",\"name\":\"Ok <b>\"}]}},\"custom\":{\"x\":"
            + "\"</style><script>alert(1)</script>\"},\"bogus\":true},\"styles\":{\"color\":{\"background\":"
            + "\"url(javascript:alert(1))\",\"text\":\"red;}body{x:1\"},\"css\":"
            + "\"body{color:red}</style><script>alert(1)</script>\",\"typography\":{\"fontFamily\":"
            + "\"Arial, \\\"Comic <Sans>\\\"\"},\"background\":{\"backgroundImage\":{\"url\":\"javascript:alert(1)\"}},"
            + "\"elements\":{\"link\":{\"color\":{\"text\":\"expression(alert(1))\"},\":hover\":{\"color\":"
            + "{\"text\":\"#ff0000\"}}}},\"blocks\":{\"core/paragraph\":{\"css\":\"& b{color:red}\",\"color\":"
            + "{\"text\":\"#010101\"}},\"not/ablock\":{\"color\":{\"text\":\"#020202\"}}},\"spacing\":{\"padding\":"
            + "{\"top\":\"var(--wp--preset--spacing--50)\"}},\"foo\":\"bar\"}}";

    /** What WordPress stores for {@link #KSES_INPUT} saved by an author. */
    static final String KSES_AUTHOR = "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":"
            + "\"bad\",\"color\":\"red;}body{background:red\",\"name\":\"Bad\"}]}}},\"styles\":{\"color\":{\"text\":"
            + "\"red;}body{x:1\"},\"typography\":{\"fontFamily\":\"Arial, \\\"Comic \\u003CSans\\u003E\\\"\"},"
            + "\"spacing\":{\"padding\":{\"top\":\"var(--wp--preset--spacing--50)\"}},\"elements\":{\"link\":"
            + "{\":hover\":{\"color\":{\"text\":\"#ff0000\"}}}},\"blocks\":{\"core/paragraph\":{\"color\":{\"text\":"
            + "\"#010101\"}}}},\"isGlobalStylesUserThemeJSON\":true}";

    /** Content WordPress's filter returns as it is, then flagged content without usable data. */
    static final List<String> UNCHANGED = List.of(
            "hello <b>x</b>",
            "{\"isGlobalStylesUserThemeJSON\":false,\"styles\":{\"color\":{\"text\":\"red;}\"}}}",
            "{\"styles\":{\"color\":{\"text\":\"red;}\"}}}",
            "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":",
            "[1]",
            "\"x\"",
            "{\"version\":3,\"isGlobalStylesUserThemeJSON\":\"0\",\"styles\":{\"color\":{\"text\":\"red;}\"}}}");

    static final List<String> EMPTIED = List.of(
            "{\"version\":1,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"palette\":[{\"slug\":"
                    + "\"a\",\"color\":\"#000\"}]}},\"styles\":{\"root\":{\"color\":{\"text\":\"#000\"}}}}",
            "{\"isGlobalStylesUserThemeJSON\":true}",
            "{\"isGlobalStylesUserThemeJSON\":true,\"title\":\"<b>t</b>\",\"styles\":{\"color\":{\"text\":"
                    + "\"<b>red</b>\"}}}");

    static final String EMPTY_STYLES = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true}";

    /** Flagged content holding numbers PHP decodes as infinity, in a style value and in a preset. */
    static final List<String> INFINITE = List.of(
            "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"typography\":{\"lineHeight\":1e999}}}",
            "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"palette\":{\"custom\":"
                    + "[{\"slug\":\"a\",\"color\":1e999,\"name\":\"A\"}]}}}}");

    /** A title (kept as it is) with every kind of character, and numbers PHP writes in its own ways. */
    static final String ENCODING_INPUT = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"title\":"
            + "\"<b>t</b>&\\u00e9/'\\\"\\\\\\u0001\\u007f\\ud83d\\ude00\\t\",\"styles\":{\"typography\":"
            + "{\"lineHeight\":1.0,\"fontSize\":1e25,\"fontWeight\":9223372036854775808,"
            + "\"letterSpacing\":-0.0,\"textColumns\":2}}}";

    static final String ENCODING_OUTPUT = "{\"version\":3,\"title\":\"\\u003Cb\\u003Et\\u003C/b\\u003E\\u0026"
            + "\\u00e9/'\\\"\\\\\\u0001\u007f\\ud83d\\ude00\\t\",\"styles\":{\"typography\":{\"textColumns\":2,"
            + "\"fontSize\":1.0e+25,\"fontWeight\":9.223372036854776e+18,\"letterSpacing\":-0,\"lineHeight\":1}},"
            + "\"isGlobalStylesUserThemeJSON\":true}";

    /** The SHA-256 of what WordPress stored for the hostile user styles saved by an anonymous user. */
    static final String HOSTILE_STORED_SHA256 = "95d15a6bd934c8f5cc92425e03616670768396010399240ee2db8cdfd632c038";

    static String deepCustom(int depth) {
        return "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"custom\":" + "{\"a\":".repeat(depth)
                + "1" + "}".repeat(depth) + "}}";
    }

    private static Optional<String> filter(String content, boolean canEditCss) {
        return GlobalStylesFilter.filter(ENVIRONMENT, content, canEditCss);
    }

    @Test
    void hc46AuthorOutputStoredAsQuoted() {
        assertThat(filter(KSES_INPUT, false)).contains(KSES_AUTHOR);
    }

    @Test
    void hc46EditCssKeepsCssNodesWhole() {
        assertThat(filter(KSES_INPUT, true))
                .contains("{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"bad\","
                        + "\"color\":\"red;}body{background:red\",\"name\":\"Bad\"}]}}},\"styles\":{\"color\":"
                        + "{\"background\":\"url(javascript:alert(1))\",\"text\":\"red;}body{x:1\"},\"css\":"
                        + "\"body{color:red}\\u003C/style\\u003E\\u003Cscript\\u003Ealert(1)\\u003C/script\\u003E\","
                        + "\"typography\":{\"fontFamily\":\"Arial, \\\"Comic \\u003CSans\\u003E\\\"\"},\"background\":"
                        + "{\"backgroundImage\":{\"url\":\"javascript:alert(1)\"}},\"elements\":{\"link\":{\":hover\":"
                        + "{\"color\":{\"text\":\"#ff0000\"}}}},\"blocks\":{\"core/paragraph\":{\"css\":"
                        + "\"\\u0026 b{color:red}\",\"color\":{\"text\":\"#010101\"}}},\"spacing\":{\"padding\":"
                        + "{\"top\":\"var(--wp--preset--spacing--50)\"}}},\"isGlobalStylesUserThemeJSON\":true}");
    }

    @Test
    void hc46UnflaggedOrUndecodableContentUnchanged() {
        for (String content : UNCHANGED) {
            assertThat(filter(content, false)).as(content).contains(content);
        }
    }

    @Test
    void hc46FlaggedContentWithoutUsableDataEmptied() {
        for (String content : EMPTIED) {
            assertThat(filter(content, false)).as(content).contains(EMPTY_STYLES);
        }
    }

    @Test
    void hc46InfinityEmptiesTheContent() {
        for (String content : INFINITE) {
            assertThat(filter(content, false)).as(content).isEmpty();
        }
        // a dropped setting takes its infinity with it
        assertThat(filter(
                        "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"custom\":{\"a\":1e999}}}",
                        false))
                .contains(EMPTY_STYLES);
    }

    @Test
    void hc46DeepCustomDropped() {
        assertThat(filter(deepCustom(505), false)).contains(EMPTY_STYLES);
        // PHP decodes at most 511 nested arrays: deeper content is not JSON to it and stays as it is
        assertThat(filter(deepCustom(510), false)).contains(deepCustom(510));
    }

    @Test
    void hc46HostileUserStylesStoredAsWordPressStoresThem() {
        String stored = filter(InsecurePropertiesTest.hostileContent(), false).orElseThrow();
        assertThat(ParityCases.sha256(stored)).isEqualTo(HOSTILE_STORED_SHA256);
        assertThat(stored).hasSize(676);
    }

    @Test
    void phpJsonWriterEncodesAsJsonEncode() {
        assertThat(filter(ENCODING_INPUT, false)).contains(ENCODING_OUTPUT);
        assertThat(PhpJsonWriter.encode(
                        SheetFixtures.json("{\"a\":{},\"b\":[],\"c\":{\"0\":1,\"1\":2},"
                                + "\"d\":{\"1\":1},\"e\":null,\"f\":false}"),
                        GlobalStylesFilter.FLAGS))
                .contains("{\"a\":[],\"b\":[],\"c\":[1,2],\"d\":{\"1\":1},\"e\":null,\"f\":false}");
    }

    @Test
    void phpJsonWriterFailsWhereJsonEncodeFails() {
        assertThat(PhpJsonWriter.encode(NODES.numberNode(Double.POSITIVE_INFINITY), GlobalStylesFilter.FLAGS))
                .isEmpty();
        assertThat(PhpJsonWriter.encode(NODES.objectNode().put("a", Double.NaN), GlobalStylesFilter.FLAGS))
                .isEmpty();
        assertThat(PhpJsonWriter.encode(nested(512), GlobalStylesFilter.FLAGS))
                .contains("[".repeat(512) + "]".repeat(512));
        assertThat(PhpJsonWriter.encode(nested(513), GlobalStylesFilter.FLAGS)).isEmpty();
    }

    private static JsonNode nested(int depth) {
        JsonNode node = NODES.arrayNode();
        for (int i = 1; i < depth; i++) {
            node = NODES.arrayNode().add(node);
        }
        return node;
    }

    /**
     * The filter on hostile content, saved by an author and by a user who may edit CSS, and on the content it leaves
     * alone, empties or cannot encode: the stored bytes equal WordPress's, the author's are the quoted ones, and the
     * hostile user styles are stored with the SHA-256 recorded when the behaviour was read.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void filterMatchesWordPressForHostileInput() throws Exception {
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put("kses", KSES_INPUT);
        contents.put("hostile", InsecurePropertiesTest.hostileContent());
        for (int i = 0; i < UNCHANGED.size(); i++) {
            contents.put("unchanged-" + i, UNCHANGED.get(i));
        }
        for (int i = 0; i < EMPTIED.size(); i++) {
            contents.put("emptied-" + i, EMPTIED.get(i));
        }
        for (int i = 0; i < INFINITE.size(); i++) {
            contents.put("infinite-" + i, INFINITE.get(i));
        }
        contents.put("deep-custom", deepCustom(505));
        contents.put("encoding", ENCODING_INPUT);
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        contents.forEach((id, content) -> {
            for (boolean editCss : new boolean[] {false, true}) {
                ObjectNode in = NODES.objectNode().put("content", content).put("editCss", editCss);
                cases.add(new ParityCases.ParityCase(
                        "filter-" + id + "-" + editCss, "kses_filter", in, ThemeJsonParityTest.EMPTY));
            }
        });
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        ThemeJsonEnvironment environment = ParityCases.environment(ThemeJsonParityTest.EMPTY, PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        for (ParityCases.ParityCase c : cases) {
            JsonNode wordpress = answers.get(c.id()).value();
            assertThat(wordpress.path("editCss").asBoolean())
                    .as(c.id() + " edit_css")
                    .isEqualTo(c.in().path("editCss").asBoolean());
            assertThat(Functions.comparable(Functions.ours("kses_filter", c.in(), environment)))
                    .as(c.id())
                    .isEqualTo(Functions.comparable(wordpress));
        }
        assertThat(answers.get("filter-kses-false").value().path("value").asText())
                .isEqualTo(KSES_AUTHOR);
        assertThat(ParityCases.sha256(answers.get("filter-hostile-false")
                        .value()
                        .path("value")
                        .asText()))
                .isEqualTo(HOSTILE_STORED_SHA256);
        assertThat(answers.get("filter-infinite-0-false").value().path("value").isBoolean())
                .isTrue();
    }
}
