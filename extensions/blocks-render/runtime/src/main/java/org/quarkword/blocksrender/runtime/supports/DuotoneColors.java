package org.quarkword.blocksrender.runtime.supports;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;

/**
 * The colour parser of WordPress's duotone filters: a colour string becomes its red, green and blue channels
 * (0 to 255) and its alpha (0 to 1), tried as hex, then {@code rgb()}, then {@code hsl()}. Anything else, named
 * colours included, is not a colour.
 *
 * <ul>
 *   <li>Hex: {@code #} and 3, 4, 6 or 8 hex digits (any case); the short forms double each digit; an alpha byte is
 *       divided by 255 and rounded to two places.
 *   <li>{@code rgb(}/{@code rgba(}: three channels and an optional alpha, separated by commas, or by white space with
 *       an optional {@code / alpha}. The channels are all percentages or all plain numbers (a percentage is
 *       multiplied by 2.55); an alpha percentage is divided by 100; channels are clamped to 0..255, alpha to 0..1.
 *   <li>{@code hsl(}/{@code hsla(}: a hue in {@code deg} (the default), {@code rad}, {@code grad} or {@code turn}
 *       (the unit is matched in any case but only the lower-case names convert, so {@code 7Turn} is 7 degrees), a
 *       saturation and lightness in percent (clamped to 0..100) and the alpha as for rgb. The hue is cut to an
 *       integer as PHP casts a float (modulo 2<sup>64</sup> beyond the 64-bit range) and reduced modulo 360; a hue not
 *       above 0 gets 360 added. The colour goes through HSV, and the channels are not rounded.
 * </ul>
 *
 * <p>Numbers are an optional sign, digits, an optional point and at least one digit ({@code .5} and {@code +5} are
 * numbers; {@code 5.} and {@code 1e2} are not). White space is the ASCII space, tab, line feed, vertical tab, form
 * feed and carriage return; one line feed may end the string.
 */
public final class DuotoneColors {

    private DuotoneColors() {}

    /** The colour {@code text} names: {@code {r, g, b, a}}, or empty when it is not a colour. */
    public static Optional<double[]> parse(String text) {
        Objects.requireNonNull(text, "text");
        String body = text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
        double[] found = hex(body);
        if (found == null) {
            found = rgb(body);
        }
        if (found == null) {
            found = hsl(body);
        }
        return Optional.ofNullable(found);
    }

    private static double[] hex(String text) {
        int length = text.length() - 1;
        if (length < 3 || length > 8 || text.charAt(0) != '#') {
            return null;
        }
        for (int i = 1; i < text.length(); i++) {
            if (Character.digit(text.charAt(i), 16) < 0 || text.charAt(i) > 'f') {
                return null;
            }
        }
        String digits = text.substring(1);
        if (length == 3 || length == 4) {
            StringBuilder doubled = new StringBuilder(length * 2);
            for (int i = 0; i < length; i++) {
                doubled.append(digits.charAt(i)).append(digits.charAt(i));
            }
            digits = doubled.toString();
        } else if (length != 6 && length != 8) {
            return null;
        }
        double alpha = digits.length() == 8 ? round2(Integer.parseInt(digits.substring(6, 8), 16) / 255.0) : 1;
        return new double[] {
            Integer.parseInt(digits.substring(0, 2), 16),
            Integer.parseInt(digits.substring(2, 4), 16),
            Integer.parseInt(digits.substring(4, 6), 16),
            alpha
        };
    }

    private static double[] rgb(String text) {
        Scanner in = Scanner.open(text, "rgb");
        if (in == null) {
            return null;
        }
        Scanner.Parts parts = in.parts(false);
        if (parts == null) {
            return null;
        }
        boolean percent = parts.percent[0];
        if (parts.percent[1] != percent || parts.percent[2] != percent) {
            return null;
        }
        double[] out = new double[4];
        for (int i = 0; i < 3; i++) {
            out[i] = clamp(percent ? parts.values[i] * 2.55 : parts.values[i], 255);
        }
        out[3] = parts.alpha(1);
        return out;
    }

    private static double[] hsl(String text) {
        Scanner in = Scanner.open(text, "hsl");
        if (in == null) {
            return null;
        }
        Scanner.Parts parts = in.parts(true);
        if (parts == null || !parts.percent[1] || !parts.percent[2]) {
            return null;
        }
        double factor = switch (parts.unit) {
            case "grad" -> 360.0 / 400;
            case "turn" -> 360;
            case "rad" -> 360 / (Math.PI * 2);
            default -> 1;
        };
        double raw = parts.values[0] * factor;
        long hue = raw > 0 ? phpInt(raw) % 360 : phpInt(raw) % 360 + 360;
        double s = clamp(parts.values[1], 100);
        double l = clamp(parts.values[2], 100);
        double a = parts.alpha(1);

        // hsl to hsv
        s = s * ((l < 50 ? l : 100 - l) / 100);
        double hsvS = s > 0 ? ((2 * s) / (l + s)) * 100 : 0;
        double hsvV = l + s;

        // hsv to rgb
        double h = ((double) hue / 360) * 6;
        double sat = hsvS / 100;
        double v = hsvV / 100;
        double floor = Math.floor(h);
        double b = v * (1 - sat);
        double c = v * (1 - (h - floor) * sat);
        double d = v * (1 - (1 - h + floor) * sat);
        int module = (int) (((phpInt(floor) % 6) + 6) % 6);
        double[] r = {v, c, b, b, d, v};
        double[] g = {d, v, v, c, b, b};
        double[] bl = {b, b, d, v, v, c};
        return new double[] {r[module] * 255, g[module] * 255, bl[module] * 255, a};
    }

    /** {@code min(max(value, 0), max)}, a value not above 0 (negative zero included) giving 0. */
    private static double clamp(double value, double max) {
        if (!(value > 0)) {
            return 0;
        }
        return value > max ? max : value;
    }

    /**
     * PHP's {@code (int)} of a float: truncation, modulo 2<sup>64</sup> outside the 64-bit range, 0 for NaN and INF.
     */
    static long phpInt(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        if (value >= -9.2e18 && value <= 9.2e18) {
            return (long) value;
        }
        return new BigDecimal(value).toBigInteger().longValue();
    }

    /** PHP's {@code round($value, 2)}: half away from zero on the shortest decimal form. */
    private static double round2(double value) {
        return new BigDecimal(Double.toString(value))
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /** A hand scanner for the two functional notations; no regular expressions. */
    private static final class Scanner {

        private final String text;
        private int at;

        private Scanner(String text, int at) {
            this.text = text;
            this.at = at;
        }

        /** After {@code name(} or {@code namea(} (any case) at the start, or null. */
        static Scanner open(String text, String name) {
            if (!text.regionMatches(true, 0, name, 0, name.length())) {
                return null;
            }
            int at = name.length();
            if (at < text.length() && (text.charAt(at) == 'a' || text.charAt(at) == 'A')) {
                at++;
            }
            if (at >= text.length() || text.charAt(at) != '(') {
                return null;
            }
            return new Scanner(text, at + 1);
        }

        static final class Parts {
            final double[] values = new double[3];
            final boolean[] percent = new boolean[3];
            String unit = "deg";
            boolean hasAlpha;
            double alphaValue;
            boolean alphaPercent;

            double alpha(double absent) {
                if (!hasAlpha) {
                    return absent;
                }
                return clamp(alphaPercent ? alphaValue / 100 : alphaValue, 1);
            }
        }

        /**
         * The three values and the optional alpha up to the closing parenthesis at the end of the text: the comma
         * form, else the space form. {@code hue} reads a unit after the first value instead of a percent sign.
         */
        Parts parts(boolean hue) {
            Parts comma = parse(hue, true);
            return comma != null ? comma : parse(hue, false);
        }

        private Parts parse(boolean hue, boolean comma) {
            Scanner s = new Scanner(text, at);
            Parts parts = new Parts();
            s.spaces();
            for (int i = 0; i < 3; i++) {
                if (i > 0) {
                    if (comma) {
                        s.spaces();
                        if (!s.accept(',')) {
                            return null;
                        }
                        s.spaces();
                    } else if (s.spaces() == 0) {
                        return null;
                    }
                }
                Double value = s.number();
                if (value == null) {
                    return null;
                }
                parts.values[i] = value;
                if (hue && i == 0) {
                    parts.unit = s.unit();
                } else {
                    parts.percent[i] = s.accept('%');
                }
            }
            s.spaces();
            if (s.accept(comma ? ',' : '/')) {
                s.spaces();
                Double alpha = s.number();
                if (alpha == null) {
                    return null;
                }
                parts.hasAlpha = true;
                parts.alphaValue = alpha;
                parts.alphaPercent = s.accept('%');
                s.spaces();
            }
            if (!s.accept(')') || s.at != text.length()) {
                return null;
            }
            return parts;
        }

        private int spaces() {
            int start = at;
            while (at < text.length() && space(text.charAt(at))) {
                at++;
            }
            return at - start;
        }

        private boolean accept(char c) {
            if (at < text.length() && text.charAt(at) == c) {
                at++;
                return true;
            }
            return false;
        }

        /** {@code [+-]?\d*\.?\d+}, as PHP's float conversion reads it; null when there is none. */
        private Double number() {
            int start = at;
            int i = at;
            if (i < text.length() && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
                i++;
            }
            int intDigits = digits(i);
            i += intDigits;
            if (i < text.length() && text.charAt(i) == '.') {
                int fraction = digits(i + 1);
                if (fraction == 0) {
                    if (intDigits == 0) {
                        return null;
                    }
                    // "5." : the point is not part of the number, and nothing may follow a number but its suffix
                } else {
                    i += 1 + fraction;
                }
            } else if (intDigits == 0) {
                return null;
            }
            at = i;
            return Double.parseDouble(text.substring(start, i));
        }

        private int digits(int from) {
            int i = from;
            while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
                i++;
            }
            return i - from;
        }

        /**
         * The hue unit: {@code deg}, {@code rad}, {@code grad} or {@code turn} in any case, as written; "" when none.
         */
        private String unit() {
            for (String unit : new String[] {"grad", "turn", "deg", "rad"}) {
                if (text.regionMatches(true, at, unit, 0, unit.length())) {
                    String written = text.substring(at, at + unit.length());
                    at += unit.length();
                    return written;
                }
            }
            return "";
        }

        private static boolean space(char c) {
            return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
        }
    }
}
