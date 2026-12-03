package org.quarkword.lib.wprestschema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Large and deep values and schemas ({@link HostileCases}, also compared with WordPress by the parity tier): each
 * answer within 10 s and an allocation of at most {@code 200 × size + 10 MB}, with WordPress's exact answer.
 */
class HostileInputTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    /** Runs {@code work} under the time limit and bounds what it allocates on its own thread by {@code size}. */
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

    /** WordPress's answers (php on the 7.1.3 tree), as {@link Functions#answer} writes them. */
    static Map<String, String> wordPress() {
        String deep = "p" + "[0]".repeat(HostileCases.DEPTH);
        String deepObject = "p" + "[a]".repeat(HostileCases.DEPTH);
        String enumList =
                IntStream.range(0, 100_000).mapToObj(Integer::toString).collect(Collectors.joining(", "));
        int last = enumList.lastIndexOf(", ");
        enumList = enumList.substring(0, last) + ", and " + enumList.substring(last + 2);
        String titles = IntStream.range(0, 1_000).mapToObj(i -> "T" + i).collect(Collectors.joining(", "));
        int lastTitle = titles.lastIndexOf(", ");
        titles = titles.substring(0, lastTitle) + ", and " + titles.substring(lastTitle + 2);
        return Map.ofEntries(
                Map.entry("big-string-hex", error("rest_invalid_hex_color", "Invalid hex color.")),
                Map.entry("big-string-too-long", error("rest_too_long", "p must be at most 999,999 characters long.")),
                Map.entry("big-string-enum", "true"),
                Map.entry("big-integer-string", error("rest_not_in_enum", "p is not 9223372036854775807.")),
                Map.entry("big-number-string", error("rest_out_of_bounds", "p must be less than or equal to 0")),
                Map.entry("big-list-unique", "true"),
                Map.entry("big-list-duplicate", error("rest_duplicate_items", "p has duplicate items.")),
                Map.entry("big-scalar-list", error("rest_duplicate_items", "p has duplicate items.")),
                Map.entry("big-object", "true"),
                Map.entry("big-enum", error("rest_not_in_enum", "p is not one of " + enumList + ".")),
                Map.entry("deep-valid", "true"),
                Map.entry(
                        "deep-invalid",
                        "{\"code\":\"rest_invalid_type\",\"message\":\"" + deep + " is not of type integer.\","
                                + "\"data\":{\"param\":\"" + deep + "\"}}"),
                Map.entry(
                        "deep-objects",
                        "{\"code\":\"rest_invalid_type\",\"message\":\"" + deepObject + " is not of type integer.\","
                                + "\"data\":{\"param\":\"" + deepObject + "\"}}"),
                Map.entry("wide-any-of", error("rest_no_matching_schema", "p is not a valid " + titles + ".")),
                Map.entry("deep-any-of-enum", "true"));
    }

    private static String error(String code, String message) {
        return "{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}";
    }

    @Test
    void largeAndDeepInputsAreBoundedWithWordPressesAnswers() {
        Map<String, String> expected = wordPress();
        List<String> ids = new ArrayList<>();
        for (HostileCases.Hostile c : HostileCases.all()) {
            ids.add(c.id());
            JsonNode value = Functions.parse(c.value());
            JsonNode schema = Functions.parse(c.schema());
            long size = c.value().length() + c.schema().length();
            String answer = bounded(
                    c.id(),
                    size,
                    () -> Functions.answer(RestSchema.validate(value, schema, "p"))
                            .toString());
            assertThat(answer).as(c.id()).isEqualTo(expected.get(c.id()));
        }
        assertThat(ids).containsExactlyInAnyOrderElementsOf(expected.keySet());
    }

    /**
     * WordPress's sanitizing answers for the same inputs (php on the 7.1.3 tree): the error code, or the number of
     * lines of the sanitize driver's flattened value and the start of their SHA-256.
     */
    static Map<String, String> wordPressSanitized() {
        return Map.ofEntries(
                Map.entry("big-string-hex", "1 9a53640a8186d394"),
                Map.entry("big-string-too-long", "1 45e56fd89e663731"),
                Map.entry("big-string-enum", "1 45e56fd89e663731"),
                Map.entry("big-integer-string", "1 af86cd83d3065149"),
                Map.entry("big-number-string", "1 0cbd4ad104bf7194"),
                Map.entry("big-list-unique", "100001 32d0f44b4bfe9107"),
                Map.entry("big-list-duplicate", "error rest_duplicate_items"),
                Map.entry("big-scalar-list", "error rest_duplicate_items"),
                Map.entry("big-object", "100001 2f3503bc8649fb6e"),
                Map.entry("big-enum", "1 fe6ec5f543eb7321"),
                Map.entry("deep-valid", "501 9f59089fc9a0eb52"),
                Map.entry("deep-invalid", "501 e33cd034b9a5e5c9"),
                Map.entry("deep-objects", "501 42205736e842a11c"),
                Map.entry("wide-any-of", "error rest_no_matching_schema"),
                Map.entry("deep-any-of-enum", "1 1d0752583d7ed785"));
    }

    @Test
    void sanitizingLargeAndDeepInputsIsBoundedWithWordPressesAnswers() throws Exception {
        Map<String, String> expected = wordPressSanitized();
        List<String> ids = new ArrayList<>();
        for (HostileCases.Hostile c : HostileCases.all()) {
            ids.add(c.id());
            JsonNode value = Functions.parse(c.value());
            JsonNode schema = Functions.parse(c.schema());
            long size = c.value().length() + c.schema().length();
            Sanitized answer = bounded(c.id(), size, () -> RestSchema.sanitize(value, schema, "p"));
            String summary;
            if (answer.isError()) {
                summary = "error " + answer.error().get().code();
            } else {
                ArrayNode lines = JsonNodeFactory.instance.arrayNode();
                Functions.flat(answer.value(), 0, "-", lines);
                List<String> texts = new ArrayList<>();
                lines.forEach(line -> texts.add(line.textValue()));
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(String.join("\n", texts).getBytes(StandardCharsets.UTF_8));
                summary = texts.size() + " " + HexFormat.of().formatHex(digest).substring(0, 16);
            }
            assertThat(summary).as(c.id()).isEqualTo(expected.get(c.id()));
        }
        assertThat(ids).containsExactlyInAnyOrderElementsOf(expected.keySet());
    }
}
