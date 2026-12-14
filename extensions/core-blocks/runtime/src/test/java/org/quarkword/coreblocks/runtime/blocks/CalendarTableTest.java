package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The calendar's month arithmetic, against what PHP 8.4 ({@code mktime}, {@code gmdate}, {@code floor}) and MySQL 9.5
 * ({@code DATE_ADD} of WordPress's week statement) answer for the same values.
 */
class CalendarTableTest {

    @Test
    void phpMktimeYears() {
        // php: mktime(0, 0, 0, 3, 1, y) for y = 0, 1, 69, 70, 100, 101, -1 gives 2000, 2001, 2069, 1970, 2000, 0101,
        // -0001 as gmdate('Y') writes them
        long[] years = {0, 1, 69, 70, 100, 101, -1, 10000};
        String[] texts = {"2000", "2001", "2069", "1970", "2000", "0101", "-0001", "10000"};
        for (int i = 0; i < years.length; i++) {
            assertThat(CalendarTable.phpYearText((int) CalendarTable.phpYear(years[i])))
                    .as("%s", years[i])
                    .isEqualTo(texts[i]);
        }
        // php: months 0, 13 and -1 of 2025 are December 2024, January 2026 and November 2024; month 99 of 9999 is
        // March 10007
        assertThat(layout(2025, "00")).isEqualTo("2024-12 2024-12-01");
        assertThat(layout(2025, "13")).isEqualTo("2026-01 2026-01-01");
        assertThat(layout(2025, "-1")).isEqualTo("2024-11 2024-11-01");
        assertThat(layout(9999, "99")).isEqualTo("10007-03 2007-03-01");
        // php: March of the years 1000000000 and 99999999999 are drawn; mktime is exact up to 4 December 292277026596
        // (the 5th wraps to -292277022657) and from 1 February -292277022657 (1 January wraps to 292277026596), so the
        // whole months run from February -292277022657 to November 292277026596
        assertThat(layout(1_000_000_000, "03")).isEqualTo("1000000000-03 2000-03-01");
        assertThat(layout(99_999_999_999L, "03")).isEqualTo("99999999999-03 2399-03-01");
        assertThat(layout(292_277_026_596L, "11")).isEqualTo("292277026596-11 2196-11-01");
        assertThat(CalendarTable.layout(new CalendarTable.Month(292_277_026_596L, "12")))
                .isEmpty();
        assertThat(layout(-292_277_022_657L, "02")).isEqualTo("-292277022657-02 2143-02-01");
        assertThat(CalendarTable.layout(new CalendarTable.Month(-292_277_022_657L, "01")))
                .isEmpty();
        assertThat(CalendarTable.layout(new CalendarTable.Month(292_277_026_597L, "01")))
                .isEmpty();
        assertThat(CalendarTable.layout(new CalendarTable.Month(Long.MAX_VALUE, "03")))
                .isEmpty();
    }

    /** The layout's year and the first day of its cycle year, as text. */
    private static String layout(long year, String month) {
        CalendarTable.Layout layout =
                CalendarTable.layout(new CalendarTable.Month(year, month)).orElseThrow();
        return layout.year() + "-" + month(layout.first()) + " " + layout.first();
    }

    private static String month(LocalDate date) {
        return String.format("%02d", date.getMonthValue());
    }

    @Test
    void negativeMonthsAsMySqlReadsThem() {
        // MySQL 9.5: '2025--3-01' is March 2025; '2025--2-31' (October's last day under mktime) is no date; -13 is
        // month 13, no date; 00 is no date under WordPress's NO_ZERO_IN_DATE
        assertThat(CalendarTable.SqlMonth.of(new CalendarTable.Month(2025, "-3"), 30))
                .isEqualTo(new CalendarTable.SqlMonth(Optional.of(YearMonth.of(2025, 3)), true));
        assertThat(CalendarTable.SqlMonth.of(new CalendarTable.Month(2025, "-2"), 31))
                .isEqualTo(new CalendarTable.SqlMonth(Optional.of(YearMonth.of(2025, 2)), false));
        assertThat(CalendarTable.SqlMonth.of(new CalendarTable.Month(2025, "-13"), 30)
                        .month())
                .isEmpty();
        assertThat(CalendarTable.SqlMonth.of(new CalendarTable.Month(2025, "00"), 31)
                        .month())
                .isEmpty();
    }

    @Test
    void weekModIsPhpsFloorModulo() {
        // php: $n - 7 * floor($n / 7)
        long[] numbers = {0, -1, -6, -7, 6, 7, 13, -13};
        double[] mods = {0, 6, 1, 0, 6, 0, 6, 1};
        for (int i = 0; i < numbers.length; i++) {
            assertThat(CalendarTable.weekMod(numbers[i])).as("%s", numbers[i]).isEqualTo(mods[i]);
        }
    }

    @Test
    void weekMonthsAsMySqlAnswers() {
        // MySQL 9.5: DATE_FORMAT(DATE_ADD('<year>0101', INTERVAL (w - 1) * 7 + 6 DAY), '%m'), read as a number
        long[] years = {0, 5, 9, 25, 99, 2025, 9999};
        long[] weeks = {1, 9, 53, -3};
        String[][] months = {
            {"10", "12", "10", "09"},
            {"10", "12", "10", "09"},
            {"10", "12", "10", "09"},
            {"01", "03", "01", "12"},
            {"01", "03", "01", "12"},
            {"01", "03", "01", "12"},
            {"01", "03", "00", "12"}
        };
        for (int y = 0; y < years.length; y++) {
            for (int w = 0; w < weeks.length; w++) {
                assertThat(CalendarTable.weekMonth(years[y], weeks[w]))
                        .as("%s %s", years[y], weeks[w])
                        .isEqualTo(months[y][w]);
            }
        }
        // a year of three digits makes a text MySQL reads as no date; an interval past PHP's integers is a float
        // MySQL refuses
        assertThat(CalendarTable.weekMonth(500, 9)).isEqualTo("00");
        assertThat(CalendarTable.weekMonth(2025, Long.MAX_VALUE)).isEqualTo("00");
    }

    @Test
    void theMonthsSources() {
        LocalDate today = LocalDate.of(2026, 12, 13);
        // php: monthnum and year first; then w with m's year; then m; then today
        assertThat(CalendarTable.month(IntNode.valueOf(3), IntNode.valueOf(2025), 9, "2026", today))
                .contains(new CalendarTable.Month(2025, "03"));
        assertThat(CalendarTable.month(MissingNode.getInstance(), IntNode.valueOf(2025), 10, "", today))
                .contains(new CalendarTable.Month(0, "12"));
        assertThat(CalendarTable.month(MissingNode.getInstance(), MissingNode.getInstance(), 0, "2025013", today))
                .contains(new CalendarTable.Month(2025, "01"));
        assertThat(CalendarTable.month(MissingNode.getInstance(), MissingNode.getInstance(), 0, "0", today))
                .contains(new CalendarTable.Month(2026, "12"));
        assertThat(CalendarTable.month(TextNode.valueOf("0.0"), IntNode.valueOf(2025), 0, "", today))
                .contains(new CalendarTable.Month(2025, "00"));
        // php: a negative month and the year 1000000000 are followed; a year past PHP's mktime range is not (D66)
        assertThat(CalendarTable.month(IntNode.valueOf(-1), IntNode.valueOf(2025), 0, "", today))
                .contains(new CalendarTable.Month(2025, "-1"));
        assertThat(CalendarTable.month(IntNode.valueOf(3), TextNode.valueOf("1000000000"), 0, "", today))
                .contains(new CalendarTable.Month(1_000_000_000, "03"));
        assertThat(CalendarTable.month(IntNode.valueOf(3), TextNode.valueOf("292277026597"), 0, "", today))
                .isEqualTo(Optional.empty());
    }

    @Test
    void theDatabasesYears() {
        // MySQL 9.5: '25-01-01' is 2025, '70-01-01' 1970, '5-01-01' 0005, '100-01-01' 0100; '10000-01-01' and a
        // negative year are no dates
        assertThat(CalendarTable.sqlYear(25)).hasValue(2025);
        assertThat(CalendarTable.sqlYear(70)).hasValue(1970);
        assertThat(CalendarTable.sqlYear(5)).hasValue(5);
        assertThat(CalendarTable.sqlYear(100)).hasValue(100);
        assertThat(CalendarTable.sqlYear(10000)).isEmpty();
        assertThat(CalendarTable.sqlYear(-1)).isEmpty();
    }
}
