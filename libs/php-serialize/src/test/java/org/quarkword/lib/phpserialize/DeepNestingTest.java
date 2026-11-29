package org.quarkword.lib.phpserialize;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Nesting depth is bounded by memory, not the stack: a 1,024-deep block tree (lib-wp-blocks's parser allows 1,024
 * levels) serializes and reads back on a 1 MB thread stack, in linear time and memory. The expected bytes are what
 * PHP 8.4's serialize() writes for the same values (also checked by the wp-parity case write/depth-1024).
 */
class DeepNestingTest {

    static final int DEPTH = 1024;
    static final int SIBLINGS = 10_000;
    static final long ONE_MEGABYTE = 1024 * 1024;
    private static final Duration LIMIT = Duration.ofSeconds(10);

    @Test
    void writesAndReadsOneThousandLevelsOnAOneMegabyteStack() throws Exception {
        PhpValue deep = new PhpInt(1);
        for (int i = 0; i < DEPTH; i++) {
            deep = PhpArray.of(deep);
        }
        String expected = "a:1:{i:0;".repeat(DEPTH) + "i:1;" + "}".repeat(DEPTH);
        PhpValue value = deep;

        byte[] written =
                onSmallStack("serialize depth " + DEPTH, expected.length(), () -> PhpSerialize.serialize(value));
        assertThat(new String(written, ISO_8859_1)).isEqualTo(expected);
        assertThat(onSmallStack(
                        "serializeToString depth " + DEPTH,
                        expected.length(),
                        () -> PhpSerialize.serializeToString(value)))
                .isEqualTo(expected);

        ParseOptions opts = ParseOptions.DEFAULTS.withMaxDepth(DEPTH);
        PhpValue read =
                onSmallStack("parse depth " + DEPTH, expected.length(), () -> PhpSerialize.parse(written, opts));
        assertThat(onSmallStack(
                        "reserialize depth " + DEPTH, expected.length(), () -> PhpSerialize.serializeToString(read)))
                .isEqualTo(expected);
        PhpValue cursor = read;
        for (int i = 0; i < DEPTH; i++) {
            assertThat(cursor).isInstanceOf(PhpArray.class);
            assertThat(((PhpArray) cursor).size()).isEqualTo(1);
            cursor = ((PhpArray) cursor).get(0);
        }
        assertThat(cursor).isEqualTo(new PhpInt(1));
    }

    @Test
    void writesAndReadsTenThousandSiblingsOnAOneMegabyteStack() throws Exception {
        PhpArray.Builder builder = PhpArray.builder();
        StringBuilder expected = new StringBuilder("a:" + SIBLINGS + ":{");
        for (int i = 0; i < SIBLINGS; i++) {
            builder.add(PhpArray.of(new PhpInt(i)));
            expected.append("i:").append(i).append(";a:1:{i:0;i:").append(i).append(";}");
        }
        expected.append('}');
        PhpValue value = builder.build();

        byte[] written = onSmallStack(
                "serialize " + SIBLINGS + " siblings", expected.length(), () -> PhpSerialize.serialize(value));
        assertThat(new String(written, ISO_8859_1)).isEqualTo(expected.toString());
        PhpValue read =
                onSmallStack("parse " + SIBLINGS + " siblings", expected.length(), () -> PhpSerialize.parse(written));
        assertThat(read).isEqualTo(value);
    }

    /**
     * Runs {@code work} on a thread with a 1 MB stack under the time limit; any failure on that thread fails the
     * test. Allocation on that thread is bounded by the output's {@code size} in bytes, as the hostile-input tests
     * of lib-wp-html bound theirs.
     */
    static <T> T onSmallStack(String label, long size, Supplier<T> work) {
        Object[] result = new Object[1];
        Throwable[] failure = new Throwable[1];
        long[] allocated = new long[1];
        Thread t = new Thread(
                null,
                () -> {
                    var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
                    long before = threads.getCurrentThreadAllocatedBytes();
                    try {
                        result[0] = work.get();
                    } catch (Throwable e) {
                        failure[0] = e;
                    }
                    allocated[0] = threads.getCurrentThreadAllocatedBytes() - before;
                },
                "one-megabyte-stack",
                ONE_MEGABYTE);
        assertTimeoutPreemptively(LIMIT, () -> {
            t.start();
            t.join();
        });
        if (failure[0] != null) {
            throw new AssertionError(label + " failed on a 1 MB stack: " + failure[0], failure[0]);
        }
        assertThat(allocated[0])
                .as("bytes allocated for %s (%d output bytes)", label, size)
                .isLessThan(200L * size + 10_000_000L);
        @SuppressWarnings("unchecked")
        T value = (T) result[0];
        return value;
    }
}
