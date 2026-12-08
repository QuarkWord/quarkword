package org.quarkword.lib.phpdate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Huge and hostile inputs finish within bounds of time and memory and never throw. */
class HostileDateTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final DateLocale EN = DateLocale.enUs();
    private static final Instant WHEN = Instant.ofEpochSecond(1_772_597_167L);

    /** Runs {@code work} under the time limit and bounds what it allocates on its own thread. */
    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    @Test
    void aOneMegabyteFormat() {
        String letters = "dDjlNSwzWFmMntLoXxYyaABgGhHisuveIOPpTZcrU".repeat(25_000);
        String php = bounded("php letters", letters.length(), () -> PhpDate.format(letters, WHEN.atZone(PARIS)));
        assertThat(php).startsWith("04Wed4Wednesday3th");
        String wp = bounded("wp letters", letters.length(), () -> WpDates.wpDate(letters, WHEN, PARIS, EN));
        assertThat(wp).isEqualTo(php);
        String rs = "r".repeat(1_000_000);
        assertThat(bounded("r", rs.length(), () -> WpDates.wpDate(rs, WHEN, PARIS, EN)))
                .hasSize(31 * 1_000_000);
        String wide = "😀".repeat(500_000);
        assertThat(bounded("wide", wide.length(), () -> WpDates.wpDate(wide, WHEN, PARIS, EN)))
                .isEqualTo(wide);
    }

    @Test
    void oneMegabyteOfZoneLettersInALongRegion() {
        ZoneId region = ZoneId.of("America/Argentina/ComodRivadavia");
        for (String letter : new String[] {"T", "p", "e"}) {
            String format = letter.repeat(1_000_000);
            String out = bounded(letter, format.length(), () -> PhpDate.format(format, WHEN.atZone(region)));
            assertThat(out).startsWith(PhpDate.format(letter, WHEN.atZone(region)));
            String wp = bounded(letter + " wp", format.length(), () -> WpDates.wpDate(format, WHEN, region, EN));
            assertThat(wp).isEqualTo(out);
        }
    }

    @Test
    void manyBackslashes() {
        String even = "\\".repeat(100_000);
        assertThat(bounded("even", even.length(), () -> PhpDate.format(even, WHEN.atZone(PARIS))))
                .isEqualTo("\\".repeat(50_000));
        assertThat(bounded("even wp", even.length(), () -> WpDates.wpDate(even, WHEN, PARIS, EN)))
                .isEqualTo("\\".repeat(50_000));
        String odd = "\\".repeat(100_001);
        assertThat(bounded("odd", odd.length(), () -> WpDates.wpDate(odd, WHEN, PARIS, EN)))
                .isEqualTo("\\".repeat(50_000));
        String escapedR = "\\r".repeat(500_000);
        assertThat(bounded("escaped r", escapedR.length(), () -> WpDates.wpDate(escapedR, WHEN, PARIS, EN)))
                .isEqualTo("r".repeat(500_000));
    }

    @Test
    void extremeTimestamps() {
        assertThat(bounded("max", 1, () -> WpDates.dateI18n("Y-m-d", Long.MAX_VALUE, false, PARIS, EN)))
                .isEqualTo("6596-12-04");
        assertThat(bounded("min", 1, () -> WpDates.dateI18n("Y-m-d", Long.MIN_VALUE, true, PARIS, EN)))
                .isEqualTo("-292277022657-01-27");
        assertThat(bounded("max diff", 1, () -> HumanTimeDiff.between(0, Long.MAX_VALUE)))
                .isEqualTo("292471208678 years");
        assertThat(bounded("min diff", 1, () -> HumanTimeDiff.between(Long.MAX_VALUE, Long.MIN_VALUE)))
                .isEqualTo("1 second");
        ZonedDateTime last = LocalDateTime.MAX.atZone(ZoneOffset.UTC);
        assertThat(bounded("last date", 1, () -> PhpDate.format("Y c U", last)))
                .isEqualTo("999999999 999999999-12-31T23:59:59+00:00 " + last.toEpochSecond());
        assertThat(bounded("far instant", 1, () -> WpDates.wpDate("Y", Instant.MAX, PARIS, EN)))
                .isEqualTo("1000000001"); // 23:59:59 UTC is past midnight in Paris
        assertThat(bounded("first instant", 1, () -> WpDates.wpDate("Y", Instant.MIN, PARIS, EN)))
                .isEqualTo("-1000000000");
        SiteZone paris = SiteZone.of(PARIS);
        assertThat(bounded("max wp", 1, () -> WpDates.wpDate("Y-m-d H:i:s P", Long.MAX_VALUE, paris, EN)))
                .isEqualTo("292277026596-12-04 15:30:07 +00:00");
        assertThat(bounded("min wp", 1, () -> WpDates.wpDate("Y-m-d H:i:s P", Long.MIN_VALUE, paris, EN)))
                .isEqualTo("-292277022657-01-27 08:39:13 +00:09");
    }

    @Test
    void hostileStoredDatesAreNotRead() {
        String digits = "9".repeat(1_000_000);
        assertThat(bounded("digits", digits.length(), () -> WpDates.mysql2date("Y", digits, true, PARIS, EN)))
                .isEmpty();
        String spaces = " ".repeat(1_000_000) + "2026-01-01" + " ".repeat(1_000_000);
        assertThat(bounded("spaces", spaces.length(), () -> WpDates.mysql2date("Y", spaces, true, PARIS, EN)))
                .contains("2026");
        String fraction = "2026-01-01 00:00:00." + "1".repeat(1_000_000);
        assertThat(bounded("fraction", fraction.length(), () -> WpDates.mysql2date("u", fraction, false, PARIS, EN)))
                .contains("111111");
        String dashes = "-".repeat(1_000_000);
        assertThat(bounded("dashes", dashes.length(), () -> WpDates.mysql2date("Y", dashes, true, PARIS, EN)))
                .isEmpty();
    }

    @Test
    void hostileZoneOptions() {
        String name = "Europe/".repeat(150_000);
        assertThat(bounded("name", name.length(), () -> WpTimezone.of(name, "2")))
                .isEqualTo(ZoneOffset.ofHours(2));
        assertThat(bounded("name string", name.length(), () -> WpTimezone.timezoneString(name, "2")))
                .isEqualTo(name);
        String number = "1".repeat(1_000_000);
        assertThat(bounded("offset", number.length(), () -> WpTimezone.of("", number)))
                .isEqualTo(ZoneOffset.UTC);
        assertThat(bounded("offset string", number.length(), () -> WpTimezone.timezoneString("", number)))
                .isEqualTo("+00:00");
        String plus = "+" + "5".repeat(1_000_000);
        assertThat(bounded("plus", plus.length(), () -> WpTimezone.of(plus, "1")))
                .isEqualTo(ZoneOffset.ofHours(1));
    }
}
