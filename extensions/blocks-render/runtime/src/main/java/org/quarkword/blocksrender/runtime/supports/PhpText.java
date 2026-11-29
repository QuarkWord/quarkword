package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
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
        return number(round3Value(value));
    }

    /** PHP's {@code round($float, 3)} as a value: the rounding of {@link #round3} before the cast. */
    static double round3Value(double value) {
        if (!Double.isFinite(value)) {
            return value;
        }
        BigDecimal rounded = new BigDecimal(Double.toString(value)).setScale(3, RoundingMode.HALF_UP);
        double result = rounded.doubleValue();
        if (result == 0 && (value < 0 || (value == 0 && 1 / value < 0))) {
            result = -0.0;
        }
        return result;
    }

    /**
     * PHP's {@code (string)} cast of a decoded JSON scalar: text as it is, an integer's digits, a float through
     * {@link #number} (an integer beyond 64 bits is a float to PHP's decoder), {@code true} as {@code 1}, {@code false}
     * and {@code null} as {@code ""}; null for a container, which has no scalar text.
     */
    static String scalar(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue() ? "1" : "";
        }
        if (node.isIntegralNumber() && !node.isBigInteger()) {
            return node.bigIntegerValue().toString();
        }
        if (node.isNumber()) {
            return number(node.doubleValue());
        }
        return null;
    }
}
