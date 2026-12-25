package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Objects;

/** WordPress's theme.json schema versions and their migration to the latest one. */
public final class ThemeJsonSchema {

    /** The latest schema version. */
    public static final int LATEST = 3;

    /** Settings renamed by version 2, each a group and its old and new key. */
    private static final String[][] V1_RENAMES = {
        {"border", "customRadius", "radius"},
        {"spacing", "customMargin", "margin"},
        {"spacing", "customPadding", "padding"},
        {"typography", "customLineHeight", "lineHeight"}
    };

    private ThemeJsonSchema() {}

    /**
     * {@code WP_Theme_JSON_Schema::migrate}: data without a {@code version} (or with a {@code null} one, or that is not
     * an array) becomes {@code {"version":3}}; a version loosely equal to 1 ({@code 1}, {@code 1.0}, {@code true},
     * {@code "1"}, {@code " 1"}, {@code "1e0"}) migrates to version 2, then on to 3; one loosely equal to 2 migrates to
     * 3; any other version passes unchanged. Version 2 renames four settings at the root of {@code settings} and in
     * each block's settings; version 3 turns off the default font and spacing sizes where the root settings define
     * their own, except for the {@code custom} origin. Returns a new tree.
     */
    public static JsonNode migrate(JsonNode data, Origin origin) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(origin, "origin");
        JsonNode version = PhpArrays.get(data, "version");
        if (!PhpArrays.isSet(version)) {
            return PhpArrays.NODES.objectNode().put("version", LATEST);
        }
        // only an object can hold a "version" key
        ObjectNode out = (ObjectNode) PhpArrays.copy(data);
        if (looselyEquals(version, 1)) {
            toVersion2(out);
            toVersion3(out, origin);
        } else if (looselyEquals(version, 2)) {
            toVersion3(out, origin);
        }
        return out;
    }

    private static void toVersion2(ObjectNode data) {
        JsonNode settings = data.get("settings");
        if (settings != null && settings.isObject()) {
            rename((ObjectNode) settings);
            JsonNode blocks = settings.get("blocks");
            if (blocks != null) {
                for (JsonNode block : PhpArrays.values(blocks)) {
                    if (block.isObject()) {
                        rename((ObjectNode) block);
                    }
                }
            }
        }
        data.put("version", 2);
    }

    /** Moves each old key's value to its new key (in place when the new key exists); a null value stays. */
    private static void rename(ObjectNode settings) {
        for (String[] rename : V1_RENAMES) {
            JsonNode group = settings.get(rename[0]);
            if (group == null || !group.isObject()) {
                continue;
            }
            JsonNode value = group.get(rename[1]);
            if (value == null || value.isNull()) {
                continue;
            }
            ObjectNode g = (ObjectNode) group;
            g.set(rename[2], value);
            g.remove(rename[1]);
        }
    }

    private static void toVersion3(ObjectNode data, Origin origin) {
        if (origin != Origin.CUSTOM) {
            JsonNode settings = PhpArrays.get(data, "settings");
            JsonNode typography = PhpArrays.get(settings, "typography");
            if (PhpArrays.isSet(PhpArrays.get(typography, "fontSizes"))) {
                ((ObjectNode) typography).put("defaultFontSizes", false);
            }
            JsonNode spacing = PhpArrays.get(settings, "spacing");
            boolean sizes = PhpArrays.isSet(PhpArrays.get(spacing, "spacingSizes"));
            if (sizes || PhpArrays.isSet(PhpArrays.get(spacing, "spacingScale"))) {
                ((ObjectNode) spacing).put("defaultSpacingSizes", false);
            }
            if (sizes) {
                ((ObjectNode) spacing).remove("spacingScale");
            }
        }
        data.put("version", LATEST);
    }

    /** PHP 8's {@code $value == $number} for an integer. */
    static boolean looselyEquals(JsonNode value, int number) {
        if (value.isBoolean()) {
            return value.booleanValue() == (number != 0);
        }
        if (value.isNumber()) {
            return value.isIntegralNumber() && value.canConvertToLong()
                    ? value.longValue() == number
                    : value.doubleValue() == number;
        }
        if (value.isTextual()) {
            double numeric = numericString(value.textValue());
            return numeric == number;
        }
        return false;
    }

    /**
     * The value of a PHP numeric string (optional leading and trailing whitespace, a sign, digits with an optional
     * fraction and exponent), or NaN when the text is not numeric.
     */
    static double numericString(String text) {
        int n = text.length();
        int start = 0;
        while (start < n && isWhitespace(text.charAt(start))) {
            start++;
        }
        int end = n;
        while (end > start && isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        int i = start;
        if (i < end && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < end && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < end && text.charAt(i) == '.') {
            i++;
            while (i < end && isDigit(text.charAt(i))) {
                i++;
                digits++;
            }
        }
        if (digits == 0) {
            return Double.NaN;
        }
        if (i < end && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < end && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            if (j < end && isDigit(text.charAt(j))) {
                while (j < end && isDigit(text.charAt(j))) {
                    j++;
                }
                i = j;
            }
        }
        if (i != end) {
            return Double.NaN;
        }
        return Double.parseDouble(text.substring(start, end));
    }

    private static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
