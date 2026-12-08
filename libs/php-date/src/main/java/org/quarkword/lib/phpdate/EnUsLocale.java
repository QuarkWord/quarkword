package org.quarkword.lib.phpdate;

import java.util.List;

/** WordPress's untranslated names. */
final class EnUsLocale implements DateLocale {

    static final EnUsLocale INSTANCE = new EnUsLocale();

    static final List<String> MONTHS = List.of(
            "January",
            "February",
            "March",
            "April",
            "May",
            "June",
            "July",
            "August",
            "September",
            "October",
            "November",
            "December");

    static final List<String> MONTH_ABBREVS =
            List.of("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec");

    /** Monday first, as {@link java.time.DayOfWeek} counts. */
    static final List<String> WEEKDAYS =
            List.of("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday");

    static final List<String> WEEKDAY_ABBREVS = List.of("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun");

    private EnUsLocale() {}

    @Override
    public String month(int month) {
        return MONTHS.get(checkMonth(month) - 1);
    }

    @Override
    public String monthAbbrev(int month) {
        return MONTH_ABBREVS.get(checkMonth(month) - 1);
    }

    @Override
    public String monthGenitive(int month) {
        return month(month);
    }

    @Override
    public String weekday(int isoDayOfWeek) {
        return WEEKDAYS.get(checkDay(isoDayOfWeek) - 1);
    }

    @Override
    public String weekdayAbbrev(int isoDayOfWeek) {
        return WEEKDAY_ABBREVS.get(checkDay(isoDayOfWeek) - 1);
    }

    @Override
    public String meridiem(String key) {
        return key;
    }

    private static int checkMonth(int month) {
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("month must be 1 to 12, not " + month);
        }
        return month;
    }

    private static int checkDay(int day) {
        if (day < 1 || day > 7) {
            throw new IllegalArgumentException("day of week must be 1 to 7, not " + day);
        }
        return day;
    }
}
