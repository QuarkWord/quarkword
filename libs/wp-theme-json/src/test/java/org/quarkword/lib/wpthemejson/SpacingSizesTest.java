package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/** Spacing sizes from a spacing scale and their merge with explicit sizes; expected values are WordPress's answers. */
class SpacingSizesTest {

    /** Each scale with WordPress's sizes for it. */
    static final Map<String, String> SCALES = new LinkedHashMap<>();

    static {
        SCALES.put(
                "{\"operator\": \"*\", \"increment\": 1.6, \"steps\": 7, \"mediumStep\": 2, \"unit\": \"rem\"}",
                "[{\"name\": \"2X-Small\", \"slug\": \"20\", \"size\": \"0.49rem\"},"
                        + " {\"name\": \"X-Small\", \"slug\": \"30\", \"size\": \"0.78rem\"},"
                        + " {\"name\": \"Small\", \"slug\": \"40\", \"size\": \"1.25rem\"},"
                        + " {\"name\": \"Medium\", \"slug\": \"50\", \"size\": \"2rem\"},"
                        + " {\"name\": \"Large\", \"slug\": \"60\", \"size\": \"3.2rem\"},"
                        + " {\"name\": \"X-Large\", \"slug\": \"70\", \"size\": \"5.12rem\"},"
                        + " {\"name\": \"2X-Large\", \"slug\": \"80\", \"size\": \"8.19rem\"}]");
        SCALES.put(
                "{\"operator\": \"+\", \"increment\": 0.5, \"steps\": 5, \"mediumStep\": 1, \"unit\": \"em\"}",
                "[{\"name\": \"Small\", \"slug\": \"40\", \"size\": \"0.5em\"}, {\"name\":"
                        + " \"Medium\", \"slug\": \"50\","
                        + " \"size\": \"1em\"}, {\"name\": \"Large\", \"slug\": \"60\", \"size\":"
                        + " \"1.5em\"}, {\"name\":"
                        + " \"X-Large\", \"slug\": \"70\", \"size\": \"2em\"}, {\"name\":"
                        + " \"2X-Large\", \"slug\": \"80\","
                        + " \"size\": \"2.5em\"}]");
        SCALES.put(
                "{\"operator\": \"+\", \"increment\": 1, \"steps\": 10, \"mediumStep\": 2, \"unit\": \"px\"}",
                "[{\"name\": \"Small\", \"slug\": \"40\", \"size\": \"1px\"}, {\"name\": \"Medium\", \"slug\": \"50\","
                        + " \"size\": \"2px\"}, {\"name\": \"Large\", \"slug\": \"60\", \"size\": \"3px\"}, {\"name\":"
                        + " \"X-Large\", \"slug\": \"70\", \"size\": \"4px\"}, {\"name\":"
                        + " \"2X-Large\", \"slug\": \"80\","
                        + " \"size\": \"5px\"}, {\"name\": \"3X-Large\", \"slug\": \"90\", \"size\":"
                        + " \"6px\"}, {\"name\":"
                        + " \"4X-Large\", \"slug\": \"100\", \"size\": \"7px\"}, {\"name\":"
                        + " \"5X-Large\", \"slug\": \"110\","
                        + " \"size\": \"8px\"}, {\"name\": \"6X-Large\", \"slug\": \"120\","
                        + " \"size\": \"9px\"}, {\"name\":"
                        + " \"7X-Large\", \"slug\": \"130\", \"size\": \"10px\"}]");
        SCALES.put(
                "{\"operator\": \"*\", \"increment\": 0.5, \"steps\": 3, \"mediumStep\": 4, \"unit\": \"Rem Units\"}",
                "[{\"name\": \"Small\", \"slug\": \"40\", \"size\": \"2rem-units\"}, {\"name\": \"Medium\", \"slug\":"
                        + " \"50\", \"size\": \"4rem-units\"}, {\"name\": \"Large\", \"slug\": \"60\", \"size\":"
                        + " \"8rem-units\"}]");
        SCALES.put(
                "{\"operator\": \"*\", \"increment\": 2, \"steps\": 1, \"mediumStep\": 1, \"unit\": \"%\"}",
                "[{\"name\": \"Medium\", \"slug\": \"50\", \"size\": \"1%\"}]");
        SCALES.put("{\"operator\": \"*\", \"increment\": 2, \"steps\": 0, \"mediumStep\": 1, \"unit\": \"px\"}", "[]");
        SCALES.put("{\"operator\": \"-\", \"increment\": 2, \"steps\": 3, \"mediumStep\": 1, \"unit\": \"px\"}", "[]");
        SCALES.put(
                "{\"operator\": \"*\", \"increment\": 1.6, \"steps\": 12, \"mediumStep\": 2, \"unit\": \"rem\"}",
                "[{\"name\": \"3X-Small\", \"slug\": \"10\", \"size\": \"0.31rem\"},"
                        + " {\"name\": \"2X-Small\", \"slug\": \"20\", \"size\": \"0.49rem\"},"
                        + " {\"name\": \"X-Small\", \"slug\": \"30\", \"size\": \"0.78rem\"},"
                        + " {\"name\": \"Small\", \"slug\": \"40\", \"size\": \"1.25rem\"},"
                        + " {\"name\": \"Medium\", \"slug\": \"50\", \"size\": \"2rem\"},"
                        + " {\"name\": \"Large\", \"slug\": \"60\", \"size\": \"3.2rem\"},"
                        + " {\"name\": \"X-Large\", \"slug\": \"70\", \"size\": \"5.12rem\"},"
                        + " {\"name\": \"2X-Large\", \"slug\": \"80\", \"size\": \"8.19rem\"},"
                        + " {\"name\": \"3X-Large\", \"slug\": \"90\", \"size\": \"13.11rem\"},"
                        + " {\"name\": \"4X-Large\", \"slug\": \"100\", \"size\": \"20.97rem\"},"
                        + " {\"name\": \"5X-Large\", \"slug\": \"110\", \"size\": \"33.55rem\"}]");
        SCALES.put("{\"steps\": 3}", "[]");
        // the medium size keeps the text it was given; numeric strings count, only the integer 0 steps is refused
        SCALES.put(
                "{\"operator\": \"+\", \"increment\": \"0.5\", \"steps\": 5, \"mediumStep\": \" 1\", \"unit\": \"px\"}",
                "[{\"name\": \"Small\", \"slug\": \"40\", \"size\": \"0.5px\"}, {\"name\":"
                        + " \"Medium\", \"slug\": \"50\","
                        + " \"size\": \" 1px\"}, {\"name\": \"Large\", \"slug\": \"60\", \"size\":"
                        + " \"1.5px\"}, {\"name\":"
                        + " \"X-Large\", \"slug\": \"70\", \"size\": \"2px\"}, {\"name\":"
                        + " \"2X-Large\", \"slug\": \"80\","
                        + " \"size\": \"2.5px\"}]");
        SCALES.put(
                "{\"operator\": \"+\", \"increment\": 1, \"steps\": \"0\", \"mediumStep\": 2, \"unit\": \"px\"}",
                "[{\"name\": \"Medium\", \"slug\": \"50\", \"size\": \"2px\"}]");
        SCALES.put(
                "{\"operator\": \"*\", \"increment\": -2, \"steps\": 5, \"mediumStep\": 2, \"unit\": \"px\"}",
                "[{\"name\": \"Medium\", \"slug\": \"50\", \"size\": \"2px\"}, {\"name\": \"Large\", \"slug\": \"60\","
                        + " \"size\": \"-1px\"}, {\"name\": \"X-Large\", \"slug\": \"70\", \"size\":"
                        + " \"0.5px\"}, {\"name\":"
                        + " \"2X-Large\", \"slug\": \"80\", \"size\": \"-0.25px\"}, {\"name\": \"3X-Large\", \"slug\":"
                        + " \"90\", \"size\": \"0.13px\"}]");
        SCALES.put(
                "{\"operator\": \"+\", \"increment\": 1, \"steps\": 13, \"mediumStep\": 1e20, \"unit\": \"px\"}",
                "[{\"name\": \"3X-Small\", \"slug\": \"10\", \"size\": \"1.0E+20px\"}, {\"name\":"
                        + " \"2X-Small\", \"slug\":"
                        + " \"20\", \"size\": \"1.0E+20px\"}, {\"name\": \"X-Small\", \"slug\": \"30\", \"size\":"
                        + " \"1.0E+20px\"}, {\"name\": \"Small\", \"slug\": \"40\", \"size\":"
                        + " \"1.0E+20px\"}, {\"name\":"
                        + " \"Medium\", \"slug\": \"50\", \"size\": \"1.0E+20px\"}, {\"name\":"
                        + " \"Large\", \"slug\": \"60\","
                        + " \"size\": \"1.0E+20px\"}, {\"name\": \"X-Large\", \"slug\": \"70\","
                        + " \"size\": \"1.0E+20px\"},"
                        + " {\"name\": \"2X-Large\", \"slug\": \"80\", \"size\": \"1.0E+20px\"},"
                        + " {\"name\": \"3X-Large\","
                        + " \"slug\": \"90\", \"size\": \"1.0E+20px\"}, {\"name\": \"4X-Large\","
                        + " \"slug\": \"100\", \"size\":"
                        + " \"1.0E+20px\"}, {\"name\": \"5X-Large\", \"slug\": \"110\", \"size\": \"1.0E+20px\"}]");
    }

    /** Documents with spacing scales: each is also a parity case. */
    static final String SCALE_WITH_SIZES = "{\"version\": 3, \"settings\": {\"spacing\": {\"spacingScale\":"
            + " {\"operator\": \"+\", \"increment\": 1, \"steps\": 3, \"mediumStep\": 2, \"unit\":"
            + " \"px\"}, \"spacingSizes\": [{\"slug\": \"50\", \"size\": \"X\"}, {\"slug\": \"big\","
            + " \"size\": \"Y\"}, {\"slug\": \"05\", \"size\": \"Z\"}]}}}";

    static final String SCALE_OF_ANOTHER_ORIGIN = "{\"version\": 3, \"settings\": {\"spacing\": {\"spacingScale\":"
            + " {\"custom\": {\"operator\": \"+\", \"increment\": 1, \"steps\": 3, \"mediumStep\": 2,"
            + " \"unit\": \"px\"}}}}}";

    static final String ODD_SCALE_WITH_SIZES = "{\"version\": 3, \"settings\": {\"spacing\": {\"defaultSpacingSizes\":"
            + " false, \"spacingScale\": {\"operator\": \"*\", \"increment\": 2, \"steps\": 10,"
            + " \"mediumStep\": 1.5, \"unit\": \"px\"}, \"spacingSizes\": [{\"slug\": \"100\","
            + " \"size\": \"x\"}, {\"slug\": \"5\", \"size\": \"y\"}]}}}";

    /** Units the scales above use, with WordPress's {@code sanitize_title} for each. */
    static UnaryOperator<String> sanitizeTitle() {
        return PhpSanitizeTitle.ascii();
    }

    private static JsonNode compute(JsonNode scale, UnaryOperator<String> sanitizeTitle) {
        return SpacingSizes.compute(scale, sanitizeTitle, UserDataLimits.none(), new ArrayList<>());
    }

    @Test
    void ha43ScaleRules() {
        SCALES.forEach(
                (scale, sizes) -> assertThat(Functions.comparable(compute(SanitizerTest.json(scale), sanitizeTitle())))
                        .as(scale)
                        .isEqualTo(Functions.comparable(SanitizerTest.json(sizes))));
    }

    @Test
    void ha43UnitThroughSanitizeTitle() {
        List<String> seen = new ArrayList<>();
        UnaryOperator<String> recording = text -> {
            seen.add(text);
            return sanitizeTitle().apply(text);
        };
        JsonNode sizes = compute(
                SanitizerTest.json("{\"operator\": \"*\", \"increment\": 0.5, \"steps\": 3, \"mediumStep\": 4,"
                        + " \"unit\": \"Rem Units\"}"),
                recording);
        assertThat(sizes.path(1).path("size").textValue()).isEqualTo("4rem-units");
        assertThat(seen).containsExactly("Rem Units");
        seen.clear();
        compute(
                SanitizerTest.json(
                        "{\"operator\": \"*\", \"increment\": 2, \"steps\": 1, \"mediumStep\": 1, \"unit\": \"%\"}"),
                recording);
        assertThat(seen).isEmpty();
    }

    @Test
    void ha43MergeWithExplicitSizesSortsNumerically() {
        JsonNode merged = SpacingSizes.merge(
                SanitizerTest.json("[{\"slug\": \"50\", \"size\": \"a\"}, {\"slug\": \"60\", \"size\": \"b\"}]"),
                SanitizerTest.json("[{\"slug\": \"big\", \"size\": \"c\"}, {\"slug\": \"55\", \"size\": \"d\"},"
                        + " {\"slug\": \"60\", \"size\": \"e\"}, {\"slug\": \"05\", \"size\": \"f\"}]"));
        assertThat(Functions.comparable(merged))
                .isEqualTo(Functions.comparable(SanitizerTest.json("[{\"slug\": \"big\", \"size\": \"c\"}, {\"slug\":"
                        + " \"05\", \"size\": \"f\"}, {\"slug\": \"50\", \"size\": \"a\"}, {\"slug\": \"55\", \"size\":"
                        + " \"d\"}, {\"slug\": \"60\", \"size\": \"e\"}]")));
        // without base sizes the explicit ones stay as they are
        assertThat(Functions.comparable(SpacingSizes.merge(
                        SanitizerTest.json("[]"), SanitizerTest.json("[{\"slug\": \"b\"}, {\"slug\": \"a\"}]"))))
                .isEqualTo("[{\"slug\":\"b\"},{\"slug\":\"a\"}]");
    }

    @Test
    void ha43SlugsSortByTheirLeadingNumber() {
        JsonNode merged = SpacingSizes.merge(
                SanitizerTest.json("[{\"slug\": \"1\"}]"),
                SanitizerTest.json("[{\"slug\": \"\\t5\"}, {\"slug\": \"-.5\"}, {\"slug\": \"1e\"}, {\"slug\":"
                        + " \"1.5e3x\"}, {\"slug\": \"00012\"}, {\"slug\": \"1e400\"}, {\"slug\":"
                        + " \"-1e400\"}, {\"slug\":"
                        + " \"- 5\"}, {\"slug\": \"INF\"}, {\"slug\": \"+.5e-1\"}, {\"slug\": \".e1\"}, {\"slug\":"
                        + " \"\\u00a05\"}, {\"slug\": \"-9223372036854775808\"}]"));
        List<String> slugs = new ArrayList<>();
        merged.forEach(item -> slugs.add(item.path("slug").textValue()));
        assertThat(slugs)
                .containsExactly(
                        "-1e400",
                        "-9223372036854775808",
                        "-.5",
                        "- 5",
                        "INF",
                        ".e1",
                        "\u00a05",
                        "+.5e-1",
                        "1",
                        "1e",
                        "\t5",
                        "00012",
                        "1.5e3x",
                        "1e400");
    }

    @Test
    void ha43ConstructionKeysTheScaleAndMergesSizes() {
        JsonNode raw = SanitizerTest.environment()
                .create(SanitizerTest.json(SCALE_WITH_SIZES), Origin.THEME)
                .rawData();
        assertThat(Functions.comparable(raw.path("settings").path("spacing")))
                .isEqualTo(Functions.comparable(SanitizerTest.json("{\"spacingScale\": {\"theme\": {\"operator\":"
                        + " \"+\", \"increment\": 1, \"steps\": 3, \"mediumStep\": 2, \"unit\": \"px\"}},"
                        + " \"spacingSizes\": {\"theme\": [{\"slug\": \"big\", \"size\": \"Y\"}, {\"slug\": \"05\","
                        + " \"size\": \"Z\"}, {\"name\": \"Small\", \"slug\": \"40\", \"size\": \"1px\"}, {\"slug\":"
                        + " \"50\", \"size\": \"X\"}, {\"name\": \"Large\", \"slug\": \"60\", \"size\": \"3px\"}]}}")));
        // a scale already keyed by another origin generates nothing for this one
        JsonNode other = SanitizerTest.environment()
                .create(SanitizerTest.json(SCALE_OF_ANOTHER_ORIGIN), Origin.THEME)
                .rawData();
        assertThat(other.path("settings").path("spacing").has("spacingSizes")).isFalse();
    }

    @Test
    void ha44ThemeScaleSizesSortNumerically() {
        JsonNode raw = SanitizerTest.environment()
                .create(SanitizerTest.json(ODD_SCALE_WITH_SIZES), Origin.THEME)
                .rawData();
        List<String> slugs = new ArrayList<>();
        raw.path("settings")
                .path("spacing")
                .path("spacingSizes")
                .path("theme")
                .forEach(item -> slugs.add(item.path("slug").textValue()));
        assertThat(slugs).containsExactly("5", "10", "20", "30", "40", "50", "60", "70", "80", "90", "100");
    }

    @Test
    void aScaleAboveTheStepCapIsReadAsNone() {
        String scale = "{\"operator\": \"+\", \"increment\": 1, \"steps\": 11, \"mediumStep\": 2, \"unit\": \"px\"}";
        List<String> warnings = new ArrayList<>();
        assertThat(SpacingSizes.compute(SanitizerTest.json(scale), sanitizeTitle(), new UserDataLimits(10), warnings))
                .isEmpty();
        assertThat(warnings)
                .containsExactly(
                        "The spacing scale asks for 11 steps, more than the limit of 10; it is read as no scale.");
        warnings.clear();
        assertThat(SpacingSizes.compute(
                                SanitizerTest.json(scale.replace("11", "10")),
                                sanitizeTitle(),
                                new UserDataLimits(10),
                                warnings)
                        .size())
                .isEqualTo(10);
        assertThat(warnings).isEmpty();
        assertThat(UserDataLimits.defaults().maxSpacingScaleSteps()).isEqualTo(2_000_000L);
        assertThat(UserDataLimits.none().spacingScaleStepsAbove(1e300)).isFalse();

        ThemeJson capped = SanitizerTest.environment()
                .withLimits(new UserDataLimits(10))
                .create(
                        SanitizerTest.json("{\"version\": 3, \"settings\": {\"spacing\": {\"spacingScale\": " + scale
                                + ", \"spacingSizes\": [{\"slug\": \"q\", \"size\": \"1px\"}]}}}"),
                        Origin.THEME);
        assertThat(Functions.comparable(
                        capped.rawData().path("settings").path("spacing").path("spacingSizes")))
                .isEqualTo("{\"theme\":[{\"slug\":\"q\",\"size\":\"1px\"}]}");
        assertThat(capped.warnings()).hasSize(1);
        assertThat(SanitizerTest.environment()
                        .create(SanitizerTest.json("{\"version\": 3}"), Origin.THEME)
                        .warnings())
                .isEmpty();
    }
}
