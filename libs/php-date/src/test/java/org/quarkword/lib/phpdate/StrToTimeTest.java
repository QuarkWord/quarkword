package org.quarkword.lib.phpdate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** Values recorded from PHP 8.4's {@code strtotime} with the default zone UTC, as WordPress sets it. */
class StrToTimeTest {

    @Test
    void formsOfThePhpCheck() {
        Map<String, Long> read = new LinkedHashMap<>();
        read.put("2020-05-06T07:08:09+02:00", 1_588_741_689L);
        read.put("2020-01-01T00:00:00Z", 1_577_836_800L);
        read.put("2024-05-14T09:47:00.000Z", 1_715_680_020L);
        read.put("2026-03-04 05:06:07", 1_772_600_767L);
        read.put("2026-03-04", 1_772_582_400L);
        read.put("2026-03-04T05:06:07", 1_772_600_767L);
        read.put("20260304T050607", 1_772_600_767L);
        read.put("2026-03-04T05:06:07+0530", 1_772_580_967L);
        read.put("2026-03-04T05:06", 1_772_600_760L);
        read.put("2026-02-30", 1_772_409_600L);
        read.put("@123", 123L);
        read.forEach((text, epoch) -> assertThat(StrToTime.parse(text)).as(text).hasValue(epoch));

        for (String text : List.of("\"><script>", "0", "", "tomorrow")) {
            assertThat(StrToTime.parse(text)).as(text).isEmpty();
        }
    }

    @Test
    void rangesRollOverAsPhpRollsThem() {
        Map<String, Long> read = new LinkedHashMap<>();
        read.put("2026-00-10", 1_765_324_800L);
        read.put("2026-03-00", 1_772_236_800L);
        read.put("2026-03-04T24:00:00", 1_772_668_800L);
        read.put("2026-03-04T24:30:00", 1_772_670_600L);
        read.put("2026-03-04T05:06:60", 1_772_600_820L);
        read.put("0000-00-00 00:00:00", -62_169_984_000L);
        read.put("2026-02-31T24:00:00", 1_772_582_400L);
        read.put("20260230T000000", 1_772_409_600L);
        read.forEach((text, epoch) -> assertThat(StrToTime.parse(text)).as(text).hasValue(epoch));

        List<String> refused = List.of(
                "2026-13-01",
                "2026-03-32",
                "2026-03-04T05:60:00",
                "2026-03-04T05:06:61",
                "2026-02-30T25:00:00",
                "20261301T000000",
                "20260304T050661",
                "2026-03-04T05:06:07+25:00",
                "2026-03-04T05:06:07+12:60");
        refused.forEach(text -> assertThat(StrToTime.parse(text)).as(text).isEmpty());
    }

    @Test
    void theCheapFormsPhpAlsoReads() {
        Map<String, Long> read = new LinkedHashMap<>();
        read.put("2026-03-04T05:06:07+05", 1_772_582_767L);
        read.put("2026-03-04T05:06:07+1", 1_772_597_167L);
        read.put("2026-03-04T05:06:07 +01:00", 1_772_597_167L);
        read.put("2026-03-04T05:06:07\t+01:00", 1_772_597_167L);
        read.put("2026-03-04T05:06:07 Z", 1_772_600_767L);
        read.put("2026-03-04T05:06:07z", 1_772_600_767L);
        read.put("2026-03-04t05:06:07", 1_772_600_767L);
        read.put("  2026-03-04  ", 1_772_582_400L);
        read.put("\t2026-03-04\n", 1_772_582_400L);
        read.put("2026-03-04  05:06:07", 1_772_600_767L);
        read.put("2026-03-04T05:06:07.", 1_772_600_767L);
        read.put("2026-03-04T05:06:07+24:59", 1_772_510_827L);
        read.put("2026-03-04T05:06:07-0", 1_772_600_767L);
        read.put("2026-03-04T05:06:07+5:30", 1_772_580_967L);
        read.put("2026-03-04+01:00", 1_772_578_800L);
        read.put("2026-03-04 -1", 1_772_586_000L);
        read.put("20260304t050607", 1_772_600_767L);
        read.put("20260304T0506", 1_772_600_760L);
        read.put("20260304T050607 +01:00", 1_772_597_167L);
        read.put("@-5", -5L);
        read.put("@1.5", 1L);
        read.put("@-1.5", -2L);
        read.put("@-1.0", -1L);
        read.put("@1.999999", 1L);
        read.put(" @-3.25 ", -4L);
        read.put("@9223372036854775807", Long.MAX_VALUE);
        read.put("@-9223372036854775808", Long.MIN_VALUE);
        read.put("@" + "0".repeat(23) + "5", 5L);
        read.put("@-" + "0".repeat(23) + "5", -5L);
        read.forEach((text, epoch) -> assertThat(StrToTime.parse(text)).as(text).hasValue(epoch));

        List<String> refused = List.of(
                "@1.9999999",
                "@1.",
                "@+5",
                "@ 5",
                "@9223372036854775808",
                "@" + "0".repeat(24) + "5",
                "@-" + "0".repeat(24) + "5.5",
                "2026-03-04T05:06:07,5",
                "20260304T050607.5",
                "2026-03-04T05:06:07+",
                "2026-03-04T05:06:07<");
        refused.forEach(text -> assertThat(StrToTime.parse(text)).as(text).isEmpty());
    }

    /** Forms PHP reads that this reader leaves out (README D13): each gives no time. */
    @Test
    void formsLeftToPhp() {
        List<String> left = List.of(
                "tomorrow",
                "+1 day",
                "now",
                "2026-03-04 05:06:07 CET",
                "2026-03-04 05:06:07EST",
                "2026-03-04 05:06:07 GMT+2",
                "2026-3-4",
                "2026-03-04 5:06:07",
                "20260304",
                "2026-03-04T05",
                "99999-01-01",
                "2026-03-04 ",
                "x".repeat(StrToTime.MAX_LENGTH + 1));
        left.forEach(text -> assertThat(StrToTime.parse(text)).as(text).isEmpty());
    }

    @Test
    void hostileTextIsBounded() {
        String huge = "2026-03-04T05:06:07" + "0".repeat(1_000_000);
        OptionalLong result = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            OptionalLong parsed = StrToTime.parse(huge);
            assertThat(threads.getCurrentThreadAllocatedBytes() - before)
                    .as("bytes allocated")
                    .isLessThan(10_000L);
            return parsed;
        });
        assertThat(result).isEmpty();
    }
}
