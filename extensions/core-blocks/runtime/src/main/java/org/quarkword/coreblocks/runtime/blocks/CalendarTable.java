package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.SortedSet;
import java.util.TreeSet;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostArchives;

/**
 * WordPress's {@code get_calendar} table for the calendar block: the month it shows, its caption, the weekday header,
 * the days (each day with a published post of type {@code post} linked to its day archive), the current day marked
 * {@code id="today"}, and the links to the nearest earlier and later months with such a post.
 *
 * <p>The month comes, in this order, from the {@code monthnum} and {@code year} values when both are set (PHP's
 * {@code empty} decides), from the week {@code w} of the request's query string with the year of {@code m}, from
 * {@code m} ({@code 2025}, {@code 202501}, {@code 20250105}), else from the current local date. Out-of-range values
 * behave as WordPress's arithmetic and its database make them behave: PHP's {@code mktime} lays the table out (a month
 * 13 is January of the next year, a two-digit year is a year of this or the last century), and the database's reading
 * of the dates WordPress writes into its statements decides which days and months have posts (a date it cannot read,
 * such as a month {@code 00} or 13, finds none).
 */
final class CalendarTable {

    /**
     * The latest year PHP's {@code mktime} reaches; past it the timestamp wraps around. Its last whole month is
     * November ({@link #LAST_PHP_MONTH}): December wraps from its 5th day.
     */
    static final long LAST_PHP_YEAR = 292_277_026_596L;

    /**
     * The earliest year PHP's {@code mktime} reaches. Its first whole month is February ({@link #FIRST_PHP_MONTH}):
     * January wraps entirely.
     */
    static final long FIRST_PHP_YEAR = -292_277_022_657L;

    /** The last month PHP's {@code mktime} lays out whole, counted as {@code year * 12 + month - 1}. */
    static final long LAST_PHP_MONTH = LAST_PHP_YEAR * 12 + 10;

    /** The first month PHP's {@code mktime} lays out whole, counted as {@code year * 12 + month - 1}. */
    static final long FIRST_PHP_MONTH = FIRST_PHP_YEAR * 12 + 1;

    private static final DateLocale LOCALE = DateLocale.enUs();

    /** The months, weekdays and posts the table reads, and the site's links. */
    interface Reads {

        /** The days of {@code month} with a published post. */
        SortedSet<Integer> days(YearMonth month);

        /** The latest month before {@code month} with a published post. */
        Optional<YearMonth> previous(YearMonth month);

        /** The earliest month after {@code month} with a published post. */
        Optional<YearMonth> next(YearMonth month);

        LinkBuilder links();

        /** Reads of the site's published posts of type {@code post}. */
        static Reads of(PostArchives archives, LinkBuilder links) {
            return new Reads() {
                @Override
                public SortedSet<Integer> days(YearMonth month) {
                    return archives.daysWithPosts("post", month);
                }

                @Override
                public Optional<YearMonth> previous(YearMonth month) {
                    return archives.previousMonthWithPosts("post", month);
                }

                @Override
                public Optional<YearMonth> next(YearMonth month) {
                    return archives.nextMonthWithPosts("post", month);
                }

                @Override
                public LinkBuilder links() {
                    return links;
                }
            };
        }
    }

    /**
     * The month WordPress shows: {@code year} as its code holds it ({@code $thisyear}) and {@code month} as the text it
     * holds ({@code $thismonth}: two digits or more).
     */
    record Month(long year, String month) {}

    private CalendarTable() {}

    /**
     * The month the calendar shows. {@code monthnum} and {@code year} are the values WordPress's globals hold (the
     * request's query variables, or the block's attributes in their place); {@code w} is PHP's {@code (int)} of the
     * query string's {@code w} (0 when absent); {@code m} the request's {@code m} (digits only); {@code today} the
     * current local date. Empty where the {@code monthnum} and {@code year} values make a month past PHP's
     * {@code mktime} range (February {@link #FIRST_PHP_YEAR} to November {@link #LAST_PHP_YEAR}), where PHP's
     * integer timestamp wraps
     * (D66).
     */
    static Optional<Month> month(JsonNode monthnum, JsonNode year, long w, String m, LocalDate today) {
        if (PhpValues.truthy(monthnum) && PhpValues.truthy(year)) {
            long monthValue = PhpValues.toLong(monthnum);
            long yearValue = PhpValues.toLong(year);
            Month shown = new Month(yearValue, zeroise(monthValue));
            return layout(shown).isPresent() ? Optional.of(shown) : Optional.empty();
        }
        if (w != 0) {
            long thisYear = PhpValues.toLong(TextNode.valueOf(m.substring(0, Math.min(4, m.length()))));
            return Optional.of(new Month(thisYear, weekMonth(thisYear, w)));
        }
        if (!m.isEmpty() && !m.equals("0")) {
            long thisYear = PhpValues.toLong(TextNode.valueOf(m.substring(0, Math.min(4, m.length()))));
            if (m.length() < 6) {
                return Optional.of(new Month(thisYear, "01"));
            }
            return Optional.of(new Month(
                    thisYear, zeroise(PhpValues.toLong(TextNode.valueOf(m.substring(4, Math.min(6, m.length())))))));
        }
        return Optional.of(new Month(today.getYear(), zeroise(today.getMonthValue())));
    }

    /**
     * The month of the week {@code w} of {@code year}, as WordPress asks its database and reads its answer as a
     * number: the month of the day {@code (w - 1) * 7 + 6} days after the date the text {@code <year>0101} names (a
     * year of fewer digits makes that text another date, or none); {@code 00} where the database gives no month (no
     * date, a date past the year 9999 or before the year 1).
     */
    static String weekMonth(long year, long w) {
        long days;
        try {
            days = Math.addExact(Math.multiplyExact(Math.subtractExact(w, 1), 7), 6);
        } catch (ArithmeticException overflow) {
            // PHP turns the number into a float, which the database refuses as an interval
            return "00";
        }
        Optional<LocalDate> base = dateOfDigits(Long.toString(year) + "0101");
        if (base.isEmpty()) {
            return "00";
        }
        LocalDate date;
        try {
            date = base.get().plusDays(days);
        } catch (DateTimeException beyond) {
            return "00";
        }
        return date.getYear() > 9999 || date.getYear() < 1 ? "00" : zeroise(date.getMonthValue());
    }

    /**
     * The date the database reads from a text of digits: {@code YYMMD} (five), {@code YYMMDD} (six) or
     * {@code YYYYMMDD} (eight), a two-digit year being 1970 to 2069; none for other lengths or impossible dates.
     */
    private static Optional<LocalDate> dateOfDigits(String digits) {
        try {
            return switch (digits.length()) {
                case 5 ->
                    Optional.of(LocalDate.of(
                            twoDigitYear(Integer.parseInt(digits.substring(0, 2))),
                            Integer.parseInt(digits.substring(2, 4)),
                            Integer.parseInt(digits.substring(4))));
                case 6 ->
                    Optional.of(LocalDate.of(
                            twoDigitYear(Integer.parseInt(digits.substring(0, 2))),
                            Integer.parseInt(digits.substring(2, 4)),
                            Integer.parseInt(digits.substring(4))));
                case 8 ->
                    Optional.of(LocalDate.of(
                            Integer.parseInt(digits.substring(0, 4)),
                            Integer.parseInt(digits.substring(4, 6)),
                            Integer.parseInt(digits.substring(6))));
                default -> Optional.empty();
            };
        } catch (DateTimeException | NumberFormatException impossible) {
            return Optional.empty();
        }
    }

    /** A two-digit year as the database reads it: 70 to 99 are 1970 to 1999, 0 to 69 are 2000 to 2069. */
    private static int twoDigitYear(int year) {
        return year >= 70 ? 1900 + year : 2000 + year;
    }

    /**
     * The table and its navigation for {@code shown}, {@code weekBegins} being PHP's {@code (int)} of the
     * {@code start_of_week} option and {@code today} the current local date.
     */
    static String markup(Month shown, long weekBegins, LocalDate today, Reads reads) {
        long monthValue = shown.month() == null ? 0 : PhpValues.toLong(TextNode.valueOf(shown.month()));
        Optional<Layout> laid = layout(shown);
        if (laid.isEmpty()) {
            // month() never gives such a month
            return "";
        }
        Layout layout = laid.get();
        LocalDate first = layout.first();
        int daysInMonth = first.lengthOfMonth();
        StringBuilder out = new StringBuilder(4096);
        out.append("<table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>")
                .append(monthName(shown.month()))
                .append(' ')
                .append(phpYearText(layout.year()))
                .append("</caption>\n\t<thead>\n\t<tr>");
        for (int column = 0; column < 7; column++) {
            // PHP's remainder keeps the sign: a negative start names no weekday
            long weekday = (column + weekBegins) % 7;
            String name = weekday >= 0 ? weekdayName((int) weekday) : "";
            out.append("\n\t\t<th scope=\"col\" aria-label=\"")
                    .append(Kses.escAttr(name))
                    .append("\">")
                    .append(name.isEmpty() ? "" : name.substring(0, 1))
                    .append("</th>");
        }
        out.append("\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>");
        double pad = weekMod(weekdayOf(first) - weekBegins);
        if (pad != 0) {
            out.append("\n\t\t<td colspan=\"")
                    .append(PhpValues.floatString(pad))
                    .append("\" class=\"pad\">&nbsp;</td>");
        }
        SqlMonth sql = SqlMonth.of(shown, daysInMonth);
        SortedSet<Integer> days = sql.days(reads);
        boolean thisMonth = shown.month() != null
                && monthValue == today.getMonthValue()
                && digitsOnly(shown.month())
                && shown.year() == today.getYear();
        boolean newRow = false;
        for (int day = 1; day <= daysInMonth; day++) {
            if (newRow) {
                out.append("\n\t</tr>\n\t<tr>\n\t\t");
            }
            newRow = false;
            out.append(thisMonth && day == today.getDayOfMonth() ? "<td id=\"today\">" : "<td>");
            if (days.contains(day)) {
                LocalDate posted = sql.month().map(month -> month.atDay(1)).orElse(first);
                // PHP's strtotime cannot read a negative month's date: the label is the Unix epoch's
                String label = monthValue < 0
                        ? "Posts published on January 1, 1970"
                        : "Posts published on " + LOCALE.month(posted.getMonthValue()) + " " + day + ", "
                                + phpYearText(posted.getYear());
                out.append("<a href=\"")
                        .append(reads.links()
                                .date((int) shown.year(), OptionalInt.of((int) monthValue), OptionalInt.of(day)))
                        .append("\" aria-label=\"")
                        .append(Kses.escAttr(label))
                        .append("\">")
                        .append(day)
                        .append("</a>");
            } else {
                out.append(day);
            }
            out.append("</td>");
            if (weekMod(weekdayOf(first.plusDays(day - 1L)) - weekBegins) == 6) {
                newRow = true;
            }
        }
        // the weekday after the last day, as WordPress reads it once its loop has ended
        double endPad = 7 - weekMod(weekdayOf(first.plusDays(daysInMonth)) - weekBegins);
        if (endPad != 0 && endPad != 7) {
            out.append("\n\t\t<td class=\"pad\" colspan=\"")
                    .append(PhpValues.floatString(endPad))
                    .append("\">&nbsp;</td>");
        }
        out.append("\n\t</tr>\n\t</tbody>\n\t</table>");
        out.append("<nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">");
        Optional<YearMonth> previous = sql.previous(reads);
        out.append("\n\t\t<span class=\"wp-calendar-nav-prev\">");
        if (previous.isPresent()) {
            out.append("<a href=\"")
                    .append(monthLink(reads, previous.get()))
                    .append("\">&laquo; ")
                    .append(LOCALE.monthAbbrev(previous.get().getMonthValue()))
                    .append("</a>");
        } else {
            out.append("&nbsp;");
        }
        out.append("</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">");
        Optional<YearMonth> next = sql.next(reads);
        if (next.isPresent()) {
            out.append("<a href=\"")
                    .append(monthLink(reads, next.get()))
                    .append("\">")
                    .append(LOCALE.monthAbbrev(next.get().getMonthValue()))
                    .append(" &raquo;</a>");
        } else {
            out.append("&nbsp;");
        }
        out.append("</span>\n\t</nav>");
        return out.toString();
    }

    /**
     * How WordPress's database reads the month's first and last dates as WordPress writes them into its statements
     * ({@code <year>-<month>-01 00:00:00} and {@code <year>-<month>-<last day> 23:59:59}, the last day PHP's): a real
     * month when both are dates; otherwise the database refuses a statement that compares with a date it cannot read
     * (a month {@code 00} or above 12, a negative year or one of five digits or more, a February 29 of another year),
     * so that statement finds nothing.
     *
     * @param month the month, when its first date is one the database reads
     * @param lastKept whether the database reads its last date too
     */
    record SqlMonth(Optional<YearMonth> month, boolean lastKept) {

        static SqlMonth of(Month shown, int lastDay) {
            OptionalInt year = sqlYear(shown.year());
            String month = shown.month();
            // the database reads a run of hyphens as one separator, so the month text -3 is month 3
            String digits = month == null ? "" : month.startsWith("-") ? month.substring(1) : month;
            if (year.isEmpty() || digits.isEmpty() || digits.length() > 2 || !digitsOnly(digits)) {
                return new SqlMonth(Optional.empty(), false);
            }
            int value = Integer.parseInt(digits);
            if (value < 1 || value > 12) {
                return new SqlMonth(Optional.empty(), false);
            }
            YearMonth real = YearMonth.of(year.getAsInt(), value);
            return new SqlMonth(Optional.of(real), lastDay <= real.lengthOfMonth());
        }

        SortedSet<Integer> days(Reads reads) {
            return month.filter(ignored -> lastKept).map(reads::days).orElseGet(TreeSet::new);
        }

        Optional<YearMonth> previous(Reads reads) {
            return month.flatMap(reads::previous);
        }

        Optional<YearMonth> next(Reads reads) {
            return month.filter(ignored -> lastKept).flatMap(reads::next);
        }
    }

    /**
     * The year the database reads from {@code year} written in decimal: a two-digit year is 1970 to 2069, a year of
     * one, three or four digits is itself; a negative year or one of five digits or more is no date.
     */
    static OptionalInt sqlYear(long year) {
        if (year < 0 || year > 9999) {
            return OptionalInt.empty();
        }
        if (year >= 10 && year <= 99) {
            return OptionalInt.of(twoDigitYear((int) year));
        }
        return OptionalInt.of((int) year);
    }

    /**
     * How PHP's {@code mktime(0, 0, 0, month, 1, year)} lays a month out: its year, and its first day in a year of the
     * same 400-year Gregorian cycle (2000 to 2399), which has the same weekdays and month lengths; empty past PHP's
     * range or where the month count overflows.
     */
    record Layout(long year, LocalDate first) {}

    static Optional<Layout> layout(Month shown) {
        long monthValue = shown.month() == null ? 0 : PhpValues.toLong(TextNode.valueOf(shown.month()));
        long months;
        try {
            months = Math.addExact(Math.multiplyExact(phpYear(shown.year()), 12), Math.subtractExact(monthValue, 1));
        } catch (ArithmeticException overflow) {
            return Optional.empty();
        }
        if (months < FIRST_PHP_MONTH || months > LAST_PHP_MONTH) {
            return Optional.empty();
        }
        long year = Math.floorDiv(months, 12);
        int cycle = (int) (2000 + Math.floorMod(year, 400));
        return Optional.of(new Layout(year, LocalDate.of(cycle, (int) Math.floorMod(months, 12) + 1, 1)));
    }

    /** The year PHP's {@code mktime} reads: 0 to 69 are 2000 to 2069, 70 to 100 are 1970 to 2000. */
    static long phpYear(long year) {
        if (year >= 0 && year <= 69) {
            return year + 2000;
        }
        if (year >= 70 && year <= 100) {
            return year + 1900;
        }
        return year;
    }

    /** PHP's {@code date('Y')}: at least four digits, a minus sign before the year 0. */
    static String phpYearText(long year) {
        String digits = Long.toString(Math.abs(year));
        String padded = "0".repeat(Math.max(0, 4 - digits.length())) + digits;
        return year < 0 ? "-" + padded : padded;
    }

    /** WordPress's {@code calendar_week_mod}, computed as PHP computes it: in floats. */
    static double weekMod(long number) {
        double quotient = number % 7 == 0 ? (double) (number / 7) : Math.floor((double) number / 7.0);
        return (double) number - 7.0 * quotient;
    }

    /** {@code zeroise(value, 2)}: the value in decimal, a zero before a single digit. */
    static String zeroise(long value) {
        String text = Long.toString(value);
        return text.length() < 2 ? "0" + text : text;
    }

    /** The month's name for a month text {@code 01} to {@code 12}; empty for any other. */
    private static String monthName(String month) {
        if (month == null || month.length() != 2 || !digitsOnly(month)) {
            return "";
        }
        int value = Integer.parseInt(month);
        return value >= 1 && value <= 12 ? LOCALE.month(value) : "";
    }

    /** The weekday's name, {@code weekday} 0 (Sunday) to 6 (Saturday). */
    private static String weekdayName(int weekday) {
        return LOCALE.weekday(weekday == 0 ? 7 : weekday);
    }

    /** PHP's {@code date('w')}: 0 (Sunday) to 6 (Saturday). */
    private static long weekdayOf(LocalDate date) {
        return date.getDayOfWeek().getValue() % 7;
    }

    private static String monthLink(Reads reads, YearMonth month) {
        return reads.links().date(month.getYear(), OptionalInt.of(month.getMonthValue()), OptionalInt.empty());
    }

    /** Whether {@code text} is ASCII digits only. */
    private static boolean digitsOnly(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return !text.isEmpty();
    }
}
