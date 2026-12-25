package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Spacing sizes generated from {@code settings.spacing.spacingScale}: the medium size is slug {@code 50}; below it
 * come slugs 40, 30, ... ({@code Small}, {@code X-Small}, {@code 2X-Small}, ...) until a size would not be positive
 * (those steps move above) or the slug would reach 0; above it slugs 60, 70, ... ({@code Large}, {@code X-Large},
 * {@code 2X-Large}, ...). The operator {@code +} adds the increment; {@code *} multiplies by it (or divides, as needed
 * to move away from the medium size). Sizes are rounded to two decimals and carry the unit: {@code %} as is, any other
 * through {@code sanitize_title}.
 */
final class SpacingSizes {

    private SpacingSizes() {}

    /**
     * The constructor's step: a scale not yet keyed by origin is keyed by {@code origin}, and the origin's scale
     * sizes are merged with the origin's own {@code spacingSizes} (an explicit size wins by slug), sorted by slug as
     * numbers. A scale that is not an array is left as it is.
     */
    static void construct(
            ObjectNode data,
            Origin origin,
            UnaryOperator<String> sanitizeTitle,
            UserDataLimits limits,
            List<String> warnings) {
        JsonNode scale = PhpArrays.getPath(data, "settings", "spacing", "spacingScale");
        if (!PhpArrays.isSet(scale)) {
            return;
        }
        if (!PhpArrays.isArray(scale)) {
            // WordPress stops with a type error on such a scale
            return;
        }
        if (!hasOriginKey(scale)) {
            ObjectNode keyed = PhpArrays.NODES.objectNode();
            keyed.set(origin.key(), scale);
            PhpArrays.setPath(data, keyed, "settings", "spacing", "spacingScale");
        }
        JsonNode own = PhpArrays.getPath(data, "settings", "spacing", "spacingScale", origin.key());
        if (!PhpArrays.isSet(own)) {
            return;
        }
        JsonNode sizes = PhpArrays.getPath(data, "settings", "spacing", "spacingSizes", origin.key());
        if (sizes.isMissingNode()) {
            sizes = PhpArrays.NODES.arrayNode();
        }
        PhpArrays.setPath(
                data,
                merge(compute(own, sanitizeTitle, limits, warnings), sizes),
                "settings",
                "spacing",
                "spacingSizes",
                origin.key());
    }

    private static boolean hasOriginKey(JsonNode scale) {
        if (!scale.isObject()) {
            return false;
        }
        for (Origin origin : Origin.values()) {
            if (scale.has(origin.key())) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code compute_spacing_sizes}: the sizes of a scale, or none when the scale lacks a numeric {@code steps} (not
     * the integer 0), a numeric {@code mediumStep}, a {@code unit}, the operator {@code +} or {@code *}, or a numeric
     * {@code increment}. A scale whose {@code steps} are above the limits' cap is read as none and a warning is added
     * to {@code warnings}.
     */
    static ArrayNode compute(
            JsonNode scale, UnaryOperator<String> sanitizeTitle, UserDataLimits limits, List<String> warnings) {
        ArrayNode none = PhpArrays.NODES.arrayNode();
        JsonNode steps = PhpArrays.get(scale, "steps");
        JsonNode medium = PhpArrays.get(scale, "mediumStep");
        JsonNode unit = PhpArrays.get(scale, "unit");
        JsonNode operator = PhpArrays.get(scale, "operator");
        JsonNode increment = PhpArrays.get(scale, "increment");
        if (!isNumeric(steps)
                || isIntegerZero(steps)
                || !isNumeric(medium)
                || !PhpArrays.isSet(unit)
                || !operator.isTextual()
                || !(operator.textValue().equals("+") || operator.textValue().equals("*"))
                || !isNumeric(increment)) {
            return none;
        }
        if (PhpArrays.isArray(unit)) {
            // WordPress stops with a type error on an array unit
            return none;
        }
        String unitText = unit.isTextual() && unit.textValue().equals("%")
                ? "%"
                : sanitizeTitle.apply(PhpArrays.toPhpString(unit));
        boolean plus = operator.textValue().equals("+");
        double stepCount = number(steps);
        if (limits.spacingScaleStepsAbove(stepCount)) {
            warnings.add("The spacing scale asks for " + PhpArrays.toPhpString(steps)
                    + " steps, more than the limit of " + limits.maxSpacingScaleSteps() + "; it is read as no scale.");
            return none;
        }
        double by = number(increment);
        double mid = PhpText.round(stepCount / 2, 0);

        List<ObjectNode> below = new ArrayList<>();
        double current = number(medium);
        long xSmall = 0;
        boolean xSmallSet = false;
        int slug = 40;
        double remainder = 0;
        for (double count = mid - 1; stepCount > 1 && slug > 0 && count > 0; count--) {
            if (plus) {
                current -= by;
            } else if (by > 1) {
                current /= by;
            } else {
                current *= by;
            }
            if (current <= 0) {
                remainder = count;
                break;
            }
            String name = count == mid - 1 ? "Small" : (xSmallSet ? xSmall : "") + "X-Small";
            below.add(size(name, slug, PhpText.number(PhpText.round(current, 2)) + unitText));
            if (count == mid - 2) {
                xSmall = 2;
                xSmallSet = true;
            }
            if (count < mid - 2) {
                xSmall++;
                xSmallSet = true;
            }
            slug -= 10;
        }
        double above = stepCount - mid + remainder;
        if (!plus && by == 0 && above > 0) {
            // a division by zero: WordPress stops with a fatal error
            return none;
        }
        ArrayNode sizes = PhpArrays.NODES.arrayNode();
        for (int i = below.size() - 1; i >= 0; i--) {
            sizes.add(below.get(i));
        }
        sizes.add(size("Medium", 50, PhpArrays.toPhpString(medium) + unitText));
        current = number(medium);
        long xLarge = 0;
        boolean xLargeSet = false;
        slug = 60;
        for (long i = 0; i < above; i++) {
            if (plus) {
                current += by;
            } else if (by >= 1) {
                current *= by;
            } else {
                current /= by;
            }
            String name = i == 0 ? "Large" : (xLargeSet ? xLarge : "") + "X-Large";
            sizes.add(size(name, slug, PhpText.number(PhpText.round(current, 2)) + unitText));
            if (i == 1) {
                xLarge = 2;
                xLargeSet = true;
            }
            if (i > 1) {
                xLarge++;
                xLargeSet = true;
            }
            slug += 10;
        }
        return sizes;
    }

    private static ObjectNode size(String name, long slug, String size) {
        return PhpArrays.NODES
                .objectNode()
                .put("name", name)
                .put("slug", Long.toString(slug))
                .put("size", size);
    }

    /**
     * {@code merge_spacing_sizes}: without base sizes the incoming value as it is; otherwise both lists by slug (an
     * incoming size replacing a base size of the same slug in place), sorted by slug as numbers, equal ones keeping
     * their order. An item whose slug is an array, or that is a string, is skipped (WordPress stops with a type error).
     */
    static JsonNode merge(JsonNode base, JsonNode incoming) {
        if (PhpArrays.isEmpty(base)) {
            return PhpArrays.copy(incoming);
        }
        Map<Key, JsonNode> merged = new LinkedHashMap<>();
        for (JsonNode list : new JsonNode[] {base, incoming}) {
            for (JsonNode item : PhpArrays.values(list)) {
                Key key = Key.of(item);
                if (key != null) {
                    merged.put(key, item);
                }
            }
        }
        List<Map.Entry<Key, JsonNode>> entries = new ArrayList<>(merged.entrySet());
        entries.sort((a, b) -> a.getKey().compareTo(b.getKey()));
        ArrayNode out = PhpArrays.NODES.arrayNode();
        entries.forEach(e -> out.add(PhpArrays.copy(e.getValue())));
        return out;
    }

    /** A PHP array key made from a slug: an integer key or a string key. */
    private record Key(boolean integer, long value, String text) implements Comparable<Key> {

        /** The key {@code $item['slug']} makes, or null where WordPress stops with a type error. */
        static Key of(JsonNode item) {
            if (item.isTextual() || (PhpArrays.isArray(item) && PhpArrays.isArray(PhpArrays.get(item, "slug")))) {
                return null;
            }
            JsonNode slug = PhpArrays.get(item, "slug");
            if (slug.isTextual()) {
                String s = slug.textValue();
                return PhpArrays.isIntegerKey(s) ? new Key(true, Long.parseLong(s), null) : new Key(false, 0, s);
            }
            if (slug.isBoolean()) {
                return new Key(true, slug.booleanValue() ? 1 : 0, null);
            }
            if (slug.isIntegralNumber() && slug.canConvertToLong()) {
                return new Key(true, slug.longValue(), null);
            }
            if (slug.isNumber()) {
                double d = slug.doubleValue();
                boolean fits = Double.isFinite(d) && d >= -0x1p63 && d < 0x1p63;
                return new Key(true, fits ? (long) d : 0, null);
            }
            return new Key(false, 0, "");
        }

        /** PHP's {@code SORT_NUMERIC} key order: integers as they are, strings by their leading number. */
        @Override
        public int compareTo(Key other) {
            if (integer && other.integer) {
                return Long.compare(value, other.value);
            }
            double a = numeric();
            double b = other.numeric();
            return a == b ? 0 : a < b ? -1 : 1;
        }

        private double numeric() {
            return integer ? value : leadingNumber(text);
        }
    }

    /**
     * The number a C {@code strtod} reads at the start of the text (after white space), or 0 when there is none:
     * {@code " 5"} is 5, {@code "5abc"} 5, {@code "1e2"} 100, {@code ".5"} 0.5, {@code "inf"} and {@code "0x1"} 0.
     */
    static double leadingNumber(String text) {
        int n = text.length();
        int i = 0;
        while (i < n && " \t\n\u000b\f\r".indexOf(text.charAt(i)) >= 0) {
            i++;
        }
        int start = i;
        if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < n && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < n && text.charAt(i) == '.') {
            i++;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
                digits++;
            }
        }
        if (digits == 0) {
            return 0;
        }
        int end = i;
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            if (j < n && isDigit(text.charAt(j))) {
                while (j < n && isDigit(text.charAt(j))) {
                    j++;
                }
                end = j;
            }
        }
        return Double.parseDouble(text.substring(start, end));
    }

    /** PHP's {@code is_numeric}: an integer, a float or a numeric string. */
    static boolean isNumeric(JsonNode v) {
        if (v.isNumber()) {
            return true;
        }
        return v.isTextual() && !Double.isNaN(ThemeJsonSchema.numericString(v.textValue()));
    }

    private static boolean isIntegerZero(JsonNode v) {
        return v.isIntegralNumber() && v.canConvertToLong() && v.longValue() == 0;
    }

    /** A numeric value as PHP's arithmetic reads it. */
    private static double number(JsonNode v) {
        return v.isTextual() ? ThemeJsonSchema.numericString(v.textValue()) : v.doubleValue();
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
