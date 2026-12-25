package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Hostile input never hangs, overflows the stack or throws past the API: each entry point finishes within a time bound
 * (at least eight times the time measured on a development machine) and allocates at most 200 bytes per input
 * character plus 10 MB.
 */
class HostileInputTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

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

    // PHP's json_decode

    @Test
    void decodingIsBounded() {
        String deep = "[".repeat(1_000_000) + "]".repeat(1_000_000);
        assertThat(bounded("1,000,000 nested lists", deep.length(), () -> PhpArrays.decode(deep))
                        .error())
                .contains("Maximum stack depth exceeded");
        String deepest = "{\"a\":".repeat(510) + "[]" + "}".repeat(510);
        assertThat(bounded("511 nested containers", deepest.length(), () -> PhpArrays.decode(deepest))
                        .value())
                .isPresent();
        String big = "{\"k\":\"" + "x".repeat(4 * 1024 * 1024) + "\"}";
        assertThat(bounded("a 4 MiB string", big.length(), () -> PhpArrays.decode(big))
                        .value())
                .isPresent();
        StringBuilder keys = new StringBuilder("{");
        for (int i = 0; i < 300_000; i++) {
            keys.append(i == 0 ? "" : ",")
                    .append("\"")
                    .append(i % 1000)
                    .append("\":")
                    .append(i);
        }
        String duplicates = keys.append('}').toString();
        JsonNode value = bounded("300,000 repeated keys", duplicates.length(), () -> PhpArrays.decode(duplicates))
                .value()
                .orElseThrow();
        assertThat(value.size()).isEqualTo(1000);
        String escapes = "\"" + "\\u00e9\\ud83d\\ude00".repeat(200_000) + "\"";
        assertThat(bounded("600,000 escapes", escapes.length(), () -> PhpArrays.decode(escapes))
                        .value())
                .isPresent();
        String digits = "1" + "0".repeat(4 * 1024 * 1024);
        assertThat(bounded("a 4 MiB number", digits.length(), () -> PhpArrays.decode(digits))
                        .value()
                        .orElseThrow()
                        .doubleValue())
                .isInfinite();
    }

    // trees built in code: copies, canonical forms and migration without recursion

    @Test
    void deepTreesAreBounded() {
        ObjectNode root = NODES.objectNode();
        root.put("version", 1);
        ObjectNode custom = root.putObject("settings").putObject("custom");
        ObjectNode node = custom;
        for (int i = 0; i < 100_000; i++) {
            node = node.putObject("k");
        }
        node.put("leaf", true);
        int size = 100_000 * 8;
        JsonNode migrated = bounded("100,000 levels migrated", size, () -> ThemeJsonSchema.migrate(root, Origin.THEME));
        assertThat(migrated.path("version").intValue()).isEqualTo(3);
        JsonNode canonical = bounded("100,000 levels canonical", size, () -> PhpArrays.canonical(root));
        assertThat(canonical.path("settings").path("custom").path("k").isObject())
                .isTrue();
        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());
        JsonNode raw = bounded(
                "100,000 levels constructed",
                size,
                () -> environment.create(root, Origin.THEME).rawData());
        assertThat(raw.path("version").intValue()).isEqualTo(3);
    }
}
