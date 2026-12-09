package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;

/** PHP's reading of saved block attribute values, where the core renderers rely on it. */
public final class PhpValues {

    private PhpValues() {}

    /**
     * PHP's truthiness of a decoded JSON value: false for absent, null, false, 0, 0.0, {@code ""}, {@code "0"} and an
     * empty array or object; true otherwise ({@code "false"}, {@code "0.0"} and {@code " "} among them).
     */
    public static boolean truthy(JsonNode value) {
        return !org.quarkword.core.runtime.PhpValues.isEmpty(value);
    }

    /**
     * PHP's {@code is_int} of a decoded JSON value: an integer that fits in 64 bits ({@code json_decode} gives a float
     * for a larger one, and for {@code 1.0} and {@code 1e2}).
     */
    public static boolean isInt(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToLong();
    }

    /** PHP 8's {@code (string)} of a float, with the default {@code precision} of 14 digits: {@code 1.5}, {@code 2}, {@code 1.0E+25}. */
    public static String floatString(double value) {
        return org.quarkword.core.runtime.PhpValues.floatString(value);
    }
}
