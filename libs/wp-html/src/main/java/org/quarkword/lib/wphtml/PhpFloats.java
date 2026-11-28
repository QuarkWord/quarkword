package org.quarkword.lib.wphtml;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** PHP's string conversion of a float. */
final class PhpFloats {

    private static final MathContext PRECISION = new MathContext(14, RoundingMode.HALF_EVEN);

    private PhpFloats() {}

    /**
     * {@code (string) $d} in PHP with {@code precision} 14: 14 significant digits rounded half-even, trailing zeros
     * dropped, and exponent notation ({@code 1.0E+20}, {@code 1.0E-5}) when the decimal exponent is below -4 or at
     * least 14. {@code NAN}, {@code INF}, {@code -INF} and {@code -0} are PHP's texts.
     */
    static String toPhpString(double d) {
        if (Double.isNaN(d)) {
            return "NAN";
        }
        if (Double.isInfinite(d)) {
            return d > 0 ? "INF" : "-INF";
        }
        String sign = (d < 0 || (d == 0.0 && 1 / d < 0)) ? "-" : "";
        if (d == 0.0) {
            return sign + "0";
        }
        BigDecimal rounded = new BigDecimal(Math.abs(d)).round(PRECISION).stripTrailingZeros();
        String digits = rounded.unscaledValue().toString();
        // the value is 0.<digits> x 10^point
        int point = digits.length() - rounded.scale();
        StringBuilder out = new StringBuilder(sign);
        if (point < -3 || point > 14) {
            out.append(digits.charAt(0)).append('.');
            out.append(digits.length() == 1 ? "0" : digits.substring(1));
            int exponent = point - 1;
            out.append('E').append(exponent < 0 ? '-' : '+').append(Math.abs(exponent));
        } else if (point <= 0) {
            out.append("0.").append("0".repeat(-point)).append(digits);
        } else if (point >= digits.length()) {
            out.append(digits).append("0".repeat(point - digits.length()));
        } else {
            out.append(digits, 0, point).append('.').append(digits, point, digits.length());
        }
        return out.toString();
    }
}
