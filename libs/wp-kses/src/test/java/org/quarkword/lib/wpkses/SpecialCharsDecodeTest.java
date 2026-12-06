package org.quarkword.lib.wpkses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Expected values are WordPress 7.1.3's {@code wp_specialchars_decode($text, ENT_QUOTES)}. */
class SpecialCharsDecodeTest {

    @Test
    void decodesTheFiveOnly() {
        assertThat(Kses.specialCharsDecode("Alice &amp; Co &lt;b&gt; &quot;q&quot; &#039;s &nbsp; &amp;amp;"))
                .isEqualTo("Alice & Co <b> \"q\" 's &nbsp; &amp;");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "&#39;|'",
                "&#x27;|'",
                "&#X27;|'",
                "&#0039;|'",
                "&#x0027;|'",
                "&#X0027;|'",
                "&#34;|\"",
                "&#034;|\"",
                "&#x22;|\"",
                "&#X22;|\"",
                "&#0000034;|\"",
                "&#38;|&",
                "&#038;|&",
                "&#x26;|&",
                "&#X0026;|&",
                "&#60;|<",
                "&#00060;|<",
                "&#62;|>",
                "&#000062;|>",
                "&#39;x|'x",
                "&#39;;|';",
                "&#039;&#039;|''",
            })
    void decodesNumericReferencesWithAnyLeadingZeros(String in, String out) {
        assertThat(Kses.specialCharsDecode(in)).isEqualTo(out);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "&#x3c;", "&#x3C;", "&#X3C;", "&#x3e;", "&#X3E;", "&AMP;", "&Amp;", "&LT;", "&QUOT;", "&apos;", "&#39",
                "&amp", "&#0;", "&#x;", "&#;", "&quot", "&#039", "&#x00000;", "&#x2;7;", "&#xx27;", "&#x 27;", "&#-39;",
                "&#+39;", "&#0x27;", "x",
            })
    void leavesEveryOtherReferenceAlone(String in) {
        assertThat(Kses.specialCharsDecode(in)).isEqualTo(in);
    }

    @Test
    void decodesOncePerReference() {
        assertThat(Kses.specialCharsDecode("&amp;lt;")).isEqualTo("&lt;");
        assertThat(Kses.specialCharsDecode("&#x26;lt;")).isEqualTo("&lt;");
        assertThat(Kses.specialCharsDecode("&#38;#39;")).isEqualTo("&#39;");
        assertThat(Kses.specialCharsDecode("&#x0&#039;27;")).isEqualTo("&#x0'27;");
        assertThat(Kses.specialCharsDecode("&#0&#039;;")).isEqualTo("&#0';");
        assertThat(Kses.specialCharsDecode("&#&#39;")).isEqualTo("&#'");
        assertThat(Kses.specialCharsDecode("&&amp;")).isEqualTo("&&");
        assertThat(Kses.specialCharsDecode("&lt;&gt;&LT")).isEqualTo("<>&LT");
        assertThat(Kses.specialCharsDecode("é&amp;")).isEqualTo("é&");
        assertThat(Kses.specialCharsDecode("")).isEmpty();
    }

    // ---- hostile inputs (WordPress gives the same results at 20 000 characters) ----

    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated).as("bytes allocated for %s", label).isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    @Test
    void aMillionLeadingZerosAreLinear() {
        String decimal = "&#" + "0".repeat(1_000_000) + "39;";
        assertThat(bounded("decimal zeros", decimal.length(), () -> Kses.specialCharsDecode(decimal)))
                .isEqualTo("'");
        String hex = "&#x" + "0".repeat(1_000_000) + "27;";
        assertThat(bounded("hex zeros", hex.length(), () -> Kses.specialCharsDecode(hex)))
                .isEqualTo("'");
        String unterminated = "&#0".repeat(1_000_000);
        assertThat(bounded("unterminated", unterminated.length(), () -> Kses.specialCharsDecode(unterminated)))
                .isEqualTo(unterminated);
        String amps = "&amp;".repeat(1_000_000);
        assertThat(bounded("amps", amps.length(), () -> Kses.specialCharsDecode(amps)))
                .isEqualTo("&".repeat(1_000_000));
    }
}
