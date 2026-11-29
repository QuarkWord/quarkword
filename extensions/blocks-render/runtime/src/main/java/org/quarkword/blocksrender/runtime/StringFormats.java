package org.quarkword.blocksrender.runtime;

/**
 * The string formats WordPress's REST validator checks on a block attribute: {@code hex-color}, {@code date-time},
 * {@code uuid}, {@code ip} and {@code email}. {@code uri}, {@code text-field}, {@code textarea-field} and unknown
 * formats accept every string, as the validator does.
 */
final class StringFormats {

    private StringFormats() {}

    static boolean accepts(String format, String text) {
        return switch (format) {
            case "hex-color" -> hexColor(text);
            case "date-time" -> dateTime(text);
            case "uuid" -> uuid(text);
            case "ip" -> ipv4(text) || ipv6(text);
            case "email" -> email(text);
            default -> true;
        };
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
     * {@code YYYY-MM-DD}, {@code T} or a space, {@code hh:mm:ss}, an optional fraction, then nothing, {@code Z} or
     * {@code ±hh:mm}; the date and time must exist.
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
        if (separator != 'T' && separator != ' ') {
            return false;
        }
        if (!digits(text, 11, 13)
                || text.charAt(13) != ':'
                || !digits(text, 14, 16)
                || text.charAt(16) != ':'
                || !digits(text, 17, 19)) {
            return false;
        }
        int year = number(text, 0, 4);
        int month = number(text, 5, 7);
        int day = number(text, 8, 10);
        int hour = number(text, 11, 13);
        int minute = number(text, 14, 16);
        int second = number(text, 17, 19);
        if (month < 1
                || month > 12
                || day < 1
                || day > daysIn(year, month)
                || hour > 23
                || minute > 59
                || second > 59) {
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
        if ((text.charAt(i) == '+' || text.charAt(i) == '-') && i + 6 == text.length()) {
            return digits(text, i + 1, i + 3)
                    && text.charAt(i + 3) == ':'
                    && digits(text, i + 4, i + 6)
                    && number(text, i + 1, i + 3) <= 23
                    && number(text, i + 4, i + 6) <= 59;
        }
        return false;
    }

    private static int daysIn(int year, int month) {
        return switch (month) {
            case 2 -> (year % 4 == 0 && year % 100 != 0) || year % 400 == 0 ? 29 : 28;
            case 4, 6, 9, 11 -> 30;
            default -> 31;
        };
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

    /** Hex groups of one to four digits, eight of them or fewer with one {@code ::}, an IPv4 tail allowed. */
    static boolean ipv6(String text) {
        if (text.isEmpty()) {
            return false;
        }
        int groups = 0;
        boolean compressed = false;
        int i = 0;
        if (text.startsWith("::")) {
            compressed = true;
            i = 2;
            if (i == text.length()) {
                return true;
            }
        } else if (text.charAt(0) == ':') {
            return false;
        }
        while (i < text.length()) {
            int start = i;
            while (i < text.length() && isHex(text.charAt(i))) {
                i++;
            }
            int length = i - start;
            if (i < text.length() && text.charAt(i) == '.') {
                // an IPv4 tail counts as two groups
                if (!ipv4(text.substring(start))) {
                    return false;
                }
                groups += 2;
                i = text.length();
                break;
            }
            if (length < 1 || length > 4) {
                return false;
            }
            groups++;
            if (i == text.length()) {
                break;
            }
            if (text.charAt(i) != ':') {
                return false;
            }
            i++;
            if (i < text.length() && text.charAt(i) == ':') {
                if (compressed) {
                    return false;
                }
                compressed = true;
                i++;
                if (i == text.length()) {
                    break;
                }
            } else if (i == text.length()) {
                return false;
            }
        }
        return compressed ? groups <= 7 : groups == 8;
    }

    /**
     * WordPress's {@code is_email}: at least six characters, one {@code @} after the first character, a local part of
     * letters, digits and {@code !#$%&'*+/=?^_`{|}~.-}, a domain of at least two labels of letters, digits and
     * hyphens, no label starting or ending with a hyphen, no empty label.
     */
    static boolean email(String text) {
        if (text.length() < 6) {
            return false;
        }
        int at = text.indexOf('@', 1);
        if (at < 0 || text.indexOf('@', at + 1) >= 0) {
            return false;
        }
        String local = text.substring(0, at);
        String domain = text.substring(at + 1);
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
