package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.lib.wpinteractivity.StoreTest.NODES;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Large and deep values: every entry point stays linear and within its time and allocation bounds. */
class HostileInputTest {

    /** At least eight times the slowest case measured here, rounded up to whole seconds. */
    static final Duration LIMIT = Duration.ofSeconds(10);

    /**
     * Runs {@code work} under the time limit and bounds what it allocates on its own thread by the characters of its
     * input and of its output (processing can write more than it reads).
     */
    static <T> T bounded(String label, long input, long output, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d + %d chars)", label, input, output)
                    .isLessThan(200L * (input + output) + 10_000_000L);
            return result;
        });
    }

    @Test
    void mergingOncePerBlockIsLinear() {
        // a block writing one key per instance, 100,000 times, into one namespace
        int blocks = 100_000;
        Interactivity api = StoreTest.api();
        Optional<String> body = bounded("100,000 merges", 30L * blocks, 30L * blocks, () -> {
            for (int i = 0; i < blocks; i++) {
                ObjectNode node = NODES.objectNode();
                node.putObject("metadata").put("id" + i, i);
                api.mergeState("core/image", node);
                api.mergeConfig("core/image", (ObjectNode) NODES.objectNode().put("label", "x"));
            }
            return api.clientDataJson();
        });
        assertThat(body.orElseThrow()).startsWith("{\"config\":{\"core/image\":{\"label\":\"x\"}},\"state\":");
        assertThat(api.stateValue("core/image", "metadata", "id99999")).contains(NODES.numberNode(99_999));
    }

    @Test
    void wideAndLongValuesAreLinear() {
        // 200,000 list items merged by index over 200,000 others, and a 4 MiB string through the client data
        int items = 200_000;
        ArrayNode first = NODES.arrayNode();
        ArrayNode second = NODES.arrayNode();
        for (int i = 0; i < items; i++) {
            first.add(i);
            second.add(NODES.arrayNode().add(i));
        }
        String text = "</script>".repeat(1 << 19);
        Interactivity api = StoreTest.api();
        Optional<String> body = bounded(
                "wide lists and a long string", 20L * items + text.length(), 7L * text.length() + 20L * items, () -> {
                    api.mergeState("qw", NODES.objectNode().set("l", first));
                    api.mergeState("qw", NODES.objectNode().set("l", second));
                    api.state("qw", (ObjectNode) NODES.objectNode().put("s", text));
                    return api.clientDataJson();
                });
        assertThat(body.orElseThrow()).endsWith("\\u003C/script\\u003E\"}}}").doesNotContain("</script");
        assertThat(api.stateValue("qw", "l", "199999", "0")).contains(NODES.numberNode(199_999));
    }
}
