package org.quarkword.lib.wprestschema;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Values and schemas nested as deep as Jackson's default parser reads (1,000 levels) are validated and sanitized on a
 * thread with a 1 MB stack, with WordPress's answers (php on the 7.1.3 tree): the walk keeps its own stack, so the
 * depth never reaches the Java stack. Sanitized values are pinned as the sanitize driver's line count and the start of
 * their SHA-256, as in {@link HostileInputTest}.
 */
class DeepNestingTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final int DEPTH = 1_000;

    /** Map nesting stays within 1,000 JSON levels for the schema, which takes two per level. */
    private static final int MAP_DEPTH = 499;

    @Test
    void deepListsAgainstDeepItems() throws Exception {
        String param = "p" + "[0]".repeat(DEPTH);
        onSmallStack(() -> {
            assertThat(RestSchema.validate(nested(DEPTH, NODES.textNode("1")), items(DEPTH), "p"))
                    .isEmpty();
            assertThat(answer(RestSchema.validate(nested(DEPTH, NODES.textNode("x")), items(DEPTH), "p")))
                    .isEqualTo(new Expected(
                            "rest_invalid_type", param + " is not of type integer.", "{\"param\":\"" + param + "\"}"));
            assertThat(summary(RestSchema.sanitize(nested(DEPTH, NODES.textNode("1")), items(DEPTH), "p")))
                    .isEqualTo("1001 5a21e54e3f7b70b0");
            assertThat(summary(RestSchema.sanitize(nested(DEPTH, NODES.textNode("x")), items(DEPTH), "p")))
                    .isEqualTo("1001 90da164552325446");
            // a deep schema with a shallow value
            assertThat(RestSchema.validate(NODES.arrayNode(), items(DEPTH), "p"))
                    .isEmpty();
            assertThat(summary(RestSchema.sanitize(NODES.arrayNode(), items(DEPTH), "p")))
                    .isEqualTo("1 03f79d04c0db9698");
        });
    }

    @Test
    void deepMapsAgainstDeepProperties() throws Exception {
        String param = "p" + "[a]".repeat(MAP_DEPTH);
        onSmallStack(() -> {
            assertThat(RestSchema.validate(objects(MAP_DEPTH, "1"), properties(MAP_DEPTH), "p"))
                    .isEmpty();
            assertThat(answer(RestSchema.validate(objects(MAP_DEPTH, "x"), properties(MAP_DEPTH), "p")))
                    .isEqualTo(new Expected(
                            "rest_invalid_type", param + " is not of type integer.", "{\"param\":\"" + param + "\"}"));
            assertThat(summary(RestSchema.sanitize(objects(MAP_DEPTH, "1"), properties(MAP_DEPTH), "p")))
                    .isEqualTo("500 ef6e6bfe84ec930b");
            assertThat(summary(RestSchema.sanitize(objects(MAP_DEPTH, "x"), properties(MAP_DEPTH), "p")))
                    .isEqualTo("500 8b94250eaec10bb3");
        });
    }

    @Test
    void deepAnyOf() throws Exception {
        String reason =
                "p does not match the expected format. Reason: ".repeat(MAP_DEPTH) + "p is not of type integer.";
        onSmallStack(() -> {
            assertThat(RestSchema.validate(NODES.textNode("7"), anyOf(MAP_DEPTH), "p"))
                    .isEmpty();
            assertThat(answer(RestSchema.validate(NODES.textNode("x"), anyOf(MAP_DEPTH), "p")))
                    .isEqualTo(new Expected("rest_no_matching_schema", reason, "{\"position\":0}"));
            assertThat(summary(RestSchema.sanitize(NODES.textNode("7"), anyOf(MAP_DEPTH), "p")))
                    .isEqualTo("1 18d12e14faa61548");
            Sanitized refused = RestSchema.sanitize(NODES.textNode("x"), anyOf(MAP_DEPTH), "p");
            assertThat(answer(refused.error()))
                    .isEqualTo(new Expected("rest_no_matching_schema", reason, "{\"position\":0}"));
        });
    }

    @Test
    void deepItemsComparedForUniquenessAndEnums() throws Exception {
        onSmallStack(() -> {
            ArrayNode twice = NODES.arrayNode()
                    .add(nested(DEPTH - 1, NODES.numberNode(1)))
                    .add(nested(DEPTH - 1, NODES.numberNode(1)));
            ObjectNode unique = NODES.objectNode().put("type", "array").put("uniqueItems", true);
            assertThat(answer(RestSchema.validate(twice, unique, "p")))
                    .isEqualTo(new Expected("rest_duplicate_items", "p has duplicate items.", null));
            assertThat(answer(RestSchema.sanitize(twice, unique, "p").error()))
                    .isEqualTo(new Expected("rest_duplicate_items", "p has duplicate items.", null));
            ObjectNode allowed = NODES.objectNode();
            allowed.putArray("enum").add(nested(DEPTH, NODES.numberNode(1)));
            assertThat(RestSchema.validate(nested(DEPTH, NODES.numberNode(1)), allowed, "p"))
                    .isEmpty();
            assertThat(summary(RestSchema.sanitize(nested(DEPTH, NODES.numberNode(1)), allowed, "p")))
                    .isEqualTo("1001 5a21e54e3f7b70b0");
        });
    }

    record Expected(String code, String message, String data) {}

    private static Expected answer(Optional<SchemaError> error) {
        SchemaError e = error.orElseThrow();
        return new Expected(
                e.code(), e.message(), e.data() == null ? null : e.data().toString());
    }

    /** The sanitize driver's line count and the start of the lines' SHA-256. */
    private static String summary(Sanitized sanitized) {
        assertThat(sanitized.error()).isEmpty();
        ArrayNode lines = NODES.arrayNode();
        Functions.flat(sanitized.value(), 0, "-", lines);
        List<String> texts = new ArrayList<>();
        lines.forEach(line -> texts.add(line.textValue()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("\n", texts).getBytes(StandardCharsets.UTF_8));
            return texts.size() + " " + HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Runs the checks on a thread with a 1 MB stack and rethrows what failed there. */
    private static void onSmallStack(Runnable checks) throws Exception {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(
                null,
                () -> {
                    try {
                        checks.run();
                    } catch (Throwable t) {
                        failure.set(t);
                    }
                },
                "t",
                1L << 20);
        thread.start();
        thread.join();
        if (failure.get() instanceof Error error) {
            throw error;
        }
        if (failure.get() instanceof Exception exception) {
            throw exception;
        }
    }

    private static JsonNode nested(int depth, JsonNode leaf) {
        JsonNode value = leaf;
        for (int i = 0; i < depth; i++) {
            value = NODES.arrayNode().add(value);
        }
        return value;
    }

    private static ObjectNode items(int depth) {
        ObjectNode schema = NODES.objectNode().put("type", "integer");
        for (int i = 0; i < depth; i++) {
            ObjectNode outer = NODES.objectNode().put("type", "array");
            outer.set("items", schema);
            schema = outer;
        }
        return schema;
    }

    private static JsonNode objects(int depth, String leaf) {
        JsonNode value = NODES.textNode(leaf);
        for (int i = 0; i < depth; i++) {
            ObjectNode outer = NODES.objectNode();
            outer.set("a", value);
            value = outer;
        }
        return value;
    }

    private static ObjectNode properties(int depth) {
        ObjectNode schema = NODES.objectNode().put("type", "integer");
        for (int i = 0; i < depth; i++) {
            ObjectNode outer = NODES.objectNode().put("type", "object");
            outer.putObject("properties").set("a", schema);
            schema = outer;
        }
        return schema;
    }

    private static ObjectNode anyOf(int depth) {
        ObjectNode schema = NODES.objectNode().put("type", "integer");
        for (int i = 0; i < depth; i++) {
            ObjectNode outer = NODES.objectNode();
            outer.putArray("anyOf").add(schema);
            schema = outer;
        }
        return schema;
    }
}
