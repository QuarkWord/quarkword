package org.quarkword.lib.wprestschema;

/**
 * The string formats WordPress's REST validator checks: {@code hex-color}, {@code date-time},
 * {@code uuid}, {@code ip} and {@code email}. {@code uri}, {@code text-field}, {@code textarea-field} and unknown
 * formats accept every string, as the validator does. WordPress checks the first four and an email's local part with
 * regular expressions ending in {@code $}, which also matches before one final line feed, so a hex colour, a UUID, an
 * IPv4 address, a date-time and an email local part may end in one {@code \n} ({@link #withoutFinalNewline}); an IPv6
 * address and an email domain may not.
 */
final class StringFormats {

    private StringFormats() {}

    static boolean accepts(String format, String text) {
        return switch (format) {
            case "hex-color" -> hexColor(withoutFinalNewline(text));
            case "date-time" -> dateTime(withoutFinalNewline(text));
            case "uuid" -> uuid(withoutFinalNewline(text));
            case "ip" -> ipv4(withoutFinalNewline(text)) || ipv6(text);
            case "email" -> email(text);
            default -> true;
        };
    }

    /** Whether {@code format} is one of the five the validator checks. */
    static boolean isChecked(String format) {
        return switch (format) {
            case "hex-color", "date-time", "uuid", "ip", "email" -> true;
            default -> false;
        };
    }

    /** The text without one final {@code \n}, which a {@code $} anchor matches before. */
    static String withoutFinalNewline(String text) {
        int n = text.length();
        return n > 0 && text.charAt(n - 1) == '\n' ? text.substring(0, n - 1) : text;
    }

    /** {@code #} and three or six hex digits. */
    static boolean hexColor(String text) {
        if (text.length() != 4 && text.length() != 7) {
            return false;
        }
        if (text.charAt(0) != '#') {
            return false;
        }
        return hex(text, 1, text.length());
    }

    /**
     * WordPress's {@code rest_parse_date}: {@code YYYY-MM-DD}, {@code T}, {@code t} or a space, {@code hh:mm:ss}, an
     * optional fraction, then nothing, {@code Z}, {@code ±hh} or {@code ±hh:mm}; then what PHP's {@code strtotime}
     * takes: a month up to 12 and a day up to 31 (0 included; the date rolls over), an hour up to 24, a minute up to
     * 59, a second up to 60, any two-digit offset hour on its own and, with minutes, an offset hour up to 24 and
     * minutes up to 59.
     */
    static boolean dateTime(String text) {
        if (text.length() < 19) {
            return false;
        }
        if (!digits(text, 0, 4)
                || text.charAt(4) != '-'
                || !digits(text, 5, 7)
                || text.charAt(7) != '-'
                || !digits(text, 8, 10)) {
            return false;
        }
        char separator = text.charAt(10);
        if (separator != 'T' && separator != 't' && separator != ' ') {
            return false;
        }
        if (!digits(text, 11, 13)
                || text.charAt(13) != ':'
                || !digits(text, 14, 16)
                || text.charAt(16) != ':'
                || !digits(text, 17, 19)) {
            return false;
        }
        int month = number(text, 5, 7);
        int day = number(text, 8, 10);
        int hour = number(text, 11, 13);
        int minute = number(text, 14, 16);
        int second = number(text, 17, 19);
        if (month > 12 || day > 31 || hour > 24 || minute > 59 || second > 60) {
            return false;
        }
        int i = 19;
        if (i < text.length() && text.charAt(i) == '.') {
            int start = ++i;
            while (i < text.length() && PhpNumeric.isDigit(text.charAt(i))) {
                i++;
            }
            if (i == start) {
                return false;
            }
        }
        if (i == text.length()) {
            return true;
        }
        if (text.charAt(i) == 'Z') {
            return i + 1 == text.length();
        }
        if (text.charAt(i) != '+' && text.charAt(i) != '-') {
            return false;
        }
        if (i + 3 == text.length()) {
            return digits(text, i + 1, i + 3);
        }
        if (i + 6 == text.length()) {
            return digits(text, i + 1, i + 3)
                    && text.charAt(i + 3) == ':'
                    && digits(text, i + 4, i + 6)
                    && number(text, i + 1, i + 3) <= 24
                    && number(text, i + 4, i + 6) <= 59;
        }
        return false;
    }

    /** Lower-case hex in the groups 8-4-4-4-12. */
    static boolean uuid(String text) {
        if (text.length() != 36) {
            return false;
        }
        int[] dashes = {8, 13, 18, 23};
        int group = 0;
        for (int i = 0; i < 36; i++) {
            char c = text.charAt(i);
            if (group < 4 && i == dashes[group]) {
                if (c != '-') {
                    return false;
                }
                group++;
            } else if (!(PhpNumeric.isDigit(c) || (c >= 'a' && c <= 'f'))) {
                return false;
            }
        }
        return true;
    }

    /** Four decimal groups of one to three digits, each at most 255. */
    static boolean ipv4(String text) {
        int groups = 0;
        int i = 0;
        while (i <= text.length()) {
            int start = i;
            while (i < text.length() && PhpNumeric.isDigit(text.charAt(i))) {
                i++;
            }
            int length = i - start;
            if (length < 1 || length > 3 || number(text, start, i) > 255) {
                return false;
            }
            groups++;
            if (i == text.length()) {
                break;
            }
            if (text.charAt(i) != '.') {
                return false;
            }
            i++;
        }
        return groups == 4;
    }

    /**
     * An IPv6 address as WordPress's HTTP library checks it: a single {@code ::} is first expanded to the zero groups
     * that make eight (an expansion that would need a negative count makes the address invalid); then eight groups of
     * one to four hexadecimal digits, or six groups and a dotted IPv4 tail of canonical decimal octets up to 255.
     */
    static boolean ipv6(String text) {
        String ip = uncompress(text);
        if (ip == null) {
            return false;
        }
        String v6 = ip;
        String v4 = "";
        if (ip.indexOf('.') >= 0) {
            int colon = ip.lastIndexOf(':');
            if (colon < 0) {
                return false;
            }
            v6 = ip.substring(0, colon);
            v4 = ip.substring(colon + 1);
        }
        int groups = count(v6, ':') + 1;
        int octets = count(v4, '.') + 1;
        if (!((groups == 8 && octets == 1) || (groups == 6 && octets == 4))) {
            return false;
        }
        int start = 0;
        for (int i = 0; i <= v6.length(); i++) {
            if (i == v6.length() || v6.charAt(i) == ':') {
                int length = i - start;
                if (length == 0 || length > 4) {
                    return false;
                }
                for (int j = start; j < i; j++) {
                    if (!isHex(v6.charAt(j))) {
                        return false;
                    }
                }
                start = i + 1;
            }
        }
        return octets == 1 || canonicalIpv4(v4);
    }

    /** The address with its one {@code ::} expanded to zero groups; null when the expansion count is negative. */
    private static String uncompress(String ip) {
        int first = ip.indexOf("::");
        if (first < 0 || occurrences(ip, "::") != 1) {
            return ip;
        }
        String left = ip.substring(0, first);
        String right = ip.substring(first + 2);
        int c1 = left.isEmpty() ? -1 : count(left, ':');
        int c2 = right.isEmpty() ? -1 : count(right, ':');
        if (right.indexOf('.') >= 0) {
            c2++;
        }
        String fill;
        if (c1 == -1 && c2 == -1) {
            return "0:0:0:0:0:0:0:0";
        } else if (c1 == -1) {
            fill = repeat("0:", 7 - c2);
        } else if (c2 == -1) {
            fill = repeat(":0", 7 - c1);
        } else {
            String zeros = repeat("0:", 6 - c2 - c1);
            fill = zeros == null ? null : ":" + zeros;
        }
        return fill == null ? null : left + fill + right;
    }

    /** {@code unit} repeated; null for a negative count, which PHP refuses. */
    private static String repeat(String unit, int times) {
        return times < 0 ? null : unit.repeat(times);
    }

    /** Non-overlapping occurrences, counted as PHP's {@code substr_count} does. */
    private static int occurrences(String text, String part) {
        int found = 0;
        int i = text.indexOf(part);
        while (i >= 0) {
            found++;
            i = text.indexOf(part, i + part.length());
        }
        return found;
    }

    private static int count(String text, char c) {
        int found = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == c) {
                found++;
            }
        }
        return found;
    }

    /** Four dot-separated canonical decimal octets ({@code 0} to {@code 255}, no leading zero). */
    private static boolean canonicalIpv4(String text) {
        if (!ipv4(text)) {
            return false;
        }
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i == text.length() || text.charAt(i) == '.') {
                if (i - start > 1 && text.charAt(start) == '0') {
                    return false;
                }
                start = i + 1;
            }
        }
        return true;
    }

    /**
     * WordPress's {@code is_email}: at least six characters, one {@code @} after the first character, a local part of
     * letters, digits and {@code !#$%&'*+/=?^_`{|}~.-} (one final {@code \n} allowed), a domain of at least two labels
     * of letters, digits and hyphens, no label starting or ending with a hyphen, no empty label.
     */
    static boolean email(String text) {
        if (text.length() < 6) {
            return false;
        }
        int at = text.indexOf('@', 1);
        if (at < 0) {
            return false;
        }
        String local = withoutFinalNewline(text.substring(0, at));
        String domain = text.substring(at + 1);
        if (domain.indexOf('@') >= 0) {
            return false;
        }
        for (int i = 0; i < local.length(); i++) {
            char c = local.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || PhpNumeric.isDigit(c)
                    || "!#$%&'*+/=?^_`{|}~.-".indexOf(c) >= 0;
            if (!ok) {
                return false;
            }
        }
        if (domain.isEmpty()
                || domain.contains("..")
                || domain.charAt(0) == '.'
                || domain.charAt(domain.length() - 1) == '.') {
            return false;
        }
        int labels = 0;
        int start = 0;
        for (int i = 0; i <= domain.length(); i++) {
            if (i == domain.length() || domain.charAt(i) == '.') {
                if (!label(domain, start, i)) {
                    return false;
                }
                labels++;
                start = i + 1;
            }
        }
        return labels >= 2;
    }

    private static boolean label(String domain, int start, int end) {
        if (end <= start || domain.charAt(start) == '-' || domain.charAt(end - 1) == '-') {
            return false;
        }
        for (int i = start; i < end; i++) {
            char c = domain.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || PhpNumeric.isDigit(c) || c == '-')) {
                return false;
            }
        }
        return true;
    }

    private static boolean digits(String text, int from, int to) {
        if (to > text.length()) {
            return false;
        }
        for (int i = from; i < to; i++) {
            if (!PhpNumeric.isDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hex(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!isHex(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isHex(char c) {
        return PhpNumeric.isDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static int number(String text, int from, int to) {
        int value = 0;
        for (int i = from; i < to; i++) {
            value = value * 10 + (text.charAt(i) - '0');
        }
        return value;
    }
}
