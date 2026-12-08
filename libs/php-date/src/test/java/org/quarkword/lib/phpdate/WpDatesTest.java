package org.quarkword.lib.phpdate;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** Expected values come from WordPress 7.1.3's functions run by PHP 8.4 with the same options. */
class WpDatesTest {

    static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    static final DateLocale EN = DateLocale.enUs();

    /** 2026-03-04 05:06:07 in Paris, the date of a post in the post-date block's recorded run. */
    static final Instant POST_DATE = Instant.ofEpochSecond(1_772_597_167L);

    @Test
    void postDateDefaults() {
        assertThat(WpDates.wpDate("F j, Y", POST_DATE, PARIS, EN)).isEqualTo("March 4, 2026");
        assertThat(WpDates.wpDate("c", POST_DATE, PARIS, EN)).isEqualTo("2026-03-04T05:06:07+01:00");
    }

    @Test
    void theLetterRIsExpandedUnlessABackslashPrecedesIt() {
        Instant when = Instant.ofEpochSecond(1_772_600_767L);
        assertThat(WpDates.wpDate("r \\r \\\\r", when, PARIS, EN))
                .isEqualTo("Wed, 04 Mar 2026 06:06:07 +0100 r \\Wed, 04 Mar 2026 06:06:07 +0100");
    }

    @Test
    void aTrailingBackslashPrintsNothing() {
        // WordPress warns here and prints a NUL character (README D4)
        assertThat(WpDates.wpDate("Y\\", POST_DATE, PARIS, EN)).isEqualTo("2026");
    }

    @Test
    void mysql2dateEmptyAndZero() {
        assertThat(WpDates.mysql2date("F j, Y", "", true, PARIS, EN)).isEmpty();
        assertThat(WpDates.mysql2date("F j, Y", "0", true, PARIS, EN)).isEmpty();
        assertThat(WpDates.mysql2date("F j, Y", null, true, PARIS, EN)).isEmpty();
        assertThat(WpDates.mysql2date("F j, Y", "0000-00-00 00:00:00", true, PARIS, EN))
                .contains("November 30, -0001");
        assertThat(WpDates.mysql2date("Y-m-d H:i:s T", "2026-13-01 00:00:00", true, PARIS, EN))
                .isEmpty();
    }

    @Test
    void mysql2dateReadsTheLocalDateInTheSiteZone() {
        assertThat(WpDates.mysql2date("G", "2026-03-04 05:06:07", true, PARIS, EN))
                .contains("1772600767");
        assertThat(WpDates.mysql2date("U", "2026-03-04 05:06:07", true, PARIS, EN))
                .contains("1772600767");
        assertThat(WpDates.mysql2date("Y-m-d H:i:s T", "2026-03-29 02:30:00", true, PARIS, EN))
                .contains("2026-03-29 03:30:00 CEST");
        assertThat(WpDates.mysql2date("Y-m-d H:i:s T", "2026-10-25 02:30:00", true, PARIS, EN))
                .contains("2026-10-25 02:30:00 CET");
        assertThat(WpDates.mysql2date("G", "2026-10-25 02:30:00", true, PARIS, EN))
                .contains("1792895400");
        assertThat(WpDates.mysql2date("l, F jS Y H:i", "2026-02-30 24:00:00", true, PARIS, EN))
                .contains("Tuesday, March 3rd 2026 00:00");
        assertThat(WpDates.mysql2date("F j, Y", "2026-00-00 00:00:00", true, PARIS, EN))
                .contains("November 30, 2025");
        assertThat(WpDates.mysql2date("Y-m-d H:i:s", "2026-12-31 23:59:60", true, PARIS, EN))
                .contains("2027-01-01 00:00:00");
        assertThat(WpDates.mysql2date("D M j G:i A", " 2026-01-01T05:06 ", false, PARIS, EN))
                .contains("Thu Jan 1 5:06 AM");
    }

    @Test
    void mysql2dateKeepsMicrosecondsOnlyWithoutTranslation() {
        assertThat(WpDates.mysql2date("Y-m-d H:i:s.u", "2026-01-01 00:00:00.1234567", false, PARIS, EN))
                .contains("2026-01-01 00:00:00.123456");
        assertThat(WpDates.mysql2date("Y-m-d H:i:s.u", "2026-01-01 00:00:00.1234567", true, PARIS, EN))
                .contains("2026-01-01 00:00:00.000000");
    }

    @Test
    void dateI18nReadsATimestampWithOffsetAsLocalTime() {
        assertThat(WpDates.dateI18n("U", 1_772_600_767L, false, PARIS, EN)).isEqualTo("1772600767");
        assertThat(WpDates.dateI18n("Y-m-d H:i:s e T", 1_772_600_767L, true, PARIS, EN))
                .isEqualTo("2026-03-04 05:06:07 Europe/Paris CET");
        assertThat(WpDates.dateI18n("Y-m-d H:i:s", -62_198_755_201L, false, PARIS, EN))
                .isEqualTo("-0002-12-31 23:59:59");
        assertThat(WpDates.dateI18n("U", Long.MAX_VALUE, false, PARIS, EN)).isEqualTo("9223372036854775807");
    }

    @Test
    void dateI18nAtTheEndsOfTheRange() {
        // PHP reads the text "292277026596-12-04 15:30:07" as 6596-12-04 15:30:07
        assertThat(WpDates.dateI18n("Y-m-d H:i:s", Long.MAX_VALUE, false, PARIS, EN))
                .isEqualTo("6596-12-04 15:30:07");
        assertThat(WpDates.dateI18n("c", Long.MAX_VALUE, true, PARIS, EN)).isEqualTo("6596-12-04T15:30:07+01:00");
        SiteZone india = WpTimezone.resolve("", "5.5");
        assertThat(WpDates.dateI18n("c", Long.MAX_VALUE, false, india, EN)).isEqualTo("6596-12-04T15:30:07+05:30");
        assertThat(WpDates.dateI18n("r", Long.MAX_VALUE, false, PARIS, EN))
                .isEqualTo("Sun, 04 Dec 6596 15:30:07 +0100");
        assertThat(WpDates.dateI18n("Y-m-d H:i:s", Long.MIN_VALUE, false, PARIS, EN))
                .isEqualTo("-292277022657-01-27 08:39:13");
        assertThat(WpDates.dateI18n("c", Long.MIN_VALUE, false, PARIS, EN))
                .isEqualTo("-292277022657-01-27T08:39:13+00:09");
        assertThat(WpDates.dateI18n("Y-m-d H:i:s", Long.MIN_VALUE, false, india, EN))
                .isEqualTo("-292277022657-01-27 08:29:52");
        assertThat(WpDates.dateI18n("Y-m-d H:i:s", -377_705_116_801L, false, ZoneId.of("UTC"), EN))
                .isEqualTo("-10000-12-31 23:59:59");
    }

    @Test
    void dateI18nIsEmptyWhereWordPressFails() {
        // PHP's parser reads "10000-01-01 00:00:00" as two times and fails (README D5)
        assertThat(WpDates.dateI18n("Y-m-d H:i:s", 253_402_300_800L, false, PARIS, EN))
                .isEmpty();
    }

    @Test
    void theRepeatedHourTakesTheOffsetPhpTakes() {
        SiteZone newYork = WpTimezone.resolve("America/New_York", "0");
        assertThat(WpDates.mysql2date("c", "2026-11-01 01:30:00", true, newYork, EN))
                .contains("2026-11-01T01:30:00-04:00");
        assertThat(WpDates.dateI18n("c", 1_793_496_600L, false, newYork, EN)).isEqualTo("2026-11-01T01:30:00-04:00");
        // east of UTC the later offset wins
        assertThat(WpDates.mysql2date("c", "2026-10-25 02:30:00", true, PARIS, EN))
                .contains("2026-10-25T02:30:00+01:00");
    }

    @Test
    void zoneLettersBeforeTheFirstChange() {
        SiteZone paris = WpTimezone.resolve("Europe/Paris", "0");
        assertThat(WpDates.mysql2date("T", "0000-00-00 00:00:00", true, paris, EN))
                .contains("LMT");
        assertThat(WpDates.wpDate("e T P", Long.MAX_VALUE, paris, EN)).isEqualTo("Europe/Paris LMT +00:00");
    }
}
