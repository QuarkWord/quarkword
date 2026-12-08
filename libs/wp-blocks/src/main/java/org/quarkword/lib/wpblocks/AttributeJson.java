package org.quarkword.lib.wpblocks;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Attribute JSON helpers: reading it (writing it as WordPress does is {@link WordPressJson}). Locating the attribute
 * text inside a delimiter is done by {@link AttributeEnds} (first {@code }} followed by whitespace and {@code -->}).
 */
final class AttributeJson {

    /**
     * Strings, names and numbers have no length limit, as in PHP; nesting (1000) keeps Jackson's default for safety,
     * and {@link PhpJsonRules} applies PHP's stricter nesting limit.
     */
    private static final JsonFactory FACTORY = JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder()
                    .maxStringLength(Integer.MAX_VALUE)
                    .maxNameLength(Integer.MAX_VALUE)
                    .maxNumberLength(Integer.MAX_VALUE)
                    .build())
            .build();

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private AttributeJson() {}

    static ObjectNode emptyObject() {
        return NODES.objectNode();
    }

    /**
     * Parses attribute text as PHP's {@code json_decode} would; null when PHP would reject it. Numbers of any length
     * are read as PHP reads them: an integer that fits in 64 bits is an integer, any other integer and every number
     * with a fraction or exponent is the nearest double (infinite beyond the double range), so no number is held in
     * more than 64 bits. A repeated key keeps its first place and takes the last value.
     */
    static ObjectNode parseOrNull(String raw) {
        JsonNode node;
        try (JsonParser parser = FACTORY.createParser(raw)) {
            node = read(parser);
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
        return node instanceof ObjectNode o && PhpJsonRules.accepts(o) ? o : null;
    }

    /**
     * Any JSON document as a tree, its numbers read as {@link #parseOrNull} reads them.
     *
     * @throws IOException when the text is not one JSON document
     */
    static JsonNode readTree(String raw) throws IOException {
        try (JsonParser parser = FACTORY.createParser(raw)) {
            JsonNode node = read(parser);
            if (node == null) {
                throw new IOException("not one JSON document");
            }
            return node;
        }
    }

    /** One JSON document as a tree, built without recursion; null when there is none or text follows it. */
    private static JsonNode read(JsonParser parser) throws IOException {
        JsonToken token = parser.nextToken();
        if (token == null) {
            return null;
        }
        Deque<JsonNode> open = new ArrayDeque<>();
        Deque<String> names = new ArrayDeque<>();
        JsonNode root = null;
        do {
            JsonNode value;
            switch (token) {
                case START_OBJECT -> {
                    value = NODES.objectNode();
                    add(open, names, value);
                    open.push(value);
                    continue;
                }
                case START_ARRAY -> {
                    value = NODES.arrayNode();
                    add(open, names, value);
                    open.push(value);
                    continue;
                }
                case END_OBJECT, END_ARRAY -> {
                    value = open.pop();
                    if (open.isEmpty()) {
                        root = value;
                    }
                    continue;
                }
                case FIELD_NAME -> {
                    names.push(parser.currentName());
                    continue;
                }
                case VALUE_STRING -> value = NODES.textNode(parser.getText());
                case VALUE_NUMBER_INT -> value = integer(parser);
                case VALUE_NUMBER_FLOAT -> value = NODES.numberNode(Double.parseDouble(parser.getText()));
                case VALUE_TRUE -> value = NODES.booleanNode(true);
                case VALUE_FALSE -> value = NODES.booleanNode(false);
                case VALUE_NULL -> value = NODES.nullNode();
                default -> throw new IOException("unexpected " + token);
            }
            if (open.isEmpty()) {
                root = value;
            } else {
                add(open, names, value);
            }
        } while (root == null && (token = parser.nextToken()) != null);
        return root != null && parser.nextToken() == null ? root : null;
    }

    /** An integer as PHP reads it: an int or long when it fits, otherwise the nearest double. */
    private static JsonNode integer(JsonParser parser) throws IOException {
        return switch (parser.getNumberType()) {
            case INT -> NODES.numberNode(parser.getIntValue());
            case LONG -> NODES.numberNode(parser.getLongValue());
            // the digits as text: no 64-bit overflow, and no big integer is built from a long number
            default -> NODES.numberNode(Double.parseDouble(parser.getText()));
        };
    }

    private static void add(Deque<JsonNode> open, Deque<String> names, JsonNode value) {
        JsonNode parent = open.peek();
        if (parent instanceof ObjectNode object) {
            object.replace(names.pop(), value);
        } else if (parent instanceof ArrayNode array) {
            array.add(value);
        }
    }
}
