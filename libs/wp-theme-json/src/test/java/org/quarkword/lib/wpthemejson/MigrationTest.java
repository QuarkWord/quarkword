package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wporacle.OracleJson;

/** Schema migration from version 1 and 2 to 3, by origin, with WordPress's answers for QuarkWord's own documents. */
class MigrationTest {

    private static final ThemeJsonEnvironment ENVIRONMENT =
            ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());

    private static JsonNode json(String text) {
        try {
            return OracleJson.MAPPER.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    private static String migrate(String data, Origin origin) {
        return Functions.comparable(ThemeJsonSchema.migrate(json(data), origin));
    }

    private static String construct(String data) {
        return Functions.comparable(ENVIRONMENT.create(json(data), Origin.THEME).rawData());
    }

    private static String compact(String json) {
        return Functions.comparable(json(json));
    }

    /** A document with one setting version 2 renames and font sizes, at the given version. */
    private static String versioned(String version) {
        return "{\"version\":" + version + ",\"settings\":{\"border\":{\"customRadius\":true},"
                + "\"typography\":{\"fontSizes\":[]}}}";
    }

    private static final String MIGRATED_FROM_1 =
            "{\"version\":3,\"settings\":{\"border\":{\"radius\":true},\"typography\":{\"fontSizes\":[],"
                    + "\"defaultFontSizes\":false}}}";
    private static final String MIGRATED_FROM_2 =
            "{\"version\":3,\"settings\":{\"border\":{\"customRadius\":true},\"typography\":{\"fontSizes\":[],"
                    + "\"defaultFontSizes\":false}}}";

    @Test
    void ha13NoVersionIsEmptied() {
        assertThat(migrate("{\"settings\":{\"a\":1}}", Origin.THEME)).isEqualTo("{\"version\":3}");
        assertThat(migrate("{\"settings\":{\"a\":1}}", Origin.CUSTOM)).isEqualTo("{\"version\":3}");
        assertThat(migrate("\"x\"", Origin.THEME)).isEqualTo("{\"version\":3}");
        assertThat(migrate("[1,2]", Origin.THEME)).isEqualTo("{\"version\":3}");
        assertThat(migrate("null", Origin.THEME)).isEqualTo("{\"version\":3}");
        assertThat(construct("{\"settings\":{\"a\":1}}")).isEqualTo("{\"version\":3}");
    }

    @Test
    void ha13NullVersionIsEmptied() {
        assertThat(migrate("{\"version\":null,\"settings\":{\"a\":1}}", Origin.THEME))
                .isEqualTo("{\"version\":3}");
        assertThat(construct("{\"version\":null}")).isEqualTo("{\"version\":3}");
    }

    @Test
    void ha13LooseVersionCompare() {
        for (String two : List.of("\"2\"", "2.0", "\"02\"")) {
            assertThat(migrate(versioned(two), Origin.THEME)).as(two).isEqualTo(MIGRATED_FROM_2);
        }
        for (String one : List.of("1", "1.0", "true", "\" 1\"", "\"1 \"", "\"1e0\"", "\"\\t1\"", "\"+1\"", "\"1.\"")) {
            assertThat(migrate(versioned(one), Origin.THEME)).as(one).isEqualTo(MIGRATED_FROM_1);
        }
        assertThat(construct("{\"version\":true}")).isEqualTo("{\"version\":3}");
        assertThat(construct("{\"version\":\"2\"}")).isEqualTo("{\"version\":3}");
    }

    @Test
    void ha13OtherVersionsPassUnchanged() {
        for (String other :
                List.of("0", "4", "-1", "2.5", "\"1abc\"", "\"0x1\"", "\"\"", "false", "[1]", "{\"a\":1}")) {
            assertThat(migrate(versioned(other), Origin.THEME)).as(other).isEqualTo(compact(versioned(other)));
        }
        for (String kept : List.of("0", "4", "\"1abc\"", "false", "[1]")) {
            assertThat(construct("{\"version\":" + kept + "}"))
                    .as(kept)
                    .isEqualTo(compact("{\"version\":" + kept + "}"));
        }
    }

    @Test
    void ha14V1Renames() {
        // a version 1 document of QuarkWord's and WordPress's answer, recorded when the behaviour was read
        String readerInput = """
                {"version":1,"settings":{"border":{"customRadius":true},"spacing":{"customMargin":true,
                "customPadding":false,"margin":"keep?"},"typography":{"customLineHeight":true,
                "fontSizes":[{"slug":"s","size":"1px"}]},"blocks":{"core/group":{"border":{"customRadius":false}}}},
                "styles":{"x":1}}""";
        assertThat(migrate(readerInput, Origin.THEME)).isEqualTo(compact("""
                {"version":3,"settings":{"border":{"radius":true},"spacing":{"margin":true,"padding":false},
                "typography":{"fontSizes":[{"slug":"s","size":"1px"}],"lineHeight":true,"defaultFontSizes":false},
                "blocks":{"core/group":{"border":{"radius":false}}}},"styles":{"x":1}}"""));
        // an absent target is appended, a present one overwritten in place, a null old value stays, styles untouched
        String v1 = "{\"version\":1,\"settings\":{"
                + "\"border\":{\"customRadius\":true,\"color\":true},"
                + "\"spacing\":{\"customMargin\":true,\"customPadding\":false,\"margin\":\"old\"},"
                + "\"typography\":{\"customLineHeight\":null,\"lineHeight\":\"kept\",\"fontSizes\":[{\"slug\":\"s\","
                + "\"size\":\"1px\"}]},\"color\":{\"custom\":true},"
                + "\"blocks\":{\"core/group\":{\"border\":{\"customRadius\":false,\"radius\":\"x\"},"
                + "\"typography\":{\"customLineHeight\":true}},\"core/paragraph\":\"not-an-object\","
                + "\"core/quote\":{\"spacing\":{\"customPadding\":true}}}},"
                + "\"styles\":{\"border\":{\"customRadius\":\"1px\"},\"spacing\":{\"customMargin\":\"2px\"}}}";
        assertThat(migrate(v1, Origin.THEME)).isEqualTo(compact("""
                {"version":3,"settings":{"border":{"color":true,"radius":true},
                "spacing":{"margin":true,"padding":false},"typography":{"customLineHeight":null,"lineHeight":"kept",
                "fontSizes":[{"slug":"s","size":"1px"}],"defaultFontSizes":false},"color":{"custom":true},
                "blocks":{"core/group":{"border":{"radius":false},"typography":{"lineHeight":true}},
                "core/paragraph":"not-an-object","core/quote":{"spacing":{"padding":true}}}},
                "styles":{"border":{"customRadius":"1px"},"spacing":{"customMargin":"2px"}}}"""));
        // a present target keeps its position, at the root and in a block
        String inPlace = """
                {"version":1,"settings":{"border":{"radius":"x","customRadius":true,"color":true},
                "blocks":{"core/group":{"spacing":{"margin":"m","padding":"p","customMargin":"cm"}}}}}""";
        assertThat(migrate(inPlace, Origin.THEME)).isEqualTo(compact("""
                {"version":3,"settings":{"border":{"radius":true,"color":true},
                "blocks":{"core/group":{"spacing":{"margin":"cm","padding":"p"}}}}}"""));
        // shapes that are not arrays are left alone; a list of block settings is renamed too
        assertThat(migrate("{\"version\":1,\"settings\":\"x\"}", Origin.THEME))
                .isEqualTo("{\"version\":3,\"settings\":\"x\"}");
        assertThat(migrate("{\"version\":1,\"settings\":{\"blocks\":\"x\",\"border\":\"y\"}}", Origin.THEME))
                .isEqualTo("{\"version\":3,\"settings\":{\"blocks\":\"x\",\"border\":\"y\"}}");
        assertThat(migrate(
                        "{\"version\":1,\"settings\":{\"blocks\":[{\"border\":{\"customRadius\":true}}]}}",
                        Origin.THEME))
                .isEqualTo("{\"version\":3,\"settings\":{\"blocks\":[{\"border\":{\"radius\":true}}]}}");
    }

    @Test
    void ha15V2ToV3ByOrigin() {
        String v2 = "{\"version\":2,\"settings\":{\"typography\":{\"fontSizes\":[]},\"spacing\":{\"spacingSizes\":[],"
                + "\"spacingScale\":{\"steps\":2}}}}";
        String gated = "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[],\"defaultFontSizes\":false},"
                + "\"spacing\":{\"spacingSizes\":[],\"defaultSpacingSizes\":false}}}";
        for (Origin origin : List.of(Origin.THEME, Origin.DEFAULT, Origin.BLOCKS, Origin.of("nope"))) {
            assertThat(migrate(v2, origin)).as(origin.key()).isEqualTo(gated);
        }
        assertThat(migrate(v2, Origin.CUSTOM))
                .isEqualTo("{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[]},\"spacing\":{"
                        + "\"spacingSizes\":[],\"spacingScale\":{\"steps\":2}}}}");
        // present gates are overwritten in place
        assertThat(migrate(
                        "{\"version\":2,\"settings\":{\"typography\":{\"fontSizes\":[],\"defaultFontSizes\":true},"
                                + "\"spacing\":{\"spacingScale\":{\"steps\":2},\"defaultSpacingSizes\":true,"
                                + "\"spacingSizes\":[]}}}",
                        Origin.THEME))
                .isEqualTo("{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[],\"defaultFontSizes\":false},"
                        + "\"spacing\":{\"defaultSpacingSizes\":false,\"spacingSizes\":[]}}}");
        // null sizes are not set: no gate
        String nulls = "{\"version\":2,\"settings\":{\"typography\":{\"fontSizes\":null},\"spacing\":{"
                + "\"spacingSizes\":null,\"spacingScale\":null}}}";
        assertThat(migrate(nulls, Origin.THEME)).isEqualTo(compact(nulls.replace("\"version\":2", "\"version\":3")));
        assertThat(migrate("{\"version\":2,\"settings\":{\"spacing\":{\"spacingScale\":{\"steps\":2}}}}", Origin.THEME))
                .isEqualTo("{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"steps\":2},"
                        + "\"defaultSpacingSizes\":false}}}");
    }

    @Test
    void ha15OnlyRootSettingsCount() {
        String blocks = "{\"version\":2,\"settings\":{\"blocks\":{\"core/group\":{\"typography\":{\"fontSizes\":[1]},"
                + "\"spacing\":{\"spacingSizes\":[1]}}}}}";
        assertThat(migrate(blocks, Origin.THEME)).isEqualTo(compact(blocks.replace("\"version\":2", "\"version\":3")));
        String strings = "{\"version\":2,\"settings\":{\"typography\":\"x\",\"spacing\":[\"spacingSizes\"]}}";
        assertThat(migrate(strings, Origin.THEME))
                .isEqualTo(compact(strings.replace("\"version\":2", "\"version\":3")));
    }

    @Test
    void migrationNeverChangesItsInput() {
        JsonNode data = json(versioned("1"));
        String before = data.toString();
        ThemeJsonSchema.migrate(data, Origin.THEME);
        assertThat(data.toString()).isEqualTo(before);
        ThemeJson document = ENVIRONMENT.create(data, Origin.CUSTOM);
        ((com.fasterxml.jackson.databind.node.ObjectNode) document.rawData()).put("version", 9);
        assertThat(document.rawData().path("version").intValue()).isEqualTo(3);
        assertThat(document.origin()).isEqualTo(Origin.CUSTOM);
    }
}
