package org.quarkword.lib.phpdate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

/** Expected values are PHP 8.4's output for the same instant, zone and format. */
class PhpDateTest {

    static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    static final ZoneId UTC = ZoneId.of("UTC");

    static ZonedDateTime at(long epochSecond, ZoneId zone) {
        return Instant.ofEpochSecond(epochSecond).atZone(zone);
    }

    @Test
    void everyLetter() throws IOException {
        String expected = Files.readString(Path.of("src/test/resources/php-date-expected.txt"), StandardCharsets.UTF_8);
        String format = "d D j l N S w z W F m M n t L o Y y a A B g G h H i s u v e I O P p T Z c r U \\Y";
        // 2026-03-04 05:06:07 in Paris
        assertThat(PhpDate.format(format, at(1_772_597_167L, PARIS))).isEqualTo(expected);
    }

    @Test
    void yearsBeforeOneAndAfterNineThousandNineHundredNinetyNine() {
        assertThat(PhpDate.format("Y|y|o|X|x|c|r|L", at(-62_198_755_201L, UTC)))
                .isEqualTo("-0002|-2|-2|-0002|-0002|-002-12-31T23:59:59+00:00|Thu, 31 Dec -002 23:59:59 +0000|0");
        assertThat(PhpDate.format("Y|y|o|X|x|c|r", at(-62_167_219_200L + 86_400L * 365 * 5, UTC)))
                .isEqualTo("0004|04|4|+0004|0004|0004-12-30T00:00:00+00:00|Thu, 30 Dec 0004 00:00:00 +0000");
        assertThat(PhpDate.format("Y|y|o|X|x|c", at(253_402_300_800L, UTC)))
                .isEqualTo("10000|00|9999|+10000|+10000|10000-01-01T00:00:00+00:00");
        assertThat(PhpDate.format("Y|y|o|X|x|c", at(-377_705_116_801L, UTC)))
                .isEqualTo("-10000|00|-10000|-10000|-10000|-10000-12-31T23:59:59+00:00");
    }

    @Test
    void zoneLettersForFixedOffsetsAndRegions() {
        assertThat(PhpDate.format("e|T|P|O|p|Z|I", at(0, ZoneOffset.UTC)))
                .isEqualTo("+00:00|GMT+0000|+00:00|+0000|Z|0|0");
        assertThat(PhpDate.format("e|T|P|O|p|Z", at(0, ZoneOffset.ofHoursMinutes(5, 30))))
                .isEqualTo("+05:30|GMT+0530|+05:30|+0530|+05:30|19800");
        assertThat(PhpDate.format("e|T|P|p", at(0, UTC))).isEqualTo("UTC|UTC|+00:00|Z");
        assertThat(PhpDate.format("e|T|P", at(1_767_225_600L, ZoneId.of("Asia/Riyadh"))))
                .isEqualTo("Asia/Riyadh|" + jdkShortName("Asia/Riyadh", false, "+03") + "|+03:00");
        // Paris mean time, +00:09:21: offsets drop the seconds
        assertThat(PhpDate.format("e|P|O|Z", at(-2_000_000_000L, PARIS))).isEqualTo("Europe/Paris|+00:09|+0009|561");
    }

    @Test
    void escapesAndOtherCharacters() {
        assertThat(PhpDate.format("\\\\Y \\d é\\é ☃ \\", at(0, UTC))).isEqualTo("\\1970 d éé ☃ \u0000");
        assertThat(PhpDate.format("", at(0, UTC))).isEmpty();
    }

    @Test
    void clockAndCalendarLetters() {
        assertThat(PhpDate.format("g G h H a A", at(1_767_225_600L + 12 * 3600 + 5, UTC)))
                .isEqualTo("12 12 12 12 pm PM");
        assertThat(PhpDate.format("g h a", at(1_767_225_600L, UTC))).isEqualTo("12 12 am");
        assertThat(PhpDate.format("W o N w z t L S", at(1_767_225_600L, UTC))).isEqualTo("01 2026 4 4 0 31 0 st");
        assertThat(PhpDate.format("B", at(-1, UTC))).isEqualTo("041");
        ZoneId newYork = ZoneId.of("America/New_York");
        assertThat(PhpDate.format("X x o I T jS", at(1_782_864_000L, newYork))).isEqualTo("+2026 2026 2026 1 EDT 30th");
        assertThat(PhpDate.format("jS", at(1_782_864_000L - 86_400L * 29, newYork)))
                .isEqualTo("1st");
        assertThat(PhpDate.format("jS", at(1_782_864_000L - 86_400L * 19, newYork)))
                .isEqualTo("11th");
    }

    @Test
    void regionNamesComeFromTheJdk() {
        // the JDK's names, where the IANA data PHP reads has MSD and PMT (README D8)
        long moscowSummer1990 = 646_790_400L; // 1990-07-01
        assertThat(PhpDate.format("T", at(moscowSummer1990, ZoneId.of("Europe/Moscow"))))
                .isEqualTo(jdkShortName("Europe/Moscow", true, "+04"));
        long paris1900 = -2_208_988_800L; // 1900-01-01
        assertThat(PhpDate.format("T", at(paris1900, PARIS))).isEqualTo("LMT");
        assertThat(PhpDate.format("T", at(1_782_864_000L, ZoneId.of("Etc/GMT+5"))))
                .isEqualTo("-05");
    }

    @Test
    void leapYearsAreTestedOnTheYearCutTo32Bits() {
        SiteZone utc = SiteZone.of(ZoneOffset.UTC);
        assertThat(PhpDate.format("Y L", -4_753_393_794_365_190_618L, utc)).isEqualTo("-150629051000 1");
    }

    @Test
    void nearTheLargestTimestampChangesFallOnPhpsWeekdays() {
        // PHP places "last Sunday of March" by the weekdays of the year cut to 32 bits: a Friday here
        SiteZone paris = WpTimezone.resolve("Europe/Paris", "0");
        long change = PhpMoment.daysFromCivil(292_277_026_583L, 3, 28) * 86_400L + 3_600L;
        assertThat(PhpDate.format("Y-m-d D H:i P", change, paris)).isEqualTo("292277026583-03-28 Fri 03:00 +02:00");
        assertThat(PhpDate.format("P", change - 1, paris)).isEqualTo("+01:00");
        long last = PhpMoment.daysFromCivil(292_277_026_596L, 10, 28) * 86_400L + 3_600L;
        assertThat(PhpDate.format("P T", last - 1, paris)).isEqualTo("+02:00 CEST");
        assertThat(PhpDate.format("P T", last, paris)).isEqualTo("+00:00 LMT");
    }

    /**
     * The JDK's short English name for a zone, as the library takes it; its locale data differs between JDK releases
     * (21 has "AST" and "MSD" where 25 has none and "MSK"), so the expected name is read from the running JDK.
     */
    private static String jdkShortName(String id, boolean daylight, String numeric) {
        String name = java.util.TimeZone.getTimeZone(id)
                .getDisplayName(daylight, java.util.TimeZone.SHORT, java.util.Locale.US);
        return name.startsWith("GMT+") || name.startsWith("GMT-") ? numeric : name;
    }
}
