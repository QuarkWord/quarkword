package org.quarkword.lib.phpserialize;

import java.util.regex.Pattern;

/**
 * PHP float, serialized as {@code d:1.5;}.
 *
 * <p>{@code raw} keeps the exact lexeme read by the parser, for inspection; it is {@code null} for values
 * created in Java. A non-null {@code raw} must be a valid PHP float lexeme that denotes {@code value}. Writing
 * ignores it and writes the double as PHP's {@code serialize()} does ({@code d:+1.50;} reads back as
 * {@code d:1.5;}), which reproduces every lexeme PHP itself writes. Equality considers only {@code value} (with
 * {@code NaN} equal to {@code NaN} and {@code 0.0} distinct from {@code -0.0}).
 */
public record PhpFloat(double value, String raw) implements PhpValue {

    /** PHP's float grammar: optional sign, digits with an optional fraction (or a bare fraction), optional exponent. */
    private static final Pattern LEXEME = Pattern.compile("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?|-?INF|NAN");

    public PhpFloat {
        if (raw != null && Double.compare(parseLexeme(raw), value) != 0) {
            throw new IllegalArgumentException("raw lexeme '" + raw + "' does not denote " + value);
        }
    }

    public PhpFloat(double value) {
        this(value, null);
    }

    /**
     * PHP's {@code (string)} cast of a float: the value rounded to 14 significant digits ({@code precision}), plain
     * notation up to 1e14 and {@code D.DDDE+N} beyond ({@code 1.0} is {@code "1"}, {@code 1.0 / 3} is
     * {@code "0.33333333333333"}, {@code 1e15} is {@code "1.0E+15"}, {@code -0.0} is {@code "-0"}); {@code INF},
     * {@code -INF} and {@code NAN} for the non-finite values. Not what {@code serialize()} writes: see the class
     * comment.
     */
    public static String castToString(double value) {
        return PhpFloatFormat.castToString(value);
    }

    /** True when {@code s} is a float lexeme PHP would have written. */
    static boolean isLexeme(String s) {
        return LEXEME.matcher(s).matches();
    }

    /**
     * Parses a PHP float lexeme.
     *
     * @throws IllegalArgumentException when the text is not a lexeme
     */
    static double parseLexeme(String s) {
        if (!isLexeme(s)) {
            throw new IllegalArgumentException("invalid float literal '" + s + "'");
        }
        return switch (s) {
            case "INF" -> Double.POSITIVE_INFINITY;
            case "-INF" -> Double.NEGATIVE_INFINITY;
            case "NAN" -> Double.NaN;
            default -> Double.parseDouble(s);
        };
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PhpFloat other && Double.compare(value, other.value) == 0;
    }

    @Override
    public int hashCode() {
        return Double.hashCode(value);
    }
}
