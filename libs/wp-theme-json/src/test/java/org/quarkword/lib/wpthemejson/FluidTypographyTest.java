package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Fluid font sizes from given settings: the node's settings over the site's at the top level. Expected values are
 * WordPress's answers for the same preset and settings; the parity tier runs the whole preset and settings grid on two
 * sites.
 */
class FluidTypographyTest {

    private static final JsonNode NONE = PhpArrays.NODES.objectNode();
    /** The settings fluid sizes read from an own theme that turns fluid typography on, with a 1200px wide size. */
    private static final JsonNode FLUID_SITE =
            SanitizerTest.json("{\"typography\":{\"fluid\":true},\"layout\":{\"wideSize\":\"1200px\"}}");

    private static Optional<String> size(String preset, String nodeSettings, JsonNode site) {
        return FluidTypography.fontSizeValue(
                        SanitizerTest.json(preset),
                        nodeSettings == null ? null : SanitizerTest.json(nodeSettings),
                        site)
                .value();
    }

    @Test
    void ha42SizesBecomeFluidWhenTheSettingsTurnItOn() {
        String on = "{\"typography\":{\"fluid\":true}}";
        assertThat(size("{\"size\":\"0.875rem\"}", on, NONE)).contains("0.875rem");
        assertThat(size("{\"size\":\"1.25rem\"}", on, NONE))
                .contains("clamp(0.875rem, 0.875rem + ((1vw - 0.2rem) * 0.469), 1.25rem)");
        assertThat(size("{\"size\":\"2rem\",\"fluid\":{\"min\":\"1.5rem\",\"max\":\"2.5rem\"}}", on, NONE))
                .contains("clamp(1.5rem, 1.5rem + ((1vw - 0.2rem) * 1.25), 2.5rem)");
        assertThat(size("{\"size\":\"18px\",\"fluid\":false}", on, NONE)).contains("18px");
        assertThat(size("{\"size\":\"clamp(3rem, 5vw, 4rem)\"}", on, NONE)).contains("clamp(3rem, 5vw, 4rem)");
        assertThat(size("{\"size\":\"13px\"}", on, NONE)).contains("13px");
        assertThat(size("{\"size\":16}", on, NONE)).contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.156), 16px)");
        assertThat(size("{\"size\":\"3em\"}", on, NONE))
                .contains("clamp(1.743em, 1.743rem + ((1vw - 0.2em) * 1.571), 3em)");
        assertThat(size("{\"size\":\"var(--x)\"}", on, NONE)).contains("var(--x)");
        // a preset that asks for fluid sizes gets them without the settings
        assertThat(size("{\"size\":\"48px\",\"fluid\":{\"min\":\"30px\"}}", null, FLUID_SITE))
                .contains("clamp(30px, 1.875rem + ((1vw - 3.2px) * 2.045), 48px)");
        assertThat(size("{\"size\":\"100000px\"}", null, FLUID_SITE))
                .contains("clamp(25000px, 1562.5rem + ((1vw - 3.2px) * 8522.727), 100000px)");
    }

    @Test
    void ha42NodeSettingsReplaceTheSitesTopLevelKeys() {
        // the site's own settings: fluid, and its wide size as the maximum viewport
        assertThat(size("{\"size\":\"1.25rem\"}", "{}", FLUID_SITE))
                .contains("clamp(0.875rem, 0.875rem + ((1vw - 0.2rem) * 0.682), 1.25rem)");
        // a node's layout replaces the site's whole layout
        assertThat(size("{\"size\":\"3rem\"}", "{\"layout\":{\"wideSize\":\"800px\"}}", FLUID_SITE))
                .contains("clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 4.19), 3rem)");
        assertThat(size("{\"size\":\"3rem\"}", "{\"layout\":{}}", FLUID_SITE))
                .contains("clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 1.571), 3rem)");
        // a node's typography hides the site's fluid setting
        assertThat(size("{\"size\":\"3rem\"}", "{\"typography\":\"x\"}", FLUID_SITE))
                .contains("3rem");
        assertThat(size(
                        "{\"size\":\"3rem\"}",
                        "{\"typography\":{\"fluid\":true},\"layout\":{\"wideSize\":1000}}",
                        NONE))
                .contains("clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 2.958), 3rem)");
    }

    @Test
    void warningsAsWordPressRaisesThem() {
        FluidTypography.Result deprecated = FluidTypography.fontSizeValue(
                SanitizerTest.json("{\"size\":\"3rem\"}"), SanitizerTest.json("true"), NONE);
        assertThat(deprecated.value()).contains("clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 1.571), 3rem)");
        assertThat(deprecated.warnings())
                .containsExactly(
                        "`boolean` type for second argument `$settings` is deprecated. Use `array()` instead.");
        FluidTypography.Result raw =
                FluidTypography.fontSizeValue(SanitizerTest.json("{\"size\":true}"), null, FLUID_SITE);
        assertThat(raw.value()).contains("1");
        assertThat(raw.warnings()).containsExactly("Raw size value must be a string, integer, or float.");
        // each unreadable setting raises the notice where WordPress reads it
        FluidTypography.Result settings = FluidTypography.fontSizeValue(
                SanitizerTest.json("{\"size\":\"3rem\"}"),
                SanitizerTest.json("{\"typography\":{\"fluid\":{\"minViewportWidth\":[2],\"maxViewportWidth\":true,"
                        + "\"minFontSize\":[3]}},\"layout\":{\"wideSize\":[4]}}"),
                NONE);
        assertThat(settings.value()).contains("3rem");
        assertThat(settings.warnings()).hasSize(4).containsOnly(FluidTypography.RAW_SIZE_WARNING);
        // a list as the size comes back unchanged from WordPress: no text to print
        FluidTypography.Result list =
                FluidTypography.fontSizeValue(SanitizerTest.json("{\"size\":[\"x\"]}"), null, FLUID_SITE);
        assertThat(list.value()).isEmpty();
        assertThat(list.warnings()).containsExactly(FluidTypography.RAW_SIZE_WARNING);
        // no size is PHP's null
        assertThat(FluidTypography.fontSizeValue(SanitizerTest.json("{\"fluid\":true}"), null, FLUID_SITE)
                        .value())
                .isEmpty();
    }

    @Test
    void valueAndUnitAsWordPressReadsIt() {
        List<String> units = FluidTypography.DEFAULT_UNITS;
        assertThat(FluidTypography.valueAndUnit(SanitizerTest.json("\"12px\""), "rem", 16, units))
                .contains(new FluidTypography.ValueAndUnit(0.75, "rem"));
        assertThat(FluidTypography.valueAndUnit(SanitizerTest.json("\"1.5rem\""), "px", 10, units))
                .contains(new FluidTypography.ValueAndUnit(15, "px"));
        assertThat(FluidTypography.valueAndUnit(SanitizerTest.json("24"), "", 16, units))
                .contains(new FluidTypography.ValueAndUnit(24, "px"));
        assertThat(FluidTypography.valueAndUnit(SanitizerTest.json("\"1.0005rem\""), "", 16, units))
                .contains(new FluidTypography.ValueAndUnit(1.001, "rem"));
        assertThat(FluidTypography.valueAndUnit(SanitizerTest.json("\"7px\""), "em", 16, units))
                .contains(new FluidTypography.ValueAndUnit(0.438, "em"));
        assertThat(FluidTypography.valueAndUnit(SanitizerTest.json("\"12%\""), "", 16, List.of("%")))
                .contains(new FluidTypography.ValueAndUnit(12, "%"));
        assertThat(FluidTypography.valueAndUnit(SanitizerTest.json("\"12px\\n\""), "", 16, units))
                .contains(new FluidTypography.ValueAndUnit(12, "px"));
        for (String bad : new String[] {
            "\"12%\"", "\"abc\"", "\"\"", "\"0\"", "true", "null", "[]", "\"12PX\"", "\"12px\\r\"", "\"12\\n\""
        }) {
            assertThat(FluidTypography.valueAndUnit(SanitizerTest.json(bad), "", 16, units))
                    .as(bad)
                    .isEmpty();
        }
    }

    @Test
    void computedFluidValueAsWordPressWritesIt() {
        assertThat(FluidTypography.computedFluidValue(
                        new FluidTypography.FluidArgs("320px", "1600px", "14px", "20px", 1)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.469), 20px)");
        assertThat(FluidTypography.computedFluidValue(
                        new FluidTypography.FluidArgs("320px", "1600px", "14px", "20px", 0)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 1), 20px)");
        assertThat(FluidTypography.computedFluidValue(
                        new FluidTypography.FluidArgs("320px", "1600px", "1em", "20px", 1)))
                .contains("clamp(1em, 1rem + ((1vw - 0.2em) * 0.313), 20px)");
        assertThat(FluidTypography.computedFluidValue(
                        new FluidTypography.FluidArgs("320px", "1600px", "20px", "14px", 1)))
                .contains("clamp(20px, 1.25rem + ((1vw - 3.2px) * -0.469), 14px)");
        assertThat(FluidTypography.computedFluidValue(
                        new FluidTypography.FluidArgs("320px\n", "1600px", "14px", "20px\n", 1)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.469), 20px\n)");
        assertThat(FluidTypography.computedFluidValue(
                        new FluidTypography.FluidArgs("320px", "1600px", "abc", "20px", 1)))
                .isEmpty();
        List<String> warnings = new ArrayList<>();
        assertThat(FluidTypography.computed(
                        PhpArrays.NODES.nullNode(),
                        PhpArrays.NODES.nullNode(),
                        PhpArrays.NODES.textNode("14px"),
                        PhpArrays.NODES.textNode("20px"),
                        1,
                        warnings))
                .isEmpty();
        assertThat(warnings).hasSize(2).containsOnly(FluidTypography.RAW_SIZE_WARNING);
    }

    /** A user layout whose wide size cannot be read changes every fluid size of the default theme. */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha42UserWideSizeChangesClamp() throws Exception {
        String sheet = null;
        for (String user : new String[] {
            null,
            "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"layout\":{\"wideSize\":"
                    + "\"calc(100% - 1px)\"}}}"
        }) {
            ThemeJsonParityTest.OriginContext context =
                    ThemeJsonParityTest.styleContext(user == null ? "fluid-theme" : "fluid-theme-user", user);
            Map<String, JsonNode> ours = OriginsParity.assertMatch(OriginsParity.cases(
                    context,
                    OriginsParity.calls(
                            "variables",
                            OriginsParity.call("stylesheet", "merged", true)
                                    .set("types", PhpArrays.NODES.arrayNode().add("variables")))));
            String css = ours.values().iterator().next().path("css").asText();
            assertThat(css).contains("clamp(");
            if (sheet != null) {
                assertThat(css).isNotEqualTo(sheet);
            }
            sheet = css;
        }
    }
}
