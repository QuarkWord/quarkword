package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import org.quarkword.lib.phpserialize.PhpFloat;

/** Numbers as PHP writes them into CSS: the {@code (string)} cast of a float and of a decoded JSON scalar. */
final class PhpText {

    private PhpText() {}

    /** PHP's {@code (string) $float}: 14 significant digits, {@code 1.0} as {@code 1}, {@code -0.0} as {@code -0}. */
    static String number(double value) {
        return PhpFloat.castToString(value);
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
