package org.quarkword.lib.wpthemejson;

import java.math.BigDecimal;
import org.quarkword.lib.phpjson.PhpNumbers;

/**
 * PHP 8.4's number texts and rounding: the {@code (string)} cast of a float ({@code precision} 14), the
 * {@code json_encode} float ({@code serialize_precision} -1, the shortest text that reads back as the same float), both
 * the shared PHP JSON library's {@link PhpNumbers}, and {@code round} (half away from zero, judged against the float
 * nearest to the decimal half).
 */
final class PhpText {

    private static final double[] POWERS_OF_TEN = {
        1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18, 1e19,
        1e20, 1e21, 1e22
    };

    private PhpText() {}

    /** {@code (string) $value} for a float: {@code 0.33333333333333}, {@code 1.0E+15}, {@code -0}, {@code INF}. */
    static String number(double value) {
        return PhpNumbers.stringCast(value);
    }

    /** {@code (string) $value} for an integer. */
    static String number(long value) {
        return Long.toString(value);
    }

    /**
     * A finite float as {@code json_encode} writes it without flags ({@code 9.223372036854776e+18}, {@code 1}, {@code
     * 0.1}); {@code json_encode} fails on infinite and NaN values, so they are refused.
     *
     * @throws IllegalArgumentException for an infinite or NaN value
     */
    static String json(double value) {
        return PhpNumbers.jsonFloat(value);
    }

    /** PHP's {@code round($value, $places)}, half away from zero. */
    static double round(double value, int places) {
        if (!Double.isFinite(value) || value == 0.0) {
            return value;
        }
        int magnitude = places == Integer.MIN_VALUE ? Integer.MAX_VALUE : Math.abs(places);
        double exponent = magnitude < POWERS_OF_TEN.length ? POWERS_OF_TEN[magnitude] : Math.pow(10.0, magnitude);
        double scaled = places > 0 ? value * exponent : value / exponent;
        double integral;
        double next;
        if (value >= 0.0) {
            integral = Math.floor(scaled);
            next = integral + 1.0;
        } else {
            integral = Math.ceil(scaled);
            next = integral - 1.0;
        }
        if ((places > 0 ? next / exponent : next * exponent) == value) {
            integral = next;
        }
        if (Math.abs(integral) >= 1e16) {
            return value;
        }
        double half = integral + Math.copySign(0.5, integral);
        double edge = Math.abs(places > 0 ? half / exponent : half * exponent);
        if (Math.abs(value) >= edge) {
            integral += Math.copySign(1.0, integral);
        }
        if (magnitude < 23) {
            return places > 0 ? integral / exponent : integral * exponent;
        }
        double result = new BigDecimal(integral).scaleByPowerOfTen(-places).doubleValue();
        return Double.isFinite(result) ? result : value;
    }
}
