package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import org.quarkword.lib.phpserialize.PhpFloat;

/**
 * Values as PHP turns them into attribute text in the wrapper path: the string conversion of a decoded JSON value,
 * and the {@code is_scalar() && !is_bool()} test with the {@code (string)} cast that {@code apply_block_supports} and
 * {@code get_block_wrapper_attributes} apply to every value. Internal to blocks-render, no compatibility promise.
 */
public final class PhpStrings {

    private static final BigInteger LONG_MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private PhpStrings() {}

    /**
     * PHP's string conversion of a decoded JSON value, as {@code 'align' . $value} gives it: text as is, an integer in
     * decimal, a float as its {@code (string)} cast, {@code true} as {@code 1}, {@code false} and {@code null} as
     * {@code ""}, an array as {@code Array}.
     */
    public static String concat(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        if (value.isTextual()) {
            return value.textValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? "1" : "";
        }
        if (value.isNumber()) {
            return number(value);
        }
        return "Array";
    }

    /**
     * The value as the wrapper path prints it when it is a PHP scalar other than a boolean: text as is, an integer in
     * decimal (one beyond 64 bits is a float to PHP), a float as its {@code (string)} cast; {@code null} for
     * {@code null}, booleans, collections and every other value. A Jackson node is read as the JSON value it holds.
     */
    public static String scalar(Object value) {
        return switch (value) {
            case null -> null;
            case String s -> s;
            case Boolean b -> null;
            case Integer i -> Integer.toString(i);
            case Long l -> Long.toString(l);
            case Short s -> Short.toString(s);
            case Byte b -> Byte.toString(b);
            case BigInteger b -> integer(b);
            case Double d -> PhpFloat.castToString(d);
            case Float f -> PhpFloat.castToString(f);
            case BigDecimal d -> PhpFloat.castToString(d.doubleValue());
            case JsonNode node -> node.isTextual() ? node.textValue() : node.isNumber() ? number(node) : null;
            default -> null;
        };
    }

    private static String number(JsonNode node) {
        if (node.isIntegralNumber()) {
            return integer(node.bigIntegerValue());
        }
        return PhpFloat.castToString(node.doubleValue());
    }

    private static String integer(BigInteger value) {
        if (value.compareTo(LONG_MIN) < 0 || value.compareTo(LONG_MAX) > 0) {
            return PhpFloat.castToString(value.doubleValue());
        }
        return value.toString();
    }
}
