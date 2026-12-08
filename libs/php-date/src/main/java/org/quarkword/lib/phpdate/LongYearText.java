package org.quarkword.lib.phpdate;

/**
 * How PHP's {@code date_create} reads the text {@code gmdate('Y-m-d H:i:s')} writes for a year of five or more digits,
 * which {@code date_i18n} reads back. PHP's parser has no five-digit year here; it reads the digits from the left as a
 * sequence of other forms, always taking the longest that fits:
 *
 * <ul>
 *   <li>eight digits {@code YYYYMMDD} (month 00 to 12, day 00 to 31): a date;
 *   <li>seven digits {@code YYYYDDD} (day of the year 001 to 366): a date, January plus that many days;
 *   <li>six digits {@code HHMMSS} (hour 00 to 24, minute 00 to 59, second 00 to 60): a time;
 *   <li>four digits {@code HHMM} that are a time: a time, or a year when a time is already set;
 *   <li>any other four digits: a year, which a later year replaces.
 * </ul>
 *
 * <p>When four digits or fewer are left, they and the {@code -MM-DD} after them are a date, a year below 100 written
 * with fewer than four digits being 19xx from 70 and 20xx below. When none are left, {@code -MM-DD} is the month and
 * day if no date was read yet; otherwise {@code -MM} is a fixed zone offset of minus MM hours. A second date or a
 * second time (the {@code H:i:s} at the end counts) makes PHP fail. This was worked out from PHP's
 * {@code date_parse} results and is checked against them by the parity tests.
 */
final class LongYearText {

    /** The local seconds read, and the zone offset the text carried (null for the site zone). */
    record Read(long localSeconds, Integer offsetSeconds) {}

    private LongYearText() {}

    /** What PHP reads from {@code year-MM-DD HH:II:SS}, or null where it fails. */
    static Read read(long year, int month, int day, int hour, int minute, int second) {
        String digits = Long.toString(year);
        int n = digits.length();
        int pos = 0;
        long y = 0;
        long m = 0;
        long d = 0;
        boolean haveDate = false;
        boolean haveTime = false;
        long h = 0;
        long i = 0;
        long s = 0;
        Integer offset = null;
        while (true) {
            int left = n - pos;
            if (left == 0) {
                if (haveDate) {
                    offset = -month * 3600;
                } else {
                    m = month;
                    d = day;
                    haveDate = true;
                }
                break;
            }
            if (left <= 4) {
                if (haveDate) {
                    return null;
                }
                y = Long.parseLong(digits.substring(pos));
                if (left < 4 && y < 100) {
                    y += y < 70 ? 2000 : 1900;
                }
                m = month;
                d = day;
                haveDate = true;
                break;
            }
            if (left >= 8 && isDate8(digits, pos)) {
                if (haveDate) {
                    return null;
                }
                y = number(digits, pos, 4);
                m = number(digits, pos + 4, 2);
                d = number(digits, pos + 6, 2);
                haveDate = true;
                pos += 8;
            } else if (left >= 7 && isDayOfYear(digits, pos + 4)) {
                if (haveDate) {
                    return null;
                }
                y = number(digits, pos, 4);
                m = 1;
                d = number(digits, pos + 4, 3);
                haveDate = true;
                pos += 7;
            } else if (left >= 6 && isTime4(digits, pos) && isSecond(digits, pos + 4)) {
                if (haveTime) {
                    return null;
                }
                h = number(digits, pos, 2);
                i = number(digits, pos + 2, 2);
                s = number(digits, pos + 4, 2);
                haveTime = true;
                pos += 6;
            } else if (isTime4(digits, pos)) {
                if (haveTime) {
                    y = number(digits, pos, 4);
                } else {
                    h = number(digits, pos, 2);
                    i = number(digits, pos + 2, 2);
                    s = 0;
                    haveTime = true;
                }
                pos += 4;
            } else {
                y = number(digits, pos, 4);
                pos += 4;
            }
        }
        if (haveTime) {
            return null; // the H:i:s at the end is a second time
        }
        return new Read(PhpMoment.localSeconds(y, m, d, hour, minute, second), offset);
    }

    private static long number(String digits, int from, int length) {
        return Long.parseLong(digits.substring(from, from + length));
    }

    /** {@code HHMM} with an hour 00 to 24 and a minute 00 to 59. */
    private static boolean isTime4(String digits, int pos) {
        char h1 = digits.charAt(pos);
        char h2 = digits.charAt(pos + 1);
        boolean hour = h1 == '0' || h1 == '1' || (h1 == '2' && h2 <= '4');
        return hour && digits.charAt(pos + 2) <= '5';
    }

    /** A second 00 to 60. */
    private static boolean isSecond(String digits, int pos) {
        char s1 = digits.charAt(pos);
        return s1 <= '5' || (s1 == '6' && digits.charAt(pos + 1) == '0');
    }

    /** {@code YYYYMMDD} with a month 00 to 12 and a day 00 to 31. */
    private static boolean isDate8(String digits, int pos) {
        char m1 = digits.charAt(pos + 4);
        char m2 = digits.charAt(pos + 5);
        char d1 = digits.charAt(pos + 6);
        char d2 = digits.charAt(pos + 7);
        boolean month = m1 == '0' || (m1 == '1' && m2 <= '2');
        boolean day = d1 <= '2' || (d1 == '3' && d2 <= '1');
        return month && day;
    }

    /** A day of the year 001 to 366. */
    private static boolean isDayOfYear(String digits, int pos) {
        int value = (int) number(digits, pos, 3);
        return value >= 1 && value <= 366;
    }
}
