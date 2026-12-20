package org.quarkword.core.runtime;

import com.fasterxml.jackson.databind.node.TextNode;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/**
 * PHP 8's {@code sprintf} over text arguments: {@code %[argnum$][flags][width][.precision]specifier} with the flags
 * {@code -}, {@code +}, space, {@code 0} and {@code 'c}, and the conversions {@code b c d e E f F g G h H o s u x X}
 * and {@code %%}. Empty where PHP throws: an argument past the last (a {@code %} after modifiers takes one too),
 * argument number 0, an unknown conversion, a {@code %} at the end, a padding character that is not ASCII (PHP takes
 * one byte), a width or precision taken from an argument (a text, never the integer PHP needs), and a width or
 * precision of 2,147,483,647 or more; also for an output longer than {@value #MAX_OUTPUT} characters, which would
 * only fill memory.
 */
final class PhpSprintf {

    /** The longest output written, counted over the whole call; PHP would write more, at the cost of memory. */
    static final int MAX_OUTPUT = 1 << 20;

    /** PHP's largest float precision; a larger one is cut to it (with a notice). */
    private static final int MAX_FLOAT_PRECISION = 53;

    private static final int DEFAULT_FLOAT_PRECISION = 6;

    private PhpSprintf() {}

    /** {@code sprintf(format, ...args)}; empty where PHP throws. */
    static Optional<String> format(String format, List<String> args) {
        StringBuilder out = new StringBuilder(format.length() + 64);
        int n = format.length();
        int next = 0;
        int i = 0;
        while (i < n) {
            char c = format.charAt(i);
            if (c != '%') {
                out.append(c);
                i++;
                continue;
            }
            if (i + 1 < n && format.charAt(i + 1) == '%') {
                out.append('%');
                i += 2;
                continue;
            }
            i++;
            Spec spec = new Spec();
            if (i < n && format.charAt(i) < 0x80 && !Character.isLetter(format.charAt(i))) {
                int t = i;
                while (t < n && isDigit(format.charAt(t))) {
                    t++;
                }
                if (t < n && format.charAt(t) == '$') {
                    long number = number(format, i, t);
                    if (number <= 0) {
                        return Optional.empty();
                    }
                    spec.argnum = (int) number - 1;
                    i = t + 1;
                }
                i = flags(format, i, spec);
                if (i < 0) {
                    return Optional.empty();
                }
                if (i < n && format.charAt(i) == '*') {
                    return Optional.empty();
                }
                int end = digitsEnd(format, i);
                if (end > i) {
                    long width = number(format, i, end);
                    if (width < 0 || width > MAX_OUTPUT) {
                        return Optional.empty();
                    }
                    spec.width = (int) width;
                    i = end;
                }
                if (i < n && format.charAt(i) == '.') {
                    i++;
                    spec.adjustPrecision = true;
                    if (i < n && format.charAt(i) == '*') {
                        return Optional.empty();
                    }
                    end = digitsEnd(format, i);
                    if (end > i) {
                        long precision = number(format, i, end);
                        if (precision < 0) {
                            return Optional.empty();
                        }
                        spec.precision = (int) precision;
                        spec.cutText = true;
                        i = end;
                    }
                }
            }
            if (i < n && format.charAt(i) == 'l') {
                i++;
            }
            if (i >= n) {
                return Optional.empty();
            }
            char conversion = format.charAt(i++);
            // PHP 8 takes the argument before it reads the conversion, so a % after modifiers uses one up
            int argnum = spec.argnum >= 0 ? spec.argnum : next++;
            if (argnum >= args.size()) {
                return Optional.empty();
            }
            if (conversion == '%') {
                out.append('%');
                continue;
            }
            String arg = args.get(argnum) == null ? "" : args.get(argnum);
            if (out.length() + Math.max(spec.width, arg.length() + 128) > MAX_OUTPUT) {
                return Optional.empty();
            }
            if (!append(out, conversion, arg, spec)) {
                return Optional.empty();
            }
        }
        return out.length() > MAX_OUTPUT ? Optional.empty() : Optional.of(out.toString());
    }

    /** One conversion; false for a conversion PHP does not know. */
    private static boolean append(StringBuilder out, char conversion, String arg, Spec spec) {
        switch (conversion) {
            case 's' ->
                appendString(out, arg, spec.width, spec.precision, spec.padding, spec.left, false, spec.cutText, false);
            case 'd' -> appendInteger(out, PhpValues.toLong(TextNode.valueOf(arg)), spec);
            case 'u' -> appendUnsigned(out, Long.toUnsignedString(PhpValues.toLong(TextNode.valueOf(arg))), spec, true);
            case 'o' ->
                appendUnsigned(out, Long.toUnsignedString(PhpValues.toLong(TextNode.valueOf(arg)), 8), spec, false);
            case 'x' ->
                appendUnsigned(out, Long.toUnsignedString(PhpValues.toLong(TextNode.valueOf(arg)), 16), spec, false);
            case 'X' ->
                appendUnsigned(
                        out,
                        Long.toUnsignedString(PhpValues.toLong(TextNode.valueOf(arg)), 16)
                                .toUpperCase(java.util.Locale.ROOT),
                        spec,
                        false);
            case 'b' ->
                appendUnsigned(out, Long.toUnsignedString(PhpValues.toLong(TextNode.valueOf(arg)), 2), spec, false);
            case 'c' -> out.append((char) (PhpValues.toLong(TextNode.valueOf(arg)) & 0xFF));
            case 'e', 'E', 'f', 'F', 'g', 'G', 'h', 'H' -> appendFloat(out, conversion, floatOf(arg), spec);
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * The flags after the argument number; the index after them, or -1 for a quote at the end or before a character
     * that is not ASCII.
     */
    private static int flags(String format, int start, Spec spec) {
        int i = start;
        while (i < format.length()) {
            char f = format.charAt(i);
            if (f == ' ' || f == '0') {
                spec.padding = f;
            } else if (f == '-') {
                spec.left = true;
            } else if (f == '+') {
                spec.sign = true;
            } else if (f == '\'') {
                if (i + 1 >= format.length() || format.charAt(i + 1) >= 0x80) {
                    return -1;
                }
                i++;
                spec.padding = format.charAt(i);
            } else {
                break;
            }
            i++;
        }
        return i;
    }

    private static void appendInteger(StringBuilder out, long value, Spec spec) {
        boolean negative = value < 0;
        String magnitude = negative ? Long.toString(value).substring(1) : Long.toString(value);
        String text = (negative ? "-" : spec.sign ? "+" : "") + magnitude;
        char padding = spec.left && spec.padding == '0' ? ' ' : spec.padding;
        appendString(out, text, spec.width, 0, padding, spec.left, negative, false, spec.sign);
    }

    /**
     * An unsigned number: {@code u} as {@code d} pads; for {@code b}, {@code o}, {@code x} and {@code X} an explicit
     * precision leaves no digits, as PHP passes a precision of 0 for them.
     */
    private static void appendUnsigned(StringBuilder out, String digits, Spec spec, boolean decimal) {
        char padding = decimal && spec.left && spec.padding == '0' ? ' ' : spec.padding;
        appendString(out, digits, spec.width, 0, padding, spec.left, false, !decimal && spec.cutText, false);
    }

    private static void appendFloat(StringBuilder out, char conversion, double value, Spec spec) {
        char padding = spec.left && spec.padding == '0' ? ' ' : spec.padding;
        if (!Double.isFinite(value)) {
            String text = Double.isNaN(value) ? "NaN" : value < 0 ? "-Inf" : "Inf";
            appendString(out, text, spec.width, 0, padding, spec.left, value < 0, false, false);
            return;
        }
        int precision = spec.adjustPrecision ? spec.precision : DEFAULT_FLOAT_PRECISION;
        precision = Math.min(precision, MAX_FLOAT_PRECISION);
        boolean negative = value < 0;
        double magnitude = Math.abs(value);
        String body = switch (conversion) {
            case 'e', 'E' -> exponential(magnitude, precision, conversion);
            case 'f', 'F' ->
                new BigDecimal(magnitude)
                        .setScale(precision, RoundingMode.HALF_EVEN)
                        .toPlainString();
            default -> general(magnitude, precision == 0 ? 1 : precision, conversion == 'G' || conversion == 'H');
        };
        String text = (negative ? "-" : spec.sign ? "+" : "") + body;
        appendString(out, text, spec.width, 0, padding, spec.left, negative, false, spec.sign);
    }

    /** {@code d.ddddde+X}: {@code precision} digits after the point, the exponent with its sign and no padding. */
    private static String exponential(double magnitude, int precision, char conversion) {
        String mantissa;
        int exponent;
        if (magnitude == 0) {
            mantissa = "0" + (precision > 0 ? "." + "0".repeat(precision) : "");
            exponent = 0;
        } else {
            BigDecimal rounded =
                    new BigDecimal(magnitude).round(new MathContext(precision + 1, RoundingMode.HALF_EVEN));
            exponent = rounded.precision() - rounded.scale() - 1;
            String digits = rounded.unscaledValue().toString();
            digits = (digits + "0".repeat(precision + 1)).substring(0, precision + 1);
            mantissa = precision > 0 ? digits.charAt(0) + "." + digits.substring(1) : digits;
        }
        return mantissa + (conversion == 'E' ? 'E' : 'e') + (exponent < 0 ? "-" : "+") + Math.abs(exponent);
    }

    /**
     * PHP's {@code %g}: at most {@code precision} significant digits without trailing zeros; scientific
     * ({@code 1.0e+25}) when the decimal exponent is below -4 or at least the precision.
     */
    private static String general(double magnitude, int precision, boolean upper) {
        if (magnitude == 0) {
            return "0";
        }
        BigDecimal rounded = new BigDecimal(magnitude)
                .round(new MathContext(precision, RoundingMode.HALF_EVEN))
                .stripTrailingZeros();
        String digits = rounded.unscaledValue().toString();
        // the value is 0.digits times ten to the power point
        int point = rounded.precision() - rounded.scale();
        StringBuilder text = new StringBuilder();
        if (point < 0 ? point < -3 : point > precision) {
            int exponent = point - 1;
            text.append(digits.charAt(0)).append('.');
            text.append(digits.length() == 1 ? "0" : digits.substring(1));
            text.append(upper ? 'E' : 'e').append(exponent < 0 ? '-' : '+').append(Math.abs(exponent));
        } else if (point <= 0) {
            text.append("0.").append("0".repeat(-point)).append(digits);
        } else {
            for (int k = 0; k < point; k++) {
                text.append(k < digits.length() ? digits.charAt(k) : '0');
            }
            if (digits.length() > point) {
                text.append('.').append(digits, point, digits.length());
            }
        }
        return text.toString();
    }

    /**
     * PHP's padding: {@code add} cut to {@code maxWidth} when {@code cut}, padded to {@code minWidth} on the left (the
     * sign first when the padding is {@code 0}) or, when {@code left}, on the right.
     */
    private static void appendString(
            StringBuilder out,
            String add,
            int minWidth,
            int maxWidth,
            char padding,
            boolean left,
            boolean negative,
            boolean cut,
            boolean sign) {
        int copy = cut ? Math.min(maxWidth, add.length()) : add.length();
        int pad = minWidth < copy ? 0 : minWidth - copy;
        int start = 0;
        if (!left) {
            if ((negative || sign) && padding == '0' && copy > 0) {
                out.append(add.charAt(0));
                start = 1;
                copy--;
            }
            out.repeat(padding, pad);
        }
        out.append(add, start, start + copy);
        if (left) {
            out.repeat(padding, pad);
        }
    }

    /** A text's float value as PHP's {@code (float)} reads it: its leading number, else 0. */
    private static double floatOf(String text) {
        return PhpValues.leadingFloat(text).orElse(0);
    }

    /** The decimal number in {@code [start, end)}; -1 at 2,147,483,647 or more, as PHP refuses it. */
    private static long number(String text, int start, int end) {
        long value = 0;
        for (int i = start; i < end; i++) {
            value = value * 10 + (text.charAt(i) - '0');
            if (value >= Integer.MAX_VALUE) {
                return -1;
            }
        }
        return value;
    }

    private static int digitsEnd(String text, int start) {
        int i = start;
        while (i < text.length() && isDigit(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** One conversion's argument number (-1 for the next one), flags, width and precision. */
    private static final class Spec {
        int argnum = -1;
        char padding = ' ';
        boolean left;
        boolean sign;
        int width;
        int precision;
        boolean adjustPrecision;
        boolean cutText;
    }
}
