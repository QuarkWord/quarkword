package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.blocksrender.supports.FluidTypography.FluidArgs;
import org.quarkword.blocksrender.supports.FluidTypography.ValueAndUnit;

/**
 * Fluid typography on the dumped theme settings: every recorded {@code wp_get_typography_font_size_value} item (on
 * {@code classic}, {@code block}, {@code fluid2} and {@code fluidwide}), and the edge values recorded with php through the parity driver's
 * {@code supports_call} (theme {@code block} unless named).
 */
class FluidTypographyTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static FluidTypography on(String theme) {
        return new DefaultFluidTypography(ThemeFixture.load(theme).globalSettings());
    }

    private static Optional<String> size(String theme, String preset, String settings) {
        FluidTypography fluid = on(theme);
        return ScopeAccess.run(
                () -> fluid.fontSizeValue(json(preset), settings == null ? NullNode.getInstance() : json(settings)));
    }

    private static Optional<String> size(String theme, String preset) {
        return size(theme, preset, null);
    }

    /** The recorded {@code wp_get_typography_font_size_value} calls of one bs-<theme>.jsonl file. */
    private static int replay(String theme) {
        int n = 0;
        for (JsonNode rec : lines("/supports-cases/bs-" + theme + ".jsonl")) {
            String call = rec.path("call").asText("");
            String prefix = "wp_get_typography_font_size_value(";
            if (!call.startsWith(prefix)) {
                continue;
            }
            JsonNode args = json("[" + call.substring(prefix.length(), call.length() - 1) + "]");
            FluidTypography fluid = on(theme);
            Optional<String> ours = ScopeAccess.run(
                    () -> fluid.fontSizeValue(args.get(0), args.size() > 1 ? args.get(1) : NullNode.getInstance()));
            assertThat(ours)
                    .as("%s: %s", theme, rec.path("desc").asText())
                    .contains(SupportsAccess.phpText(rec.get("result")));
            n++;
        }
        return n;
    }

    @Test
    void readerItemsOnEveryTheme() {
        assertThat(replay("classic")).isEqualTo(2);
        assertThat(replay("block")).isEqualTo(40);
        assertThat(replay("fluid2")).isEqualTo(13);
        assertThat(replay("fluidwide")).isEqualTo(13);
    }

    /** The worked example of the fluid formula and the per-preset switch, spelled out. */
    @Test
    void workedExamples() {
        assertThat(size("block", "{\"size\":\"48px\"}"))
                .contains("clamp(27.894px, 1.743rem + ((1vw - 3.2px) * 2.285), 48px)");
        assertThat(size("classic", "{\"size\":\"48px\"}")).contains("48px");
        assertThat(size("classic", "{\"size\":\"48px\",\"fluid\":{\"min\":\"30px\"}}"))
                .contains("clamp(30px, 1.875rem + ((1vw - 3.2px) * 1.406), 48px)");
        // a number is px; an unchanged number comes back as its text
        assertThat(size("block", "{\"size\":48}"))
                .contains("clamp(27.894px, 1.743rem + ((1vw - 3.2px) * 2.285), 48px)");
        assertThat(size("classic", "{\"size\":48}")).contains("48");
    }

    /** php answers for sizes, presets and settings the recordings did not try. */
    @Test
    void edgeValuesMatchPhp() {
        // no size: PHP null
        assertThat(size("block", "{\"fluid\":true}")).isEmpty();
        assertThat(size("block", "{\"size\":null}")).isEmpty();
        // unparsable shapes stay
        for (String s : new String[] {
            "1e3",
            " 18",
            "18 ",
            "1.",
            ".5",
            "12PX",
            "12 px",
            "+12px",
            "-12px",
            "12.px",
            "1e2px",
            "12px ",
            "0px",
            "0.0005rem",
            "99999999999999999px",
            "\u0661\u0662px"
        }) {
            assertThat(size("block", "{\"size\":" + JSON.valueToTree(s) + "}"))
                    .as(s)
                    .contains(s);
        }
        assertThat(size("block", "{\"size\":\"5em\"}"))
                .contains("clamp(2.629em, 2.629rem + ((1vw - 0.2em) * 4.311), 5em)");
        assertThat(size("block", "{\"size\":\"100000px\"}"))
                .contains("clamp(25000px, 1562.5rem + ((1vw - 3.2px) * 8522.727), 100000px)");
        assertThat(size("block", "{\"size\":1.5}")).contains("1.5");
        assertThat(size("block", "{\"size\":2.0}")).contains("2");
        assertThat(size("block", "{\"size\":true}")).contains("1");
        // viewport and limit settings that cannot be read
        assertThat(size("block", "{\"size\":\"3rem\"}", "{\"typography\":{\"fluid\":{\"minViewportWidth\":\"\"}}}"))
                .contains("3rem");
        assertThat(size("block", "{\"size\":\"3rem\"}", "{\"typography\":{\"fluid\":{\"maxViewportWidth\":\"abc\"}}}"))
                .contains("3rem");
        String fluid3rem = "clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 2.285), 3rem)";
        assertThat(size("block", "{\"size\":\"3rem\"}", "{\"typography\":{\"fluid\":{\"maxViewportWidth\":null}}}"))
                .contains(fluid3rem);
        assertThat(size("block", "{\"size\":\"3rem\"}", "{\"typography\":{\"fluid\":{\"minFontSize\":\"\"}}}"))
                .contains(fluid3rem);
        assertThat(size("block", "{\"size\":\"20px\"}", "{\"typography\":{\"fluid\":{\"minFontSize\":\"1em\"}}}"))
                .contains("clamp(16px, 1rem + ((1vw - 3.2px) * 0.455), 20px)");
        // empty or unreadable preset bounds
        for (String bounds : new String[] {
            "{\"min\":\"\"}", "{\"min\":\"0\"}", "{\"min\":0}", "{\"min\":false}", "{\"min\":null}", "{\"max\":\"\"}"
        }) {
            assertThat(size("block", "{\"size\":\"12px\",\"fluid\":" + bounds + "}"))
                    .as(bounds)
                    .contains("12px");
        }
        assertThat(size("block", "{\"size\":\"20px\",\"fluid\":{\"max\":\"abc\"}}"))
                .contains("20px");
        assertThat(size("block", "{\"size\":\"3rem\",\"fluid\":{\"min\":\"2rem\",\"max\":\"\"}}"))
                .contains("clamp(2rem, 2rem + ((1vw - 0.2rem) * 1.818), 3rem)");
        // the deprecated boolean settings and the shallow merge (layout replaced, typography replaced)
        assertThat(size("block", "{\"size\":\"3rem\"}", "true")).contains(fluid3rem);
        assertThat(size("block", "{\"size\":\"3rem\"}", "false")).contains("3rem");
        assertThat(size("block", "{\"size\":\"3rem\"}", "{\"layout\":{\"wideSize\":\"800px\"}}"))
                .contains("clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 4.19), 3rem)");
        assertThat(size("block", "{\"size\":\"3rem\"}", "{\"layout\":{}}"))
                .contains("clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 1.571), 3rem)");
        assertThat(size("classic", "{\"size\":\"3rem\"}", "{\"layout\":{\"wideSize\":\"800px\"}}"))
                .contains("3rem");
        // preset fluid flags: any truthy value turns it on, an empty one does not
        assertThat(size("block", "{\"size\":\"3rem\",\"fluid\":\"yes\"}")).contains(fluid3rem);
        String classicFluid = "clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 1.571), 3rem)";
        assertThat(size("classic", "{\"size\":\"3rem\",\"fluid\":\"yes\"}")).contains(classicFluid);
        assertThat(size("classic", "{\"size\":\"3rem\",\"fluid\":[]}")).contains("3rem");
        assertThat(size("classic", "{\"size\":\"3rem\",\"fluid\":{}}")).contains("3rem");
        assertThat(size("classic", "{\"size\":\"3rem\"}", "{\"typography\":{\"fluid\":\"x\"}}"))
                .contains(classicFluid);
        assertThat(size("classic", "{\"size\":\"3rem\"}", "{\"typography\":{\"fluid\":[1]}}"))
                .contains(classicFluid);
    }

    /**
     * A preset WordPress answers before it reads the settings (no size, an empty size, fluid sizing turned off) is
     * answered outside a render scope too, as inside one; any other preset needs the request's settings.
     */
    @Test
    void presetsThatReadNoSettingsAnswerOutsideARenderScope() {
        FluidTypography fluid = on("block");
        assertThat(fluid.fontSizeValue(json("{\"fluid\":true}"), NullNode.getInstance()))
                .isEmpty();
        assertThat(fluid.fontSizeValue(json("{\"size\":null}"), NullNode.getInstance()))
                .isEmpty();
        assertThat(fluid.fontSizeValue(json("[\"3rem\"]"), NullNode.getInstance()))
                .isEmpty();
        assertThat(fluid.fontSizeValue(json("{\"size\":\"\"}"), NullNode.getInstance()))
                .contains("");
        assertThat(fluid.fontSizeValue(json("{\"size\":\"0\"}"), NullNode.getInstance()))
                .contains("0");
        assertThat(fluid.fontSizeValue(json("{\"size\":0}"), NullNode.getInstance()))
                .contains("0");
        assertThat(fluid.fontSizeValue(json("{\"size\":false}"), NullNode.getInstance()))
                .contains("");
        assertThat(fluid.fontSizeValue(json("{\"size\":\"3rem\",\"fluid\":false}"), NullNode.getInstance()))
                .contains("3rem");
        // the same answers inside a render scope, where the block theme's settings make other sizes fluid
        for (String preset : new String[] {
            "{\"fluid\":true}", "{\"size\":\"\"}", "{\"size\":0}", "{\"size\":\"3rem\",\"fluid\":false}"
        }) {
            assertThat(size("block", preset))
                    .as(preset)
                    .isEqualTo(fluid.fontSizeValue(json(preset), NullNode.getInstance()));
        }
        assertThatThrownBy(() -> fluid.fontSizeValue(json("{\"size\":\"3rem\"}"), NullNode.getInstance()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void valueAndUnit() {
        FluidTypography fluid = on("block");
        List<String> units = FluidTypography.DEFAULT_UNITS;
        assertThat(fluid.valueAndUnit(text("12px"), "rem", 16, units)).contains(new ValueAndUnit(0.75, "rem"));
        assertThat(fluid.valueAndUnit(text("1.5rem"), "px", 10, units)).contains(new ValueAndUnit(15, "px"));
        assertThat(fluid.valueAndUnit(JSON.valueToTree(24), "", 16, units)).contains(new ValueAndUnit(24, "px"));
        assertThat(fluid.valueAndUnit(JSON.valueToTree(1.5), "", 16, units)).contains(new ValueAndUnit(1.5, "px"));
        assertThat(fluid.valueAndUnit(text("1.0005rem"), "", 16, units)).contains(new ValueAndUnit(1.001, "rem"));
        assertThat(fluid.valueAndUnit(text("1.5em"), "rem", 16, units)).contains(new ValueAndUnit(1.5, "rem"));
        assertThat(fluid.valueAndUnit(text("1.5rem"), "vw", 16, units)).contains(new ValueAndUnit(1.5, "rem"));
        assertThat(fluid.valueAndUnit(text("12%"), "", 16, List.of("%"))).contains(new ValueAndUnit(12, "%"));
        for (JsonNode bad : new JsonNode[] {
            text("12%"),
            text("abc"),
            text(""),
            text("0"),
            JSON.valueToTree(true),
            NullNode.getInstance(),
            JSON.createArrayNode(),
            text("12PX")
        }) {
            assertThat(fluid.valueAndUnit(bad, "", 16, units))
                    .as(bad.toString())
                    .isEmpty();
        }
    }

    @Test
    void computedFluidValue() {
        FluidTypography fluid = on("block");
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "14px", "20px", 1)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.469), 20px)");
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "14px", "20px", 2)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.938), 20px)");
        // a zero (or vanishing) slope prints as 1
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "14px", "20px", 0)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 1), 20px)");
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "14px", "20px", 0.0001)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 1), 20px)");
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "14px", "20px", -1)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * -0.469), 20px)");
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "1em", "20px", 1)))
                .contains("clamp(1em, 1rem + ((1vw - 0.2em) * 0.313), 20px)");
        assertThat(fluid.computedFluidValue(new FluidArgs("0px", "1600px", "14px", "20px", 1)))
                .contains("clamp(14px, 0.875rem + ((1vw - 0px) * 0.375), 20px)");
        // the outer arguments are printed as given
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "14", "20", 1)))
                .contains("clamp(14, 0.875rem + ((1vw - 3.2px) * 0.469), 20)");
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "20px", "14px", 1)))
                .contains("clamp(20px, 1.25rem + ((1vw - 3.2px) * -0.469), 14px)");
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "1600px", "abc", "20px", 1)))
                .isEmpty();
        assertThat(fluid.computedFluidValue(new FluidArgs(null, null, "14px", "20px", 1)))
                .isEmpty();
        assertThat(fluid.computedFluidValue(new FluidArgs("320px", "320px", "14px", "20px", 1)))
                .isEmpty();
    }

    /** PCRE's end anchor matches before one final line feed: a size with one trailing LF parses (php answers). */
    @Test
    void oneTrailingLineFeedParses() {
        FluidTypography fluid = on("block");
        List<String> units = FluidTypography.DEFAULT_UNITS;
        assertThat(fluid.valueAndUnit(text("12px\n"), "", 16, units)).contains(new ValueAndUnit(12, "px"));
        assertThat(fluid.valueAndUnit(text("1.5rem\n"), "", 16, units)).contains(new ValueAndUnit(1.5, "rem"));
        assertThat(fluid.valueAndUnit(text("0px\n"), "", 16, units)).contains(new ValueAndUnit(0, "px"));
        assertThat(fluid.valueAndUnit(text("12%\n"), "", 16, List.of("%"))).contains(new ValueAndUnit(12, "%"));
        for (String bad : new String[] {"12px\n\n", "12px\r", "\n12px", "12\n", "12\npx"}) {
            assertThat(fluid.valueAndUnit(text(bad), "", 16, units)).as(bad).isEmpty();
        }
        assertThat(size("block", "{\"size\":\"28px\\n\"}"))
                .contains("clamp(17.905px, 1.119rem + ((1vw - 3.2px) * 1.147), 28px)");
        // the outer arguments are echoed as given, line feed included
        assertThat(fluid.computedFluidValue(new FluidArgs("320px\n", "1600px", "14px", "20px\n", 1)))
                .contains("clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.469), 20px\n)");
    }

    /** Hazard 24: values that sit exactly on a binary halfway point round away from zero, as PHP 8.4's round. */
    @Test
    void roundingOnHalfwayValues() {
        FluidTypography fluid = on("block");
        List<String> units = FluidTypography.DEFAULT_UNITS;
        assertThat(fluid.valueAndUnit(text("1px"), "rem", 16, units)).contains(new ValueAndUnit(0.063, "rem"));
        assertThat(fluid.valueAndUnit(text("3px"), "rem", 16, units)).contains(new ValueAndUnit(0.188, "rem"));
        assertThat(fluid.valueAndUnit(text("5px"), "em", 16, units)).contains(new ValueAndUnit(0.313, "em"));
        assertThat(fluid.valueAndUnit(text("1.0625rem"), "px", 1, units)).contains(new ValueAndUnit(1.063, "px"));
        assertThat(size("block", "{\"size\":\"17px\",\"fluid\":{\"min\":\"0.0625rem\"}}"))
                .contains("clamp(0.0625rem, 0.063rem + ((1vw - 0.2rem) * 1.818), 17px)");
        assertThat(size("block", "{\"size\":\"0.0625rem\",\"fluid\":{\"min\":\"0.0625rem\"}}"))
                .contains("clamp(0.0625rem, 0.063rem + ((1vw - 0.2rem) * 1), 0.063rem)");
        // the slope 100 * (33.318 / 432) is 7.7125 and rounds up; computed as (100 * 33.318) / 432 it would be
        // 7.7124999999999995 and round down (found by the fuzz run, php's answer)
        assertThat(size("fluid2", "{\"size\":\"72px\"}"))
                .contains("clamp(38.682px, 2.418rem + ((1vw - 7.68px) * 7.713), 72px)");
    }

    private static JsonNode text(String s) {
        return JSON.getNodeFactory().textNode(s);
    }

    static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<JsonNode> lines(String resource) {
        List<JsonNode> out = new ArrayList<>();
        try (InputStream in = FluidTypographyTest.class.getResourceAsStream(resource);
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    out.add(JSON.readTree(line));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }
}
