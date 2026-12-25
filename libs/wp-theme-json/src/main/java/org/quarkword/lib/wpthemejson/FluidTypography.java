package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * WordPress's fluid typography ({@code wp_get_typography_font_size_value} and its helpers) on given settings: a font
 * size preset becomes a {@code clamp()} expression when the settings turn fluid typography on
 * ({@code typography.fluid}) or the preset asks for it. Pure: the settings WordPress reads from the site are an
 * argument. Every number prints as PHP prints a float.
 */
public final class FluidTypography {

    /** The default root size, 16px. */
    public static final double DEFAULT_ROOT_SIZE = 16;

    /** The default acceptable units: rem, px and em. */
    public static final List<String> DEFAULT_UNITS = List.of("rem", "px", "em");

    /** WordPress's notice for a raw size that is neither text nor a number. */
    static final String RAW_SIZE_WARNING = "Raw size value must be a string, integer, or float.";

    /** WordPress's notice for the deprecated boolean settings argument. */
    static final String BOOLEAN_SETTINGS_WARNING =
            "`boolean` type for second argument `$settings` is deprecated. Use `array()` instead.";

    private static final String DEFAULT_MIN_VIEWPORT = "320px";
    private static final String DEFAULT_MAX_VIEWPORT = "1600px";
    private static final String DEFAULT_MIN_FONT_SIZE = "14px";
    private static final double MIN_FACTOR = 0.25;
    private static final double MAX_FACTOR = 0.75;
    private static final double FACTOR_SLOPE = 0.075;

    private FluidTypography() {}

    /**
     * The font size of a preset with the notices WordPress raises computing it.
     *
     * @param value empty for PHP's {@code null} (no {@code size}) and for a list or an object as the size, which
     *     WordPress returns unchanged and no declaration can print; otherwise the size as text (a computed
     *     {@code clamp()}, or the size itself as PHP's string cast gives it: {@code 24} is {@code "24"}, {@code true}
     *     is {@code "1"})
     * @param warnings the notices, in order: a raw size that is neither text nor a number, and the deprecated boolean
     *     settings argument
     */
    public record Result(Optional<String> value, List<String> warnings) {
        public Result {
            Objects.requireNonNull(value, "value");
            warnings = List.copyOf(warnings);
        }
    }

    /** A parsed size: the number (rounded to three decimals) and its unit. */
    public record ValueAndUnit(double value, String unit) {}

    /**
     * The arguments of {@link #computedFluidValue}: the four sizes as WordPress receives them (text; a null is a
     * missing argument) and the factor applied to the slope.
     */
    public record FluidArgs(
            String minViewport, String maxViewport, String minFontSize, String maxFontSize, double scaleFactor) {}

    /**
     * {@code wp_get_typography_font_size_value(preset, nodeSettings)} on a site whose settings are
     * {@code siteSettings}: the preset's {@code size} as a {@code clamp()} expression, or the size itself when fluid
     * typography does not apply to it (off in the settings and the preset, {@code fluid: false} on the preset, a size
     * without a usable unit, a size at or under the minimum, a value the formula cannot compute).
     *
     * @param preset the preset object, with {@code size} and an optional {@code fluid} ({@code false}, {@code true} or
     *     {@code {min, max}})
     * @param nodeSettings optional: settings whose top-level keys replace the site's ({@code typography} replaces the
     *     whole {@code typography} object); null, a JSON null or an absent node mean none, a boolean is the deprecated
     *     form of {@code {typography: {fluid: bool}}}, any other value that is not an object is no override
     * @param siteSettings optional: the site's merged settings ({@code wp_get_global_settings()}); null means none
     */
    public static Result fontSizeValue(JsonNode preset, JsonNode nodeSettings, JsonNode siteSettings) {
        Objects.requireNonNull(preset, "preset");
        List<String> warnings = new ArrayList<>();
        JsonNode size = sizeNode(preset, nodeSettings, siteSettings, warnings);
        Optional<String> value = size.isMissingNode() || size.isNull() || PhpArrays.isArray(size)
                ? Optional.empty()
                : Optional.of(text(size));
        return new Result(value, warnings);
    }

    /**
     * {@code wp_get_typography_value_and_unit(raw, options)}: a size string (or number, which counts as px) split into
     * its number and unit, the number rounded to three decimals after the conversion {@code coerceTo} asks for (em and
     * rem to px by the root size, px to em or rem by the root size, em and rem renamed to each other). Empty for a
     * value that is not text or a number, an empty value, a value whose shape is not digits, an optional dot, digits
     * and a unit ({@code .5rem} is, {@code 1.}, {@code -1px}, {@code 1e3px} and {@code 12 px} are not), and a unit not
     * in {@code units}.
     */
    public static Optional<ValueAndUnit> valueAndUnit(
            JsonNode raw, String coerceTo, double rootSize, List<String> units) {
        Objects.requireNonNull(coerceTo, "coerceTo");
        Objects.requireNonNull(units, "units");
        return valueAndUnit(raw == null ? PhpArrays.NODES.missingNode() : raw, coerceTo, rootSize, units, null);
    }

    /**
     * {@code wp_get_computed_fluid_typography_value(args)}: the {@code clamp()} expression for a minimum and maximum
     * font size over a viewport range, or empty when a size or a viewport width cannot be read, or the viewport range
     * is zero.
     */
    public static Optional<String> computedFluidValue(FluidArgs args) {
        Objects.requireNonNull(args, "args");
        return computed(
                node(args.minViewport()),
                node(args.maxViewport()),
                node(args.minFontSize()),
                node(args.maxFontSize()),
                args.scaleFactor(),
                new ArrayList<>());
    }

    /**
     * The value WordPress returns, as a PHP value: absent for {@code null}, the preset's own {@code size} node when it
     * is not made fluid, else the {@code clamp()} text.
     */
    static JsonNode sizeNode(JsonNode preset, JsonNode nodeSettings, JsonNode siteSettings, List<String> warnings) {
        JsonNode size = PhpArrays.get(preset, "size");
        if (!PhpArrays.isSet(size)) {
            return PhpArrays.NODES.missingNode();
        }
        JsonNode presetFluid = PhpArrays.get(preset, "fluid");
        if ((presetFluid.isBoolean() && !presetFluid.booleanValue()) || PhpArrays.isEmpty(size)) {
            return size;
        }
        JsonNode override = override(nodeSettings, warnings);
        JsonNode site = siteSettings == null ? PhpArrays.NODES.missingNode() : siteSettings;
        JsonNode typographyFluid = PhpArrays.get(setting(override, site, "typography"), "fluid");
        if (PhpArrays.isEmpty(typographyFluid) && PhpArrays.isEmpty(presetFluid)) {
            return size;
        }
        JsonNode fluid = PhpArrays.isArray(typographyFluid) ? typographyFluid : PhpArrays.NODES.missingNode();
        JsonNode minViewport = PhpArrays.NODES.textNode(DEFAULT_MIN_VIEWPORT);
        JsonNode maxViewport = PhpArrays.NODES.textNode(DEFAULT_MAX_VIEWPORT);
        JsonNode minLimit = PhpArrays.NODES.textNode(DEFAULT_MIN_FONT_SIZE);
        JsonNode wideSize = PhpArrays.get(setting(override, site, "layout"), "wideSize");
        if (PhpArrays.isSet(wideSize) && defaultValue(wideSize, warnings).isPresent()) {
            maxViewport = wideSize;
        }
        JsonNode minViewportSetting = PhpArrays.get(fluid, "minViewportWidth");
        if (PhpArrays.isSet(minViewportSetting)) {
            minViewport = minViewportSetting;
        }
        JsonNode maxViewportSetting = PhpArrays.get(fluid, "maxViewportWidth");
        if (PhpArrays.isSet(maxViewportSetting)) {
            maxViewport = maxViewportSetting;
        }
        JsonNode minFontSize = PhpArrays.get(fluid, "minFontSize");
        if (PhpArrays.isSet(minFontSize) && defaultValue(minFontSize, warnings).isPresent()) {
            minLimit = minFontSize;
        }
        JsonNode bounds = PhpArrays.isArray(presetFluid) ? presetFluid : PhpArrays.NODES.missingNode();
        JsonNode minRaw = PhpArrays.get(bounds, "min");
        JsonNode maxRaw = PhpArrays.get(bounds, "max");

        Optional<ValueAndUnit> preferred = defaultValue(size, warnings);
        if (preferred.isEmpty()) {
            return size;
        }
        String unit = preferred.get().unit();
        double value = preferred.get().value();
        Optional<ValueAndUnit> limit = valueAndUnit(minLimit, unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS, warnings);
        boolean noBounds = PhpArrays.isEmpty(minRaw) && PhpArrays.isEmpty(maxRaw);
        if (limit.isPresent() && noBounds && value <= limit.get().value()) {
            return size;
        }
        JsonNode maximum = PhpArrays.isEmpty(maxRaw) ? PhpArrays.NODES.textNode(PhpText.number(value) + unit) : maxRaw;
        JsonNode minimum;
        if (PhpArrays.isEmpty(minRaw)) {
            double px = "px".equals(unit) ? value : value * DEFAULT_ROOT_SIZE;
            double factor = Math.min(MAX_FACTOR, Math.max(MIN_FACTOR, 1 - FACTOR_SLOPE * log2(px)));
            double calculated = PhpText.round(value * factor, 3);
            if (limit.isPresent() && calculated <= limit.get().value()) {
                minimum = PhpArrays.NODES.textNode(
                        PhpText.number(limit.get().value()) + limit.get().unit());
            } else {
                minimum = PhpArrays.NODES.textNode(PhpText.number(calculated) + unit);
            }
        } else {
            minimum = minRaw;
        }
        Optional<String> computed = computed(minViewport, maxViewport, minimum, maximum, 1, warnings);
        if (computed.isEmpty() || computed.get().isEmpty() || "0".equals(computed.get())) {
            return size;
        }
        return PhpArrays.NODES.textNode(computed.get());
    }

    /** The computed expression from PHP values (text, numbers, or anything else, which cannot be read). */
    static Optional<String> computed(
            JsonNode minViewportRaw,
            JsonNode maxViewportRaw,
            JsonNode minFontSizeRaw,
            JsonNode maxFontSizeRaw,
            double scaleFactor,
            List<String> warnings) {
        Optional<ValueAndUnit> minimum = defaultValue(minFontSizeRaw, warnings);
        String unit = minimum.map(ValueAndUnit::unit).orElse("rem");
        Optional<ValueAndUnit> maximum = valueAndUnit(maxFontSizeRaw, unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS, warnings);
        if (maximum.isEmpty() || minimum.isEmpty()) {
            return Optional.empty();
        }
        Optional<ValueAndUnit> minimumRem =
                valueAndUnit(minFontSizeRaw, "rem", DEFAULT_ROOT_SIZE, DEFAULT_UNITS, warnings);
        Optional<ValueAndUnit> maxViewport =
                valueAndUnit(maxViewportRaw, unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS, warnings);
        Optional<ValueAndUnit> minViewport =
                valueAndUnit(minViewportRaw, unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS, warnings);
        if (minViewport.isEmpty() || maxViewport.isEmpty() || minimumRem.isEmpty()) {
            return Optional.empty();
        }
        double range = maxViewport.get().value() - minViewport.get().value();
        if (range == 0) {
            return Optional.empty();
        }
        String offset = PhpText.number(PhpText.round(minViewport.get().value() / 100, 3)) + unit;
        // the division comes first, as PHP evaluates it: the order decides values that land on a rounding halfway
        double linear = 100 * ((maximum.get().value() - minimum.get().value()) / range);
        double scaled = PhpText.round(linear * scaleFactor, 3);
        String slope = scaled == 0 ? "1" : PhpText.number(scaled);
        return Optional.of("clamp(" + text(minFontSizeRaw) + ", "
                + PhpText.number(minimumRem.get().value())
                + minimumRem.get().unit() + " + ((1vw - " + offset + ") * " + slope + "), " + text(maxFontSizeRaw)
                + ")");
    }

    private static Optional<ValueAndUnit> defaultValue(JsonNode raw, List<String> warnings) {
        return valueAndUnit(raw, "", DEFAULT_ROOT_SIZE, DEFAULT_UNITS, warnings);
    }

    /** The parse with WordPress's notice for a value that is neither text nor a number. */
    static Optional<ValueAndUnit> valueAndUnit(
            JsonNode raw, String coerceTo, double rootSize, List<String> units, List<String> warnings) {
        if (!raw.isTextual() && !raw.isNumber()) {
            if (warnings != null) {
                warnings.add(RAW_SIZE_WARNING);
            }
            return Optional.empty();
        }
        if (PhpArrays.isEmpty(raw)) {
            return Optional.empty();
        }
        String text = PhpArrays.toPhpString(raw);
        if (SpacingSizes.isNumeric(raw)) {
            text = text + "px";
        }
        return parse(text, coerceTo, rootSize, units);
    }

    /**
     * The parse of a size text: ASCII digits, an optional dot, one or more digits, then the unit (one of
     * {@code units}), with at most one line feed after it (where PHP's {@code $} still matches); then the conversion.
     */
    private static Optional<ValueAndUnit> parse(String text, String coerceTo, double rootSize, List<String> units) {
        int n = text.length();
        int i = 0;
        while (i < n && isDigit(text.charAt(i))) {
            i++;
        }
        int digits = i;
        if (i < n && text.charAt(i) == '.') {
            i++;
            int fraction = i;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
            }
            if (i == fraction) {
                return Optional.empty();
            }
        } else if (digits == 0) {
            return Optional.empty();
        }
        int unitStart = i;
        // the pattern's end anchor also matches before one final line feed
        int end = n > 0 && text.charAt(n - 1) == '\n' ? n - 1 : n;
        if (unitStart >= end) {
            return Optional.empty();
        }
        String unit;
        if (text.charAt(unitStart) == '%') {
            if (unitStart + 1 != end) {
                return Optional.empty();
            }
            unit = "%";
        } else {
            while (i < end && isAsciiLetter(text.charAt(i))) {
                i++;
            }
            if (i != end || i == unitStart) {
                return Optional.empty();
            }
            unit = text.substring(unitStart, end);
        }
        if (!units.contains(unit)) {
            return Optional.empty();
        }
        double value = Double.parseDouble(text.substring(0, unitStart));
        boolean relative = "em".equals(unit) || "rem".equals(unit);
        boolean toRelative = "em".equals(coerceTo) || "rem".equals(coerceTo);
        if ("px".equals(coerceTo) && relative) {
            value = value * rootSize;
            unit = "px";
        } else if ("px".equals(unit) && toRelative) {
            value = value / rootSize;
            unit = coerceTo;
        } else if (toRelative && relative) {
            unit = coerceTo;
        }
        return Optional.of(new ValueAndUnit(PhpText.round(value, 3), unit));
    }

    /** The settings argument as an object whose keys win, or null for none. */
    private static JsonNode override(JsonNode nodeSettings, List<String> warnings) {
        if (nodeSettings == null) {
            return null;
        }
        if (nodeSettings.isBoolean()) {
            warnings.add(BOOLEAN_SETTINGS_WARNING);
            ObjectNode out = PhpArrays.NODES.objectNode();
            out.putObject("typography").put("fluid", nodeSettings.booleanValue());
            return out;
        }
        return PhpArrays.isArray(nodeSettings) ? nodeSettings : null;
    }

    /** {@code wp_parse_args}: the override's top-level key when it has it, else the site's. */
    private static JsonNode setting(JsonNode override, JsonNode site, String key) {
        if (override != null) {
            JsonNode value = PhpArrays.get(override, key);
            if (!value.isMissingNode()) {
                return value;
            }
        }
        return PhpArrays.get(site, key);
    }

    /** PHP's {@code log($x, 2)}: exact on a power of two, as C's {@code log2} is. */
    private static double log2(double x) {
        if (x > 0 && Double.isFinite(x)) {
            int exponent = Math.getExponent(x);
            if (x == Math.scalb(1.0, exponent)) {
                return exponent;
            }
        }
        return Math.log(x) / Math.log(2);
    }

    /** PHP's string of a value: a scalar's string cast; a list or an object as its JSON text. */
    private static String text(JsonNode node) {
        return PhpArrays.isArray(node) ? node.toString() : PhpArrays.toPhpString(node);
    }

    private static JsonNode node(String text) {
        return text == null ? PhpArrays.NODES.nullNode() : PhpArrays.NODES.textNode(text);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }
}
