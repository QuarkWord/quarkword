package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.lib.wpthemejson.BlockTypeData;

/**
 * The core block types as the class path's core data lists them, read as QuarkWord reads a {@code block.json} and
 * mapped for the theme.json library, equal the block types WordPress 7.1.3 registers (name, selectors, supports and
 * style names), in its registration order. WordPress registers one more, {@code core/post-comments}, last: it has no
 * {@code block.json} in the release.
 */
class BlockTypesParityTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    @Timeout(value = 5, unit = TimeUnit.MINUTES)
    void coreTypesMatchWordPress() throws Exception {
        ParitySessions.Answers answers = ParitySessions.run(
                new ParitySessions.Session("block-types", "twentytwentyfive", null, null, null),
                List.of(ParitySessions.Case.of("blocks", "blocks")));
        List<JsonNode> wordpress = new ArrayList<>();
        answers.value("blocks")
                .path("types")
                .forEach(type -> wordpress.add(comparable(
                        type.path("name").asText(),
                        type.path("selectors"),
                        type.path("supports"),
                        names(type.path("styles")))));
        List<JsonNode> ours = new ArrayList<>();
        for (BlockTypeData type : CoreData.blockTypeData()) {
            ours.add(comparable(type.name(), type.selectors(), type.supports(), type.styleNames()));
        }

        assertThat(wordpress).hasSize(ours.size() + 1);
        assertThat(wordpress.get(wordpress.size() - 1).path("name").asText()).isEqualTo("core/post-comments");
        for (int i = 0; i < ours.size(); i++) {
            assertThat(GlobalStylesParityTest.comparable(ours.get(i)))
                    .as(wordpress.get(i).path("name").asText())
                    .isEqualTo(GlobalStylesParityTest.comparable(wordpress.get(i)));
        }
        System.out.println("global-styles block types parity: " + ours.size() + " core types equal");
    }

    private static List<String> names(JsonNode styles) {
        List<String> names = new ArrayList<>();
        styles.forEach(s -> {
            if (s.isTextual()) {
                names.add(s.asText());
            }
        });
        return names;
    }

    private static JsonNode comparable(String name, JsonNode selectors, JsonNode supports, List<String> styles) {
        ObjectNode out = NODES.objectNode().put("name", name);
        out.set("selectors", selectors.deepCopy());
        out.set("supports", supports.deepCopy());
        ArrayNode list = out.putArray("styles");
        styles.forEach(list::add);
        return out;
    }
}
