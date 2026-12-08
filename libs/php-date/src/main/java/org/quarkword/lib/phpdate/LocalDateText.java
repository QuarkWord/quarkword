package org.quarkword.lib.phpdate;

/**
 * Reads a MySQL {@code DATETIME} text in a zone as PHP's {@code date_create($text, $zone)} reads it, for the one shape
 * WordPress stores: {@code [sign]YYYY-M-D[( |T)H:I[:S[.fraction]]]} with white space around. Months 0 to 12, days 0 to
 * 31, hours 0 to 24, minutes 0 to 59 and seconds 0 to 60 are accepted and overflow as PHP lets them (month 0 is
 * December of the year before, February 30 is March 2, hour 24 is midnight of the next day). Anything else is not
 * read (PHP's parser reads many more forms; see the README).
 */
final class LocalDateText {

    private static final int MAX_FRACTION = 9;

    private final String text;
    private int pos;

    private LocalDateText(String text) {
        this.text = text;
    }

    /** A read local date-time: seconds as if the local time were UTC, and the fraction in nanoseconds. */
    record Local(long seconds, int nanos) {}

    static Local parse(String text) {
        return new LocalDateText(text).read();
    }

    /** The local date-time with PHP's overflow applied, or null. */
    private Local read() {
        skipSpace();
        boolean negative = false;
        if (pos < text.length() && (text.charAt(pos) == '-' || text.charAt(pos) == '+')) {
            negative = text.charAt(pos) == '-';
            pos++;
        }
        int year = digits(4, 4);
        if (year < 0 || !expect('-')) {
            return null;
        }
        int month = digits(1, 2);
        if (month < 0 || month > 12 || !expect('-')) {
            return null;
        }
        int day = digits(1, 2);
        if (day < 0 || day > 31) {
            return null;
        }
        int hour = 0;
        int minute = 0;
        int second = 0;
        int nanos = 0;
        int beforeTime = pos;
        boolean spaced = skipSpace();
        boolean timed = false;
        if (pos < text.length() && text.charAt(pos) == 'T') {
            pos++;
            timed = true;
        } else if (spaced && pos < text.length()) {
            timed = true;
        } else {
            pos = beforeTime;
        }
        if (timed) {
            hour = digits(1, 2);
            if (hour < 0 || hour > 24 || !expect(':')) {
                return null;
            }
            minute = digits(1, 2);
            if (minute < 0 || minute > 59) {
                return null;
            }
            if (pos < text.length() && text.charAt(pos) == ':') {
                pos++;
                second = digits(1, 2);
                if (second < 0 || second > 60) {
                    return null;
                }
                if (pos < text.length() && text.charAt(pos) == '.') {
                    pos++;
                    nanos = fraction();
                }
            }
        }
        skipSpace();
        if (pos != text.length()) {
            return null;
        }
        int signedYear = negative ? -year : year;
        return new Local(PhpMoment.localSeconds(signedYear, month, day, hour, minute, second), nanos);
    }

    /** Between {@code min} and {@code max} ASCII digits as a number, or -1 when there are fewer or more. */
    private int digits(int min, int max) {
        int start = pos;
        int value = 0;
        while (pos < text.length() && PhpNumbers.isDigit(text.charAt(pos))) {
            if (pos - start == max) {
                return -1;
            }
            value = value * 10 + (text.charAt(pos) - '0');
            pos++;
        }
        return pos - start < min ? -1 : value;
    }

    /** Fraction digits as nanoseconds; PHP keeps microseconds, so digits past the sixth are dropped. */
    private int fraction() {
        int nanos = 0;
        int count = 0;
        while (pos < text.length() && PhpNumbers.isDigit(text.charAt(pos))) {
            if (count < 6) {
                nanos = nanos * 10 + (text.charAt(pos) - '0');
                count++;
            }
            pos++;
        }
        for (int i = count; i < MAX_FRACTION; i++) {
            nanos *= 10;
        }
        return nanos;
    }

    private boolean expect(char c) {
        if (pos < text.length() && text.charAt(pos) == c) {
            pos++;
            return true;
        }
        return false;
    }

    /** Skips spaces, tabs and line ends; true when there were some. */
    private boolean skipSpace() {
        int start = pos;
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                break;
            }
            pos++;
        }
        return pos > start;
    }
}
