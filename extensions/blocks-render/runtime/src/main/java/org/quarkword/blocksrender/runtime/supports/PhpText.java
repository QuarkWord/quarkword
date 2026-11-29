package org.quarkword.blocksrender.runtime.supports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.quarkword.lib.phpserialize.PhpFloat;

/** Numbers as PHP writes them into CSS: the {@code (string)} cast of a float, with and without {@code round(x, 3)}. */
final class PhpText {

    private PhpText() {}

    /** PHP's {@code (string) $float}: 14 significant digits, {@code 1.0} as {@code 1}, {@code -0.0} as {@code -0}. */
    static String number(double value) {
        return PhpFloat.castToString(value);
    }

    /**
     * PHP's {@code (string) round($float, 3)}: three decimals, a half rounded away from zero on the decimal value
     * PHP sees (its pre-rounding step on the shortest decimal form), then the cast.
     */
    static String round3(double value) {
        if (!Double.isFinite(value)) {
            return number(value);
        }
        BigDecimal rounded = new BigDecimal(Double.toString(value)).setScale(3, RoundingMode.HALF_UP);
        double result = rounded.doubleValue();
        if (result == 0 && (value < 0 || (value == 0 && 1 / value < 0))) {
            result = -0.0;
        }
        return number(result);
    }
}
