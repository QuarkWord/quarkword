package org.quarkword.lib.phpdate;

/** WordPress's {@code human_time_diff}, in English. */
public final class HumanTimeDiff {

    private static final long MINUTE = 60;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;
    private static final long WEEK = 7 * DAY;
    private static final long MONTH = 30 * DAY;
    private static final long YEAR = 365 * DAY;

    private HumanTimeDiff() {}

    /**
     * {@code human_time_diff(from, to)}: the distance between two Unix times in the largest unit that fits ("59
     * seconds", "2 minutes", "1 hour", "3 days", "2 weeks", "2 months", "1 year"), rounded half up, with 30-day months
     * and 365-day years, and never less than 1. Both times are explicit: WordPress reads a {@code to} of 0 as the
     * current time, so pass the current time instead. A distance beyond PHP's integers wraps as PHP's cast wraps it.
     */
    public static String between(long fromEpochSecond, long toEpochSecond) {
        long diff = distance(fromEpochSecond, toEpochSecond);
        if (diff < MINUTE) {
            return count(Math.max(diff, 1), "second");
        }
        if (diff < HOUR) {
            return count(rounded(diff, MINUTE), "minute");
        }
        if (diff < DAY) {
            return count(rounded(diff, HOUR), "hour");
        }
        if (diff < WEEK) {
            return count(rounded(diff, DAY), "day");
        }
        if (diff < MONTH) {
            return count(rounded(diff, WEEK), "week");
        }
        if (diff < YEAR) {
            return count(rounded(diff, MONTH), "month");
        }
        return count(rounded(diff, YEAR), "year");
    }

    /**
     * PHP's {@code (int) abs($to - $from)}: a difference beyond PHP's integers becomes a float, and the cast takes it
     * back modulo 2<sup>64</sup>; the absolute value of the smallest integer is a float that casts back to itself.
     */
    private static long distance(long from, long to) {
        long difference = to - from;
        if (((to ^ from) & (to ^ difference)) < 0) {
            return PhpNumbers.intCast(Math.abs((double) to - (double) from));
        }
        return difference == Long.MIN_VALUE ? Long.MIN_VALUE : Math.abs(difference);
    }

    /** PHP's {@code round($diff / $unit)}, at least 1: the division in floating point, then half away from zero. */
    private static long rounded(long diff, long unit) {
        double quotient = diff % unit == 0 ? diff / unit : (double) diff / unit;
        double floor = Math.floor(quotient);
        long value = (long) (quotient - floor >= 0.5 ? floor + 1 : floor);
        return Math.max(value, 1);
    }

    private static String count(long n, String unit) {
        return n + " " + unit + (n == 1 ? "" : "s");
    }
}
