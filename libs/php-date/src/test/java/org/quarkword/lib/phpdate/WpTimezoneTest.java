package org.quarkword.lib.phpdate;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Expected values come from WordPress 7.1.3's wp_timezone_string() and wp_date() run by PHP 8.4. */
class WpTimezoneTest {

    /** 2026-07-01, summer in the northern hemisphere. */
    static final Instant SUMMER = Instant.ofEpochSecond(1_782_864_000L);

    static String letters(String timezoneString, String gmtOffset) {
        return PhpDate.format("e|P|O|T", SUMMER.getEpochSecond(), WpTimezone.resolve(timezoneString, gmtOffset));
    }

    @Test
    void aZoneNameWins() {
        assertThat(WpTimezone.of("Europe/Paris", "0")).isEqualTo(ZoneId.of("Europe/Paris"));
        assertThat(WpTimezone.of("utc", "0")).isEqualTo(ZoneId.of("UTC"));
        assertThat(letters("utc", "0")).isEqualTo("UTC|+00:00|+0000|UTC");
        assertThat(WpTimezone.resolve("utc", "0").kind()).isEqualTo(SiteZone.Kind.ABBREVIATION);
    }

    @Test
    void otherwiseTheOffset() {
        assertThat(WpTimezone.of("", "5.5")).isEqualTo(ZoneOffset.ofHoursMinutes(5, 30));
        assertThat(WpTimezone.of("", "-2")).isEqualTo(ZoneOffset.ofHours(-2));
        assertThat(WpTimezone.of("", "5.75")).isEqualTo(ZoneOffset.ofHoursMinutes(5, 45));
        assertThat(WpTimezone.of("", "-0.5")).isEqualTo(ZoneOffset.ofHoursMinutes(0, -30));
        assertThat(WpTimezone.of("", "14")).isEqualTo(ZoneOffset.ofHours(14));
        assertThat(WpTimezone.of("", "-12.5")).isEqualTo(ZoneOffset.ofHoursMinutes(-12, -30));
        assertThat(WpTimezone.of("0", "3")).isEqualTo(ZoneOffset.ofHours(3));
    }

    @Test
    void aZeroOffsetPrintsAsPhpPrintsPlusZero() {
        for (String offset : new String[] {"0", "", "abc"}) {
            assertThat(letters("", offset)).as(offset).isEqualTo("+00:00|+00:00|+0000|GMT+0000");
        }
        assertThat(letters(null, null)).isEqualTo("+00:00|+00:00|+0000|GMT+0000");
    }

    @Test
    void namesWordPressCannotReadUseTheOffset() {
        // WordPress fails on these (README D1)
        assertThat(letters("UTC+3", "")).isEqualTo("+00:00|+00:00|+0000|GMT+0000");
        assertThat(WpTimezone.of("Europe/Paris ", "2")).isEqualTo(ZoneOffset.ofHours(2));
        assertThat(WpTimezone.of("Europe/Paris)", "2")).isEqualTo(ZoneOffset.ofHours(2));
        assertThat(WpTimezone.of("\nEurope/Paris", "2")).isEqualTo(ZoneOffset.ofHours(2));
    }

    @Test
    void leadingSpacesTabsAndParenthesesAreSkipped() {
        for (String name :
                new String[] {" Europe/Paris", "\tEurope/Paris", "(Europe/Paris", "( Europe/Paris", "(Europe/Paris)"}) {
            assertThat(letters(name, "2")).as(name).isEqualTo("Europe/Paris|+02:00|+0200|CEST");
        }
        assertThat(letters("(EST)", "2")).isEqualTo("EST|-05:00|-0500|EST");
        assertThat(letters("(+05:30", "2")).isEqualTo("+05:30|+05:30|+0530|GMT+0530");
    }

    @Test
    void namesPrintAsPhpPrintsThem() {
        assertThat(letters("europe/PARIS", "0")).isEqualTo("europe/PARIS|+02:00|+0200|CEST");
        assertThat(PhpDate.format("e|T|I|p|P", SUMMER.getEpochSecond(), WpTimezone.resolve("edt", "0")))
                .isEqualTo("EDT|EDT|1|-04:00|-04:00");
        assertThat(PhpDate.format("e|T|I|p|P", SUMMER.getEpochSecond(), WpTimezone.resolve("WET", "0")))
                .isEqualTo("WET|WET|0|+00:00|+00:00");
        assertThat(PhpDate.format("e|T|I|p|P", SUMMER.getEpochSecond(), WpTimezone.resolve("z", "0")))
                .isEqualTo("Z|Z|0|Z|+00:00");
        assertThat(PhpDate.format("e|T|p|Z", SUMMER.getEpochSecond(), WpTimezone.resolve("+05:30:15", "0")))
                .isEqualTo("+05:30:15|GMT+0530|+05:30|19815");
        assertThat(PhpDate.format("e|T|p|Z", SUMMER.getEpochSecond(), WpTimezone.resolve("+053015", "0")))
                .isEqualTo("+05:30:15|GMT+0530|+05:30|19815");
    }

    @Test
    void abbreviationsAndOffsetsAsZoneNames() {
        assertThat(WpTimezone.of("EST", "0")).isEqualTo(ZoneOffset.ofHours(-5));
        assertThat(WpTimezone.of("edt", "0")).isEqualTo(ZoneOffset.ofHours(-4));
        assertThat(PhpDate.format("P", SUMMER.getEpochSecond(), WpTimezone.resolve("CET", "0")))
                .isEqualTo("+01:00");
        assertThat(letters("+05:00", "2")).isEqualTo("+05:00|+05:00|+0500|GMT+0500");
    }

    @Test
    void wordPressTimezoneString() {
        assertThat(WpTimezone.timezoneString("Europe/Paris", "0")).isEqualTo("Europe/Paris");
        assertThat(WpTimezone.timezoneString("UTC+3", "")).isEqualTo("UTC+3");
        assertThat(WpTimezone.timezoneString("", "5.5")).isEqualTo("+05:30");
        assertThat(WpTimezone.timezoneString("", "-2")).isEqualTo("-02:00");
        assertThat(WpTimezone.timezoneString("", "0")).isEqualTo("+00:00");
        assertThat(WpTimezone.timezoneString("", "5.1")).isEqualTo("+05:05");
        assertThat(WpTimezone.timezoneString("", "-0.5")).isEqualTo("-00:30");
        assertThat(WpTimezone.timezoneString("", "abc")).isEqualTo("+00:00");
        assertThat(WpTimezone.timezoneString("", "1e20")).isEqualTo("+7766279631452241920:00");
    }
}
