package org.quarkword.theme.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.LinkedHashMap;
import java.util.Map;

/** Values a stored {@code stylesheet} option may hold that name no installed theme, by label. */
final class HostileThemeOptions {

    private static final ObjectMapper JSON = new ObjectMapper();

    private HostileThemeOptions() {}

    static Map<String, JsonNode> values() {
        Map<String, JsonNode> values = new LinkedHashMap<>();
        values.put("a number", IntNode.valueOf(5));
        values.put("a list", JSON.createArrayNode().add("qwa-block"));
        values.put("an object", JSON.createObjectNode().put("qwa-block", "qwa-block"));
        values.put("null", JsonNodeFactory.instance.nullNode());
        values.put("true", JsonNodeFactory.instance.booleanNode(true));
        values.put("empty", TextNode.valueOf(""));
        values.put("a parent path", TextNode.valueOf("../qwa-block"));
        values.put("a path", TextNode.valueOf("../x"));
        values.put("a trailing slash", TextNode.valueOf("qwa-block/"));
        values.put("upper case", TextNode.valueOf("QWA-Block"));
        values.put("not installed", TextNode.valueOf("qwa-gone"));
        values.put("a group member without its group", TextNode.valueOf("qwa-nestedchild"));
        values.put("a group directory", TextNode.valueOf("qwa-group"));
        values.put("a NUL", TextNode.valueOf("qwa-block\u0000"));
        values.put("1 MiB", TextNode.valueOf("q".repeat(1 << 20)));
        return values;
    }
}
