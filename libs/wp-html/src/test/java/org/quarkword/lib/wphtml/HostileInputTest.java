package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpkses.HtmlDecoder;
import org.quarkword.lib.wpkses.Kses;

class HostileInputTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    /**
     * Runs {@code work} under the time limit and bounds what it allocates on its own thread by the input's
     * {@code size} (characters; a JSON input passes its character count).
     */
    static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    // Task 1: lib-wp-kses's esc_url and decoder, which the processor uses; also the kses parity cases
    // m3e-escurl-amps-1mb, m3e-escurl-breaks-1mb, m3e-decode-text-amps-5mb and m3e-decode-attribute-notin-1mb
    @Test
    void escUrlAndDecoderAreLinear() {
        Kses kses = Kses.wordPress();
        String amps = "http://e.com/" + "a&".repeat(500_000);
        assertThat(bounded("esc_url amps", amps.length(), () -> kses.escUrl(amps)))
                .isEqualTo("http://e.com/" + "a&#038;".repeat(500_000));
        // removing each %0d forms another one: WordPress's answer is the bare host
        String breaks = "http://e.com/" + "%0%0dd".repeat(200_000);
        assertThat(bounded("esc_url nested breaks", breaks.length(), () -> kses.escUrl(breaks)))
                .isEqualTo("http://e.com/");
        String entities = "&amp;".repeat(1_000_000);
        assertThat(bounded("decode_text", entities.length(), () -> HtmlDecoder.decodeText(entities)))
                .isEqualTo("&".repeat(1_000_000));
        // WordPress's answer: the legacy "&not" before a letter stays as it is in an attribute
        String notin = "&notin".repeat(200_000);
        assertThat(bounded("decode_attribute", notin.length(), () -> HtmlDecoder.decodeAttribute(notin)))
                .isEqualTo(notin);
    }
}
