package org.quarkword.blocksrender.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;

/**
 * WordPress's fluid typography: a font size preset becomes a {@code clamp()} expression when the active theme turns
 * fluid typography on (theme.json {@code settings.typography.fluid}) or the preset asks for it. The default bean reads
 * the request's global settings; blocks and preset stylesheets call it for every font size they print.
 */
public interface FluidTypography {

    /** {@code wp_get_typography_value_and_unit}'s default root size, 16px. */
    double DEFAULT_ROOT_SIZE = 16;

    /** {@code wp_get_typography_value_and_unit}'s default acceptable units: rem, px and em. */
    List<String> DEFAULT_UNITS = List.of("rem", "px", "em");

    /**
     * {@code wp_get_typography_font_size_value(preset, settings)}: the preset's {@code size} as a {@code clamp()}
     * expression, or the size itself when fluid typography does not apply to it (off in the theme and the preset,
     * {@code fluid: false} on the preset, a size without a usable unit, a size at or under the minimum, a value the
     * formula cannot compute).
     *
     * @param preset the preset object, with {@code size} and an optional {@code fluid} ({@code false}, {@code true} or
     *     {@code {min, max}})
     * @param settingsOverride settings merged over the theme's at the top level (a {@code typography} key replaces
     *     the whole theme {@code typography} object); a JSON null or a missing node means none, a boolean is the
     *     deprecated form of {@code {typography: {fluid: bool}}}; any other value (text, a number, a list) is no
     *     override: the argument is typed, so a text is not read as a query string as PHP's {@code wp_parse_args}
     *     reads it
     * @return empty for PHP's {@code null} (no {@code size}); otherwise the result, where an unchanged size is the
     *     input value's text ({@code 24} is {@code "24"})
     */
    Optional<String> fontSizeValue(JsonNode preset, JsonNode settingsOverride);

    /**
     * {@code wp_get_typography_value_and_unit(raw, options)}: a size string (or number, which counts as px) split
     * into its number and unit, the number rounded to three decimals after the unit conversion {@code coerceTo} asks
     * for (em and rem to px by the root size, px to em or rem by the root size, em and rem renamed to each other).
     * Empty for a value that is not text or a number, an empty value, a value whose shape is not digits, an optional
     * dot, digits and a unit ({@code .5rem} is, {@code 1.}, {@code -1px}, {@code 1e3px} and {@code 12 px} are not),
     * and a unit not in {@code units}.
     */
    Optional<ValueAndUnit> valueAndUnit(JsonNode raw, String coerceTo, double rootSize, List<String> units);

    /**
     * {@code wp_get_computed_fluid_typography_value(args)}: the {@code clamp()} expression for a minimum and
     * maximum font size over a viewport range, or empty when a size or a viewport width cannot be read, or the
     * viewport range is zero.
     */
    Optional<String> computedFluidValue(FluidArgs args);

    /** A parsed size: the number (rounded to three decimals) and its unit. */
    record ValueAndUnit(double value, String unit) {}

    /**
     * The arguments of {@link #computedFluidValue}: the four sizes as WordPress receives them (text; a null is a
     * missing argument) and the scale factor applied to the slope.
     */
    record FluidArgs(
            String minViewport, String maxViewport, String minFontSize, String maxFontSize, double scaleFactor) {}
}
