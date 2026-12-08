package org.quarkword.lib.wpblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Attribute numbers of any length are read as PHP's {@code json_decode} reads them: an integer that fits in 64 bits
 * stays an integer, any other integer and every fraction or exponent becomes the nearest double, infinite beyond the
 * double range. The expected values were recorded from {@code json_decode} in php 8.4.
 */
class LongNumberTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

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

    private static JsonNode number(String json) {
        List<Block> blocks = WpBlocks.parse("<!-- wp:a {\"n\":" + json + "} /-->");
        assertThat(blocks).hasSize(1);
        assertThat(blocks.get(0).attributesValid()).as("attributes of %s", json).isTrue();
        return blocks.get(0).attributes().get("n");
    }

    private static void assertDouble(JsonNode n, double expected) {
        assertThat(n.isDouble()).as("%s is a double", n).isTrue();
        assertThat(Double.doubleToRawLongBits(n.doubleValue())).isEqualTo(Double.doubleToRawLongBits(expected));
    }

    @Test
    void anIntegerOfOneThousandAndOneDigitsIsInfinite() {
        assertDouble(number("1" + "0".repeat(1000)), Double.POSITIVE_INFINITY);
        assertDouble(number("-1" + "0".repeat(1000)), Double.NEGATIVE_INFINITY);
    }

    @Test
    void anExponentBeyondTheDoubleRangeIsInfinite() {
        assertDouble(number("1e400"), Double.POSITIVE_INFINITY);
        assertDouble(number("1e-400"), 0.0);
    }

    @Test
    void aLongNegativeFractionIsNegativeInfinity() {
        assertDouble(number("-" + "9".repeat(2000) + ".5"), Double.NEGATIVE_INFINITY);
        assertDouble(number("-1" + "0".repeat(1999) + ".5"), Double.NEGATIVE_INFINITY);
    }

    @Test
    void aFractionOfFiveThousandDigitsIsTheNearestDouble() {
        assertDouble(number("0." + "3".repeat(5000)), Double.longBitsToDouble(0x3fd5555555555555L));
        assertDouble(number("0." + "0".repeat(4999) + "1"), 0.0);
        assertDouble(number("0." + "0".repeat(1200)), 0.0);
        assertDouble(number("1" + "0".repeat(400) + "e-400"), 1.0);
    }

    @Test
    void longExponentsAreRead() {
        assertDouble(number("1e" + "0".repeat(1500) + "1"), 10.0);
        assertDouble(number("1e-" + "0".repeat(1500) + "1"), 0.1);
    }

    @Test
    void integersBeyondSixtyFourBitsBecomeDoubles() {
        assertDouble(number("12345678901234567890"), 1.2345678901234567e19);
        assertDouble(number("9223372036854775808"), 9.223372036854775808e18);
        assertDouble(number("-9223372036854775809"), -9.223372036854775808e18);
        assertThat(number("9223372036854775807").isLong()).isTrue();
        assertThat(number("9223372036854775807").longValue()).isEqualTo(Long.MAX_VALUE);
        assertThat(number("-9223372036854775808").longValue()).isEqualTo(Long.MIN_VALUE);
        assertThat(number("-0").isInt()).isTrue();
        assertThat(number("-0").intValue()).isZero();
        assertDouble(number("-0.0"), -0.0);
    }

    @Test
    void aBigIntegerIsWrittenBackAsWordPressWritesTheFloat() {
        List<Block> blocks = WpBlocks.parse("<!-- wp:a {\"n\":12345678901234567890,\"m\":9223372036854775808} /-->");
        assertThat(WpBlocks.serializeCanonical(blocks))
                .isEqualTo("<!-- wp:a {\"n\":1.2345678901234567e+19,\"m\":9.223372036854776e+18} /-->");
    }

    @Test
    void aSixteenMegabyteNumberIsBounded() {
        int digits = 16 * 1024 * 1024;
        for (String text : List.of(
                "1" + "0".repeat(digits),
                "-0." + "3".repeat(digits),
                "1e" + "0".repeat(digits) + "1",
                "1" + "0".repeat(digits / 2) + "." + "0".repeat(digits / 2))) {
            String raw = "{\"n\":" + text + "}";
            ObjectNode parsed = bounded("a number", raw.length(), () -> AttributeJson.parseOrNull(raw));
            assertThat(parsed).isNotNull();
            assertThat(parsed.get("n").isDouble()).isTrue();
        }
    }

    @Test
    void manyLongNumbersAreBounded() {
        String item = "1" + "0".repeat(1000) + ",0." + "5".repeat(1000) + ",";
        String raw = "{\"n\":[" + item.repeat(4000) + "1]}";
        ObjectNode parsed = bounded("many numbers", raw.length(), () -> AttributeJson.parseOrNull(raw));
        assertThat(parsed).isNotNull();
        assertThat(parsed.get("n")).hasSize(8001);
    }
}
