package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Viewport breakpoints and their media queries; expected values are WordPress's answers. */
class ViewportsTest {

    /** Each {@code settings.viewport} value with the breakpoints WordPress keeps for it. */
    static final Map<String, String> BREAKPOINTS = new LinkedHashMap<>();

    static {
        BREAKPOINTS.put("{\"mobile\": \"600px\", \"tablet\": \"64em\"}", "{\"mobile\":\"600px\",\"tablet\":\"64em\"}");
        BREAKPOINTS.put("{\"mobile\": \" 30em \", \"tablet\": \"bogus\"}", "{\"mobile\":\"30em\"}");
        BREAKPOINTS.put(
                "{\"mobile\": \"10rem\", \"tablet\": \"161px\"}", "{\"mobile\":\"10rem\",\"tablet\":\"161px\"}");
        BREAKPOINTS.put("{\"mobile\": \"600.5px\", \"tablet\": \".5em\"}", "{\"mobile\":\"600.5px\"}");
        BREAKPOINTS.put("{\"mobile\": \"\\t600px\\n\", \"tablet\": \"700 px\"}", "{\"mobile\":\"600px\"}");
        BREAKPOINTS.put("{\"mobile\": \"-1px\", \"tablet\": \"0px\"}", "{\"tablet\":\"0px\"}");
        BREAKPOINTS.put("{\"mobile\": \"0600px\", \"tablet\": \"00.5em\"}", "{\"mobile\":\"0600px\"}");
        BREAKPOINTS.put("{\"mobile\": \"600.px\", \"tablet\": \"700.0em\"}", "{\"tablet\":\"700.0em\"}");
        BREAKPOINTS.put(
                "{\"mobile\": \"\\u000b600px\", \"tablet\": \"\\u0000700px\"}",
                "{\"mobile\":\"600px\",\"tablet\":\"700px\"}");
        BREAKPOINTS.put("{\"mobile\": \"900px\", \"tablet\": \"50px\"}", "{\"mobile\":\"900px\"}");
        BREAKPOINTS.put("{\"mobile\": \"800px\", \"tablet\": \"50em\"}", "{\"mobile\":\"800px\"}");
        BREAKPOINTS.put("{\"tablet\": \"300px\"}", "{\"tablet\":\"300px\"}");
        BREAKPOINTS.put("{\"mobile\": \".5px\", \"tablet\": \"1.5px\"}", "{\"mobile\":\".5px\",\"tablet\":\"1.5px\"}");
        BREAKPOINTS.put(
                "{\"mobile\": \"5.px\", \"tablet\": \"1.5.5px\"}", "{\"mobile\":\"480px\",\"tablet\":\"782px\"}");
        BREAKPOINTS.put("{\"mobile\": \"1px\", \"desktop\": \"2px\", \"zz\": 1}", "{\"mobile\":\"1px\"}");
        String defaults = "{\"mobile\":\"480px\",\"tablet\":\"782px\"}";
        BREAKPOINTS.put("{\"mobile\": \"600PX\", \"tablet\": \"64EM\"}", defaults);
        BREAKPOINTS.put("{\"mobile\": \"600\", \"tablet\": 700}", defaults);
        BREAKPOINTS.put("{\"mobile\": \"1e3px\", \"tablet\": \"+5px\"}", defaults);
        BREAKPOINTS.put("{\"mobile\": \"50%\", \"tablet\": \"50vw\"}", defaults);
        BREAKPOINTS.put("{\"mobile\": \"\\u00a0600px\", \"tablet\": \"700px\\u00a0\"}", defaults);
        BREAKPOINTS.put("{\"mobile\": null, \"tablet\": [\"600px\"]}", defaults);
        BREAKPOINTS.put("{}", defaults);
        BREAKPOINTS.put("[\"600px\", \"700px\"]", defaults);
        BREAKPOINTS.put("\"x\"", defaults);
    }

    private static String sanitized(String viewport) {
        return Functions.comparable(Viewports.sanitize(SanitizerTest.json(viewport)));
    }

    @Test
    void ha51Units() {
        assertThat(sanitized("{\"mobile\": \" 30em \", \"tablet\": \"bogus\"}")).isEqualTo("{\"mobile\":\"30em\"}");
        assertThat(sanitized("{\"mobile\": \"600.5px\", \"tablet\": \".5em\"}")).isEqualTo("{\"mobile\":\"600.5px\"}");
        assertThat(sanitized("{\"mobile\": \"10rem\", \"tablet\": \"161px\"}"))
                .isEqualTo("{\"mobile\":\"10rem\",\"tablet\":\"161px\"}");
    }

    @Test
    void ha51TabletMustExceedMobile() {
        assertThat(sanitized("{\"mobile\": \"900px\", \"tablet\": \"50px\"}")).isEqualTo("{\"mobile\":\"900px\"}");
        assertThat(sanitized("{\"mobile\": \"800px\", \"tablet\": \"50em\"}")).isEqualTo("{\"mobile\":\"800px\"}");
    }

    @Test
    void ha51Defaults() {
        assertThat(sanitized("{\"mobile\": \"600PX\", \"tablet\": \"64EM\"}"))
                .isEqualTo("{\"mobile\":\"480px\",\"tablet\":\"782px\"}");
        assertThat(sanitized("\"x\"")).isEqualTo("{\"mobile\":\"480px\",\"tablet\":\"782px\"}");
        assertThat(sanitized("{\"tablet\": \"300px\"}")).isEqualTo("{\"tablet\":\"300px\"}");
    }

    @Test
    void ha51EveryShapeAsWordPressKeepsIt() {
        BREAKPOINTS.forEach(
                (viewport, kept) -> assertThat(sanitized(viewport)).as(viewport).isEqualTo(kept));
    }

    @Test
    void ha51MediaQueries() {
        assertThat(Viewports.mediaQueries(SanitizerTest.json("{\"mobile\": \"600px\", \"tablet\": \"64em\"}")))
                .containsExactly(
                        Map.entry("@mobile", "@media (width <= 600px)"),
                        Map.entry("@tablet", "@media (600px < width <= 64em)"),
                        Map.entry("@desktop", "@media (width > 64em)"));
        assertThat(Viewports.mediaQueries(SanitizerTest.json("{\"tablet\": \"1000px\"}")))
                .containsExactly(
                        Map.entry("@tablet", "@media (width <= 1000px)"),
                        Map.entry("@desktop", "@media (width > 1000px)"));
        assertThat(Viewports.mediaQueries(SanitizerTest.json("{\"mobile\": \"300px\"}")))
                .containsExactly(
                        Map.entry("@mobile", "@media (width <= 300px)"),
                        Map.entry("@desktop", "@media (width > 300px)"));
        assertThat(Viewports.mediaQueries(SanitizerTest.json("null")))
                .containsExactly(
                        Map.entry("@mobile", "@media (width <= 480px)"),
                        Map.entry("@tablet", "@media (480px < width <= 782px)"),
                        Map.entry("@desktop", "@media (width > 782px)"));
    }

    @Test
    void ha51StyleViewportKeysFollowTheBreakpoints() {
        String styles = "\"styles\": {\"blocks\": {\"core/group\": {\"@mobile\": {\"color\": {\"text\": \"m\"}},"
                + " \"@tablet\": {\"color\": {\"text\": \"t\"}}}}, \"elements\": {\"link\": {\"@mobile\":"
                + " {\"color\": {\"text\": \"m\"}}, \"@tablet\": {\"color\": {\"text\": \"t\"}}}}}";
        String mobileOnly = Functions.comparable(SanitizerTest.environment()
                .create(
                        SanitizerTest.json("{\"version\": 3, \"settings\": {\"viewport\": {\"mobile\": \"900px\","
                                + " \"tablet\": \"600px\"}}, " + styles + "}"),
                        Origin.THEME)
                .rawData()
                .path("styles"));
        assertThat(mobileOnly)
                .isEqualTo("{\"blocks\":{\"core/group\":{\"@mobile\":{\"color\":{\"text\":\"m\"}}}},"
                        + "\"elements\":{\"link\":{\"@mobile\":{\"color\":{\"text\":\"m\"}}}}}");
        String byDefault = Functions.comparable(SanitizerTest.environment()
                .create(SanitizerTest.json("{\"version\": 3, " + styles + "}"), Origin.THEME)
                .rawData()
                .path("styles"));
        assertThat(byDefault).contains("@tablet").contains("@mobile");
    }

    @Test
    void ha51ConstructionReplacesTheViewport() {
        assertThat(Functions.comparable(SanitizerTest.environment()
                        .create(
                                SanitizerTest.json("{\"version\": 3, \"settings\": {\"viewport\": \"x\","
                                        + " \"color\": {\"text\": true}}}"),
                                Origin.THEME)
                        .rawData()))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"text\":true},"
                        + "\"viewport\":{\"mobile\":\"480px\",\"tablet\":\"782px\"}}}");
        assertThat(Functions.comparable(SanitizerTest.environment()
                        .create(
                                SanitizerTest.json("{\"version\": 3, \"settings\": {\"viewport\": null}}"),
                                Origin.CUSTOM)
                        .rawData()))
                .isEqualTo("{\"version\":3,\"settings\":{\"viewport\":{\"mobile\":\"480px\",\"tablet\":\"782px\"}}}");
    }
}
