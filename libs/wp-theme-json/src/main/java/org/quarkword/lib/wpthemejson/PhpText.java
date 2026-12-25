package org.quarkword.lib.wpthemejson;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * PHP 8.4's number texts and rounding: the {@code (string)} cast of a float ({@code precision} 14), the
 * {@code json_encode} float ({@code serialize_precision} -1, the shortest text that reads back as the same float) and
 * {@code round} (half away from zero, judged against the float nearest to the decimal half).
 */
final class PhpText {

    /** PHP's default {@code precision}. */
    static final int PRECISION = 14;

    private static final double[] POWERS_OF_TEN = {
        1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18, 1e19,
        1e20, 1e21, 1e22
    };

    private PhpText() {}

    /** {@code (string) $value} for a float: {@code 0.33333333333333}, {@code 1.0E+15}, {@code -0}, {@code INF}. */
    static String number(double value) {
        if (Double.isNaN(value)) {
            return "NAN";
        }
        if (Double.isInfinite(value)) {
            return value > 0 ? "INF" : "-INF";
        }
        return gcvt(value, PRECISION, 'E');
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
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("json_encode cannot write " + value);
        }
        return gcvt(value, -1, 'e');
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

    /**
     * The shortest decimal that reads back as {@code magnitude} (the closest one when two are as short). Java's
     * {@code Double.toString} gives it, except that it never writes fewer than two digits, so a one-digit form is
     * tried too.
     */
    private static BigDecimal shortest(double magnitude) {
        BigDecimal java = new BigDecimal(Double.toString(magnitude)).stripTrailingZeros();
        if (java.precision() != 2) {
            return java;
        }
        BigDecimal exact = new BigDecimal(magnitude);
        BigDecimal best = null;
        for (RoundingMode mode : new RoundingMode[] {RoundingMode.DOWN, RoundingMode.UP}) {
            BigDecimal candidate = java.round(new MathContext(1, mode));
            if (Double.parseDouble(candidate.toString()) == magnitude
                    && (best == null
                            || candidate
                                            .subtract(exact)
                                            .abs()
                                            .compareTo(best.subtract(exact).abs())
                                    < 0)) {
                best = candidate;
            }
        }
        return best == null ? java : best.stripTrailingZeros();
    }

    /**
     * PHP's {@code zend_gcvt}: {@code digits} significant digits (or, when negative, the shortest digits that read back
     * as the same float), trailing zeros dropped, in exponent form when the decimal point lies more than {@code
     * digits} (17 for the shortest form) places right of the first digit or more than three places left of it.
     */
    static String gcvt(double value, int digits, char exponentChar) {
        StringBuilder out = new StringBuilder(32);
        boolean negative = value < 0 || (value == 0 && 1 / value < 0);
        if (negative) {
            out.append('-');
        }
        if (value == 0) {
            return out.append('0').toString();
        }
        double magnitude = Math.abs(value);
        int width = digits < 0 ? 17 : digits;
        BigDecimal decimal = digits < 0
                ? shortest(magnitude)
                : new BigDecimal(magnitude).round(new MathContext(digits, RoundingMode.HALF_EVEN));
        decimal = decimal.stripTrailingZeros();
        String figures = decimal.unscaledValue().toString();
        int point = figures.length() - decimal.scale();
        if (point < 0 ? point < -3 : point > width) {
            int exponent = point - 1;
            out.append(figures.charAt(0)).append('.');
            out.append(figures.length() == 1 ? "0" : figures.substring(1));
            out.append(exponentChar).append(exponent < 0 ? '-' : '+').append(Math.abs(exponent));
        } else if (point < 0) {
            out.append("0.");
            for (int i = point; i < 0; i++) {
                out.append('0');
            }
            out.append(figures);
        } else {
            for (int i = 0; i < point; i++) {
                out.append(i < figures.length() ? figures.charAt(i) : '0');
            }
            if (point < figures.length()) {
                if (point == 0) {
                    out.append('0');
                }
                out.append('.').append(figures, point, figures.length());
            }
        }
        return out.toString();
    }
}
