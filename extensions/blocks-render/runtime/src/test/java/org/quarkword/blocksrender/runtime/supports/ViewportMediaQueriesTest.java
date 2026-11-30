package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;

/**
 * {@code WP_Theme_JSON::get_viewport_media_queries} (BS44, BT50): the items of theme {@code viewport} as WordPress
 * 7.1.3 recorded them, reader D's odd settings with the desktop query, and settings settled with php through the
 * parity driver ({@code supports_call}).
 */
class ViewportMediaQueriesTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ViewportMediaQueries QUERIES = new DefaultViewportMediaQueries();

    /** The settings of BS-G286 to BS-G293, in order. */
    private static final List<String> ITEM_SETTINGS = List.of(
            "null",
            "[]",
            "{\"mobile\":\"40em\"}",
            "{\"tablet\":\"900px\"}",
            "{\"mobile\":\"800px\",\"tablet\":\"700px\"}",
            "{\"mobile\":\" 30rem \",\"tablet\":\"1000px\"}",
            "{\"mobile\":\"calc(1px)\",\"tablet\":\"50%\"}",
            "{\"mobile\":500}");

    static Stream<Arguments> items() {
        List<Arguments> out = new ArrayList<>();
        IntStream.rangeClosed(286, 293)
                .forEach(g -> out.add(Arguments.of("BS-G" + g, ITEM_SETTINGS.get(g - 286), g - 271)));
        return out.stream();
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("items")
    void itemsAnswerAsWordPressRecordedThem(String g, String setting, int index) {
        assertThat(tree(QUERIES.of(node(setting), false))).as(g).isEqualTo(ReaderItems.callResult("viewport", index));
    }

    @Test
    void desktopQueryFollowsTheWidestBreakpoint() {
        // BT-G142: reader D's settings with include_desktop
        JsonNode recorded = node(
                "{\"null\":{\"@mobile\":\"@media (width <= 480px)\",\"@tablet\":\"@media (480px < width <= 782px)\",\"@desktop\":\"@media (width > 782px)\"},\"only tablet\":{\"@tablet\":\"@media (width <= 900px)\",\"@desktop\":\"@media (width > 900px)\"},\"tablet<mobile\":{\"@mobile\":\"@media (width <= 900px)\",\"@desktop\":\"@media (width > 900px)\"},\"bad\":{\"@mobile\":\"@media (width <= 480px)\",\"@tablet\":\"@media (480px < width <= 782px)\",\"@desktop\":\"@media (width > 782px)\"},\"rem\":{\"@mobile\":\"@media (width <= 30rem)\",\"@desktop\":\"@media (width > 30rem)\"}}");
        assertThat(desktop("null")).isEqualTo(recorded.get("null"));
        assertThat(desktop("{\"tablet\":\"900px\"}")).isEqualTo(recorded.get("only tablet"));
        assertThat(desktop("{\"mobile\":\"900px\",\"tablet\":\"500px\"}")).isEqualTo(recorded.get("tablet<mobile"));
        assertThat(desktop("{\"mobile\":\"calc(1px)\",\"tablet\":\"50%\"}")).isEqualTo(recorded.get("bad"));
        assertThat(desktop("{\"mobile\":\" 30rem \",\"tablet\":\".5em\"}")).isEqualTo(recorded.get("rem"));
        // BT-G141: the units are kept
        assertThat(desktop("{\"mobile\":\"600px\",\"tablet\":\"64em\"}"))
                .isEqualTo(
                        node(
                                "{\"@mobile\":\"@media (width <= 600px)\",\"@tablet\":\"@media (600px < width <= 64em)\",\"@desktop\":\"@media (width > 64em)\"}"));
    }

    static Stream<Arguments> settled() {
        // php's answers (without desktop)
        String defaults = "{\"@mobile\":\"@media (width <= 480px)\",\"@tablet\":\"@media (480px < width <= 782px)\"}";
        return Stream.of(
                Arguments.of("{\"tablet\":\"900px\",\"mobile\":\"300px\"}", two("300px", "900px")),
                Arguments.of("{\"mobile\":\"12PX\"}", defaults),
                Arguments.of("{\"mobile\":\"12.px\"}", defaults),
                Arguments.of("{\"mobile\":\"-5px\"}", defaults),
                Arguments.of("{\"mobile\":\"+5px\"}", defaults),
                Arguments.of("{\"mobile\":\"1e2px\"}", defaults),
                Arguments.of("{\"mobile\":\"5 px\"}", defaults),
                Arguments.of("{\"mobile\":\"5\"}", defaults),
                Arguments.of("{\"mobile\":\"5vw\"}", defaults),
                Arguments.of("{\"mobile\":true}", defaults),
                Arguments.of("{\"mobile\":[\"5px\"]}", defaults),
                Arguments.of("{\"desktop\":\"900px\"}", defaults),
                Arguments.of("\"str\"", defaults),
                Arguments.of("5", defaults),
                Arguments.of("[\"5px\",\"6px\"]", defaults),
                // PHP's trim: TAB, LF, CR, NUL and VT, not FF or NBSP
                Arguments.of("{\"mobile\":\"\\t5px\\n\"}", one("5px")),
                Arguments.of("{\"mobile\":\"\\u000b5px\"}", one("5px")),
                Arguments.of("{\"mobile\":\"\\u00005px\"}", one("5px")),
                Arguments.of("{\"mobile\":\"5px\\r\"}", one("5px")),
                Arguments.of("{\"mobile\":\"5px\\f\"}", defaults),
                Arguments.of("{\"mobile\":\"5px\\u00a0\"}", defaults),
                Arguments.of("{\"mobile\":\"\\uff11px\"}", defaults),
                Arguments.of("{\"mobile\":\".5rem\"}", one(".5rem")),
                Arguments.of("{\"mobile\":\"0px\"}", one("0px")),
                // tablet only when wider: em and rem count 16px
                Arguments.of("{\"mobile\":\"00.50rem\",\"tablet\":\"8px\"}", one("00.50rem")),
                Arguments.of("{\"mobile\":\"1rem\",\"tablet\":\"16px\"}", one("1rem")),
                Arguments.of("{\"mobile\":\"1rem\",\"tablet\":\"17px\"}", two("1rem", "17px")),
                Arguments.of("{\"mobile\":\"1em\",\"tablet\":\"1rem\"}", one("1em")),
                Arguments.of("{\"mobile\":\"1.5rem\",\"tablet\":\"24.0001px\"}", two("1.5rem", "24.0001px")),
                Arguments.of("{\"mobile\":\"0px\",\"tablet\":\"0.001px\"}", two("0px", "0.001px")),
                Arguments.of(
                        "{\"mobile\":\"123456789012345678901234567890px\",\"tablet\":\"1px\"}",
                        one("123456789012345678901234567890px")),
                Arguments.of("{\"mobile\":\"\",\"tablet\":\"6px\"}", "{\"@tablet\":\"@media (width <= 6px)\"}"),
                Arguments.of("{\"mobile\":null,\"tablet\":\"9px\"}", "{\"@tablet\":\"@media (width <= 9px)\"}"),
                Arguments.of("{\"0\":\"x\",\"mobile\":\"7px\"}", one("7px")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("settled")
    void settingsAsPhpAnswersThem(String setting, String expected) {
        assertThat(tree(QUERIES.of(node(setting), false))).isEqualTo(node(expected));
    }

    @Test
    void currentReadsTheRequestsSettings() {
        ThemeFixture viewport = ThemeFixture.load("viewport");
        String queries = ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            SettingsSnapshot.of(scope, viewport.globalSettings());
            return QUERIES.current(true).toString();
        });
        assertThat(queries)
                .isEqualTo(
                        "{@mobile=@media (width <= 600px), @tablet=@media (600px < width <= 1024px), @desktop=@media (width > 1024px)}");
    }

    private static JsonNode desktop(String setting) {
        return tree(QUERIES.of(node(setting), true));
    }

    private static JsonNode tree(Object value) {
        return JSON.valueToTree(value);
    }

    private static String one(String mobile) {
        return "{\"@mobile\":\"@media (width <= " + mobile + ")\"}";
    }

    private static String two(String mobile, String tablet) {
        return "{\"@mobile\":\"@media (width <= " + mobile + ")\",\"@tablet\":\"@media (" + mobile + " < width <= "
                + tablet + ")\"}";
    }

    private static JsonNode node(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(text, e);
        }
    }
}
