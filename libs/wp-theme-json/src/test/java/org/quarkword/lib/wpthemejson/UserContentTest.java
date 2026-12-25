package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The user origin read from the user's global styles post. Expected values are WordPress's answers for the same
 * content (the post answered in memory to a booted WordPress).
 */
class UserContentTest {

    static final ThemeJsonEnvironment ENV = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());
    static final String DECODE = "Error when decoding a theme.json schema for user data. ";

    private static String read(String content) {
        return UserContent.read(ENV, content).data().rawData().toString();
    }

    private static List<String> warnings(String content) {
        return UserContent.read(ENV, content).warnings();
    }

    @Test
    void ha7FlagRequired() {
        assertThat(read("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"}}}"))
                .isEqualTo("{\"version\":3}");
        assertThat(read("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\""
                        + "red\"}}}"))
                .isEqualTo("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"}}}");
        assertThat(UserContent.read(ENV, "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true}")
                        .data()
                        .origin())
                .isEqualTo(Origin.CUSTOM);
    }

    @Test
    void ha7FlagIsATruthyValue() {
        String styles = ",\"styles\":{\"color\":{\"text\":\"red\"}}}";
        String used = "{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"}}}";
        assertThat(read("{\"version\":3,\"isGlobalStylesUserThemeJSON\":1" + styles))
                .isEqualTo(used);
        assertThat(read("{\"version\":3,\"isGlobalStylesUserThemeJSON\":[0]" + styles))
                .isEqualTo(used);
        for (String flag : List.of("false", "\"0\"", "null")) {
            assertThat(read("{\"version\":3,\"isGlobalStylesUserThemeJSON\":" + flag + styles))
                    .as(flag)
                    .isEqualTo("{\"version\":3}");
        }
    }

    @Test
    void ha7InvalidJsonWarns() {
        String text = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":";
        assertThat(read(text)).isEqualTo("{\"version\":3}");
        assertThat(warnings(text)).containsExactly(DECODE + "Syntax error");
        assertThat(warnings("")).containsExactly(DECODE + "Syntax error");
        assertThat(warnings("[".repeat(600) + "]".repeat(600)))
                .containsExactly(DECODE + "Maximum stack depth exceeded");
        assertThat(warnings("\"\\ud800\""))
                .containsExactly(DECODE + "Single unpaired UTF-16 surrogate in unicode escape");
        // a closing bracket of the other kind where the container may end
        for (String text3 : List.of("[}", "{]", "[1}", "{\"a\":1]", "{\"a\":[}", "[[}]")) {
            assertThat(warnings(text3))
                    .as(text3)
                    .containsExactly(DECODE + "State mismatch (invalid or malformed JSON)");
        }
        for (String text3 : List.of("[1,}", "{\"a\":}", "}", "]")) {
            assertThat(warnings(text3)).as(text3).containsExactly(DECODE + "Syntax error");
        }
        // valid JSON that is no flagged object reads as empty without a warning
        for (String text2 : List.of("null", "5", "[1,2]")) {
            assertThat(read(text2)).isEqualTo("{\"version\":3}");
            assertThat(warnings(text2)).isEmpty();
        }
    }

    @Test
    void hc16Version2Migrates() {
        assertThat(read("{\"version\":2,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"typography\":{\"fo"
                        + "ntSizes\":"
                        + "[{\"slug\":\"x\",\"size\":\"9px\",\"name\":\"X\"}]}},\"styles\":{\"color\":{"
                        + "\"text\":\"red\"}}}"))
                .isEqualTo("{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":{\"custom\":[{\"slug\":\"x\","
                        + "\"size\":\"9px\",\"name\":\"X\"}]}}},\"styles\":{\"color\":{\"text\":\"red\"}}}");
        // a flagged document without version is emptied, as every document without one
        assertThat(read("{\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"red\"}}}"))
                .isEqualTo("{\"version\":3}");
    }

    @Test
    void seededContentReadsEmpty() {
        assertThat(UserContent.SEEDED_CONTENT).isEqualTo("{\"version\": 3, \"isGlobalStylesUserThemeJSON\": true }");
        assertThat(read(UserContent.SEEDED_CONTENT)).isEqualTo("{\"version\":3}");
        assertThat(warnings(UserContent.SEEDED_CONTENT)).isEmpty();
    }

    @Test
    void userSpacingScaleIsConstructedOnce() {
        assertThat(read("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"spacing\":{\"spacingScale"
                        + "\":"
                        + "{\"operator\":\"+\",\"increment\":1,\"steps\":3,\"mediumStep\":2,\"unit\":\"px\"},"
                        + "\"spacingSizes\":[{\"slug\":\"own\",\"size\":\"1px\",\"name\":\"Own\"}]}}}"))
                .isEqualTo("{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"custom\":{\"operator\":\"+\","
                        + "\"increment\":1,\"steps\":3,\"mediumStep\":2,\"unit\":\"px\"}},\"spacingSizes\":{\"custom\":"
                        + "["
                        + "{\"slug\":\"own\",\"size\":\"1px\",\"name\":\"Own\"},{\"name\":\"Small\",\"slug\":\"40\","
                        + "\"size\":\"1px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"2px\"},{\"name\":\"Large\""
                        + ","
                        + "\"slug\":\"60\",\"size\":\"3px\"}]}}}}");
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void readsAsWordPressReads() throws Exception {
        List<String> contents = List.of(
                "{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"}}}",
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":",
                "{\"version\":2,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"typography\":{\"fontSizes\":"
                        + "[{\"slug\":\"x\",\"size\":\"9px\",\"name\":\"X\"}]}}}",
                UserContent.SEEDED_CONTENT);
        List<ParityCases.ParityCase> cases = new java.util.ArrayList<>();
        for (int i = 0; i < contents.size(); i++) {
            cases.add(ThemeJsonParityTest.userContentCase("user-" + i, contents.get(i)));
        }
        OriginsParity.assertMatch(cases);
    }
}
