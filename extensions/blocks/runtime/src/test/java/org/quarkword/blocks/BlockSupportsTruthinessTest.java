package org.quarkword.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The attributes supports add, against WordPress's answer for 4,680 supports objects ({@code supports-truth-table.json}
 * beside this class, recorded with php): values PHP casts to true or false at every key and parent position the
 * supports read and at many they do not, and random mixes. The attributes, their order and their schemas must agree on
 * every case.
 */
class BlockSupportsTruthinessTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode cases() throws IOException {
        try (InputStream in = BlockSupportsTruthinessTest.class.getResourceAsStream("supports-truth-table.json")) {
            assertThat(in).as("supports-truth-table.json").isNotNull();
            return JSON.readTree(in).get("cases");
        }
    }

    @Test
    void everyCaseHasWordPresssAttributesInItsOrder() throws IOException {
        JsonNode cases = cases();
        assertThat(cases).hasSize(4680);
        List<String> differences = new ArrayList<>();
        int i = 0;
        for (JsonNode c : cases) {
            ObjectNode blockJson = JSON.createObjectNode();
            blockJson.put("name", "qwt/n" + i);
            blockJson.put("apiVersion", 3);
            if (c.has("supports")) {
                blockJson.set("supports", c.get("supports"));
            }
            if (c.has("attributes")) {
                blockJson.set("attributes", c.get("attributes"));
            }
            JsonNode php = c.get("php");
            ObjectNode attributes = BlockSupports.attributes(BlockType.fromBlockJson(blockJson));
            List<String> expected = new ArrayList<>();
            php.fieldNames().forEachRemaining(expected::add);
            List<String> actual = new ArrayList<>();
            attributes.fieldNames().forEachRemaining(actual::add);
            if (!actual.equals(expected) || !attributes.equals(php)) {
                differences.add(i + " " + c.get("supports") + ": WordPress " + php + ", QuarkWord " + attributes);
            }
            i++;
        }
        assertThat(differences).as("cases that differ").isEmpty();
    }

    @Test
    void anEmptyColourListTurnsTheTextAndBackgroundColoursOn() {
        ObjectNode blockJson = JSON.createObjectNode().put("name", "acme/c");
        blockJson.putObject("supports").putArray("color");
        assertThat(BlockSupports.attributes(BlockType.fromBlockJson(blockJson)).fieldNames())
                .toIterable()
                .containsExactly("lock", "metadata", "className", "style", "backgroundColor", "textColor");
    }

    @Test
    void phpTruthyColourValuesTurnTheColourOnAndEmptyContainersTurnItOff() {
        for (String on : List.of("1", "\"x\"", "[1]", "{\"a\":true}", "0.5", "\"00\"")) {
            assertThat(attributeNames("{\"color\":{\"text\":false,\"background\":false,\"gradients\":" + on + "}}"))
                    .as(on)
                    .contains("gradient");
        }
        for (String off : List.of("0", "0.0", "\"\"", "\"0\"", "[]", "{}", "false", "null")) {
            assertThat(attributeNames("{\"typography\":{\"fontSize\":" + off + "}}"))
                    .as(off)
                    .doesNotContain("fontSize");
        }
    }

    private static List<String> attributeNames(String supports) {
        try {
            ObjectNode blockJson = JSON.createObjectNode().put("name", "acme/t");
            blockJson.set("supports", JSON.readTree(supports));
            List<String> names = new ArrayList<>();
            BlockSupports.attributes(BlockType.fromBlockJson(blockJson))
                    .fieldNames()
                    .forEachRemaining(names::add);
            return names;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
