package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.PhpNumeric;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.supports.FluidTypography;

/**
 * WordPress's fluid typography on the request's settings snapshot: the theme.json {@code settings.typography.fluid}
 * and {@code settings.layout.wideSize} of the active theme, with a caller's settings merged over them at the top
 * level. Every number prints as PHP prints a float.
 */
@ApplicationScoped
@DefaultBean
public class DefaultFluidTypography implements FluidTypography {

    private static final Logger LOG = Logger.getLogger(DefaultFluidTypography.class);

    private static final String DEFAULT_MIN_VIEWPORT = "320px";
    private static final String DEFAULT_MAX_VIEWPORT = "1600px";
    private static final String DEFAULT_MIN_FONT_SIZE = "14px";
    private static final double MIN_FACTOR = 0.25;
    private static final double MAX_FACTOR = 0.75;
    private static final double FACTOR_SLOPE = 0.075;

    private final GlobalSettings settings;

    @Inject
    public DefaultFluidTypography(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public Optional<String> fontSizeValue(JsonNode preset, JsonNode settingsOverride) {
        Objects.requireNonNull(preset, "preset");
        JsonNode size = preset.get("size");
        if (!Supports.isSet(size)) {
            return Optional.empty();
        }
        JsonNode presetFluid = preset.get("fluid");
        String sizeText = text(size);
        if ((presetFluid != null && presetFluid.isBoolean() && !presetFluid.booleanValue())
                || Supports.phpEmpty(size)) {
            return Optional.of(sizeText);
        }
        Merged merged = merged(settingsOverride);
        JsonNode typographyFluid = merged.get("typography").path("fluid");
        if (Supports.phpEmpty(typographyFluid) && Supports.phpEmpty(presetFluid)) {
            return Optional.of(sizeText);
        }
        JsonNode fluid = typographyFluid.isContainerNode() ? typographyFluid : null;
        String minViewport = DEFAULT_MIN_VIEWPORT;
        String maxViewport = DEFAULT_MAX_VIEWPORT;
        String minLimit = DEFAULT_MIN_FONT_SIZE;
        JsonNode wideSize = merged.get("layout").path("wideSize");
        if (Supports.isSet(wideSize)
                && parse(argument(wideSize), "", DEFAULT_ROOT_SIZE, DEFAULT_UNITS)
                        .isPresent()) {
            maxViewport = argument(wideSize);
        }
        if (fluid != null) {
            JsonNode minViewportSetting = fluid.get("minViewportWidth");
            if (Supports.isSet(minViewportSetting)) {
                minViewport = argument(minViewportSetting);
            }
            JsonNode maxViewportSetting = fluid.get("maxViewportWidth");
            if (Supports.isSet(maxViewportSetting)) {
                maxViewport = argument(maxViewportSetting);
            }
            JsonNode minFontSize = fluid.get("minFontSize");
            if (Supports.isSet(minFontSize)
                    && parse(argument(minFontSize), "", DEFAULT_ROOT_SIZE, DEFAULT_UNITS)
                            .isPresent()) {
                minLimit = argument(minFontSize);
            }
        }
        JsonNode minRaw = presetFluid != null && presetFluid.isContainerNode() ? presetFluid.get("min") : null;
        JsonNode maxRaw = presetFluid != null && presetFluid.isContainerNode() ? presetFluid.get("max") : null;

        Optional<ValueAndUnit> preferred = valueAndUnit(size, "", DEFAULT_ROOT_SIZE, DEFAULT_UNITS);
        if (preferred.isEmpty()) {
            return Optional.of(sizeText);
        }
        String unit = preferred.get().unit();
        double value = preferred.get().value();
        Optional<ValueAndUnit> limit = parse(minLimit, unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS);
        boolean noBounds = Supports.phpEmpty(minRaw) && Supports.phpEmpty(maxRaw);
        if (limit.isPresent() && noBounds && value <= limit.get().value()) {
            return Optional.of(sizeText);
        }
        String maximum = Supports.phpEmpty(maxRaw) ? PhpText.number(value) + unit : argument(maxRaw);
        String minimum;
        if (Supports.phpEmpty(minRaw)) {
            double px = "px".equals(unit) ? value : value * DEFAULT_ROOT_SIZE;
            double factor = Math.min(MAX_FACTOR, Math.max(MIN_FACTOR, 1 - FACTOR_SLOPE * log2(px)));
            double calculated = PhpText.round3Value(value * factor);
            if (limit.isPresent() && calculated <= limit.get().value()) {
                minimum = PhpText.number(limit.get().value()) + limit.get().unit();
            } else {
                minimum = PhpText.number(calculated) + unit;
            }
        } else {
            minimum = argument(minRaw);
        }
        Optional<String> computed = computedFluidValue(new FluidArgs(minViewport, maxViewport, minimum, maximum, 1));
        if (computed.isEmpty() || computed.get().isEmpty() || "0".equals(computed.get())) {
            return Optional.of(sizeText);
        }
        return computed;
    }

    @Override
    public Optional<ValueAndUnit> valueAndUnit(JsonNode raw, String coerceTo, double rootSize, List<String> units) {
        if (raw == null || raw.isMissingNode() || raw.isNull() || !(raw.isTextual() || raw.isNumber())) {
            LOG.debug("wp_get_typography_value_and_unit: raw size value must be a string, integer, or float");
            return Optional.empty();
        }
        if (Supports.phpEmpty(raw)) {
            return Optional.empty();
        }
        return parse(text(raw), coerceTo, rootSize, units);
    }

    @Override
    public Optional<String> computedFluidValue(FluidArgs args) {
        Objects.requireNonNull(args, "args");
        Optional<ValueAndUnit> minimum = parse(args.minFontSize(), "", DEFAULT_ROOT_SIZE, DEFAULT_UNITS);
        String unit = minimum.map(ValueAndUnit::unit).orElse("rem");
        Optional<ValueAndUnit> maximum = parse(args.maxFontSize(), unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS);
        if (minimum.isEmpty() || maximum.isEmpty()) {
            return Optional.empty();
        }
        ValueAndUnit minimumRem = parse(args.minFontSize(), "rem", DEFAULT_ROOT_SIZE, DEFAULT_UNITS)
                .orElseThrow();
        Optional<ValueAndUnit> minViewport = parse(args.minViewport(), unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS);
        Optional<ValueAndUnit> maxViewport = parse(args.maxViewport(), unit, DEFAULT_ROOT_SIZE, DEFAULT_UNITS);
        if (minViewport.isEmpty() || maxViewport.isEmpty()) {
            return Optional.empty();
        }
        double range = maxViewport.get().value() - minViewport.get().value();
        if (range == 0) {
            return Optional.empty();
        }
        String offset = PhpText.round3(minViewport.get().value() / 100) + unit;
        // the division comes first, as PHP evaluates it: the order decides values that land on a rounding halfway
        double linear = 100 * ((maximum.get().value() - minimum.get().value()) / range);
        double scaled = PhpText.round3Value(linear * args.scaleFactor());
        String slope = scaled == 0 ? "1" : PhpText.number(scaled);
        return Optional.of("clamp(" + args.minFontSize() + ", " + PhpText.number(minimumRem.value()) + minimumRem.unit()
                + " + ((1vw - " + offset + ") * " + slope + "), " + args.maxFontSize() + ")");
    }

    /**
     * The parse of a size text: PHP's numeric strings get {@code px}; the shape is ASCII digits, an optional dot,
     * one or more digits, then ASCII letters or {@code %}, and at most one line feed after them (where PHP's {@code $}
     * still matches); the unit must be acceptable; then the conversion.
     */
    private static Optional<ValueAndUnit> parse(String raw, String coerceTo, double rootSize, List<String> units) {
        if (raw == null || raw.isEmpty() || "0".equals(raw)) {
            return Optional.empty();
        }
        String text = PhpNumeric.isNumeric(raw) ? raw + "px" : raw;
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
        int end = text.charAt(n - 1) == '\n' ? n - 1 : n;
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
        return Optional.of(new ValueAndUnit(PhpText.round3Value(value), unit));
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

    /** The PHP string of a scalar node ({@code (string) $size}); a container has none and is written as its JSON. */
    private static String text(JsonNode node) {
        String scalar = PhpText.scalar(node);
        return scalar != null ? scalar : node.toString();
    }

    /** A setting passed on to the size parser: its text for a string or a number, null for anything else. */
    private static String argument(JsonNode node) {
        return node != null && (node.isTextual() || node.isNumber()) ? PhpText.scalar(node) : null;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** The theme settings with the override's top-level keys in place of the snapshot's ({@code wp_parse_args}). */
    private Merged merged(JsonNode override) {
        SettingsSnapshot snapshot = SettingsSnapshot.of(ScopeAccess.current(), settings);
        JsonNode merge = null;
        if (override != null && !override.isMissingNode() && !override.isNull()) {
            if (override.isBoolean()) {
                LOG.debug("wp_get_typography_font_size_value: a boolean settings argument is deprecated");
                merge = JsonNodeFactory.instance
                        .objectNode()
                        .set("typography", JsonNodeFactory.instance.objectNode().put("fluid", override.booleanValue()));
            } else if (override.isObject()) {
                merge = override;
            } else {
                LOG.debugf(
                        "wp_get_typography_font_size_value: a settings argument of type %s is no override",
                        override.getNodeType());
            }
        }
        return new Merged(snapshot.settings(), merge);
    }

    /** A shallow merge: the override's top-level keys win, the rest is the theme's. */
    private record Merged(JsonNode base, JsonNode override) {
        JsonNode get(String key) {
            if (override != null && override.has(key)) {
                return override.get(key);
            }
            return base.path(key);
        }
    }
}
