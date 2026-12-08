package org.quarkword.lib.phpdate;

/**
 * One instant as PHP's formatter sees it: the Unix time, the zone's state there, and the local calendar fields of the
 * Unix time plus the offset. The sum wraps at the ends of the 64-bit range, as it does in PHP. The calendar is the
 * proleptic Gregorian one over the whole range, with a year 0, computed from day counts in 400-year cycles.
 */
final class PhpMoment {

    final long epoch;
    final int nanos;
    final SiteZone zone;
    final PhpZones.State state;
    final long year;
    final int month;
    final int day;
    final int hour;
    final int minute;
    final int second;
    /** 0 = Sunday ... 6 = Saturday. */
    final int weekday;
    /** 0-based. */
    final int dayOfYear;

    private PhpMoment(long epoch, int nanos, SiteZone zone, PhpZones.State state) {
        this.epoch = epoch;
        this.nanos = nanos;
        this.zone = zone;
        this.state = state;
        long local = epoch + state.offset();
        long days = Math.floorDiv(local, 86_400L);
        int secondOfDay = (int) Math.floorMod(local, 86_400L);
        hour = secondOfDay / 3600;
        minute = secondOfDay % 3600 / 60;
        second = secondOfDay % 60;
        weekday = (int) Math.floorMod(days + 4, 7L);
        // civil date from a day count (days since 1970-01-01), in 400-year eras starting on March 1
        long z = days + 719_468;
        long era = Math.floorDiv(z, 146_097L);
        long dayOfEra = z - era * 146_097L;
        long yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365;
        long dayOfMarchYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100);
        long monthIndex = (5 * dayOfMarchYear + 2) / 153;
        day = (int) (dayOfMarchYear - (153 * monthIndex + 2) / 5 + 1);
        month = (int) (monthIndex < 10 ? monthIndex + 3 : monthIndex - 9);
        year = yearOfEra + era * 400 + (month <= 2 ? 1 : 0);
        dayOfYear = (int) (days - daysFromCivil(year, 1, 1));
    }

    /** The instant {@code epoch} (with {@code nanos}) in {@code zone}. */
    static PhpMoment of(long epoch, int nanos, SiteZone zone) {
        return new PhpMoment(epoch, nanos, zone, PhpZones.at(zone, epoch));
    }

    /** The UTC year of a Unix time. */
    static long yearOf(long epoch) {
        return new PhpMoment(epoch, 0, null, new PhpZones.State(0, "", false)).year;
    }

    /** Days since 1970-01-01 of a proleptic Gregorian date; {@code month} 1 to 12. */
    static long daysFromCivil(long year, int month, int day) {
        long y = month <= 2 ? year - 1 : year;
        long era = Math.floorDiv(y, 400L);
        long yearOfEra = y - era * 400;
        long dayOfMarchYear = (153L * (month + (month > 2 ? -3 : 9)) + 2) / 5 + day - 1;
        long dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfMarchYear;
        return era * 146_097L + dayOfEra - 719_468;
    }

    /**
     * Local seconds (as if local time were UTC) of a date-time whose fields may overflow, as PHP lets them: month 0 is
     * December of the year before, February 30 is March 2, hour 24 is midnight of the next day.
     */
    static long localSeconds(long year, long month, long day, long hour, long minute, long second) {
        long y = year + Math.floorDiv(month - 1, 12L);
        int m = (int) Math.floorMod(month - 1, 12L) + 1;
        long days = daysFromCivil(y, m, 1) + day - 1;
        return days * 86_400L + hour * 3600 + minute * 60 + second;
    }

    static boolean isLeap(long year) {
        return Math.floorMod(year, 4L) == 0 && (Math.floorMod(year, 100L) != 0 || Math.floorMod(year, 400L) == 0);
    }

    int isoWeekday() {
        return weekday == 0 ? 7 : weekday;
    }

    int daysInMonth() {
        return switch (month) {
            case 2 -> isLeap(year) ? 29 : 28;
            case 4, 6, 9, 11 -> 30;
            default -> 31;
        };
    }

    /** The ISO-8601 week number. */
    int isoWeek() {
        int week = (dayOfYear + 1 - isoWeekday() + 10) / 7;
        if (week < 1) {
            return weeksIn(year - 1);
        }
        return week > weeksIn(year) ? 1 : week;
    }

    /** The year the ISO-8601 week belongs to. */
    long isoYear() {
        int week = (dayOfYear + 1 - isoWeekday() + 10) / 7;
        if (week < 1) {
            return year - 1;
        }
        return week > weeksIn(year) ? year + 1 : year;
    }

    private static int weeksIn(long year) {
        int january1 = (int) Math.floorMod(daysFromCivil(year, 1, 1) + 4, 7L);
        int iso = january1 == 0 ? 7 : january1;
        return iso == 4 || (iso == 3 && isLeap(year)) ? 53 : 52;
    }
}
