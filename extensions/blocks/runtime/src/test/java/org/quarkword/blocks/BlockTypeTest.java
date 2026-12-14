package org.quarkword.blocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;

class BlockTypeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode json(String text) throws Exception {
        return JSON.readTree(text);
    }

    @Test
    void fromBlockJsonKeepsDeclaredKeysInOrder() throws Exception {
        BlockType type = BlockType.fromBlockJson(json("""
                {"apiVersion": 3, "name": "acme/notice", "title": "Notice", "category": "text",
                 "editorScript": "file:./index.js", "render": "file:./render.php", "unknown": 1,
                 "keywords": ["alert", "box"], "parent": ["core/group"], "textdomain": "acme",
                 "attributes": {"b": {"type": "string"}, "a": {"type": "number"}},
                 "providesContext": {"acme/id": "b"}, "usesContext": ["postId"],
                 "supports": {"html": false}, "styles": [{"name": "plain"}], "icon": "smiley"}
                """));

        assertThat(type.name()).isEqualTo("acme/notice");
        assertThat(type.title()).isEqualTo("Notice");
        assertThat(type.apiVersion()).isEqualTo(3);
        assertThat(type.category()).contains("text");
        assertThat(type.keywords()).containsExactly("alert", "box");
        assertThat(type.parent()).contains(List.of("core/group"));
        assertThat(type.ancestor()).isEmpty();
        assertThat(type.allowedBlocks()).isEmpty();
        assertThat(type.textdomain()).contains("acme");
        assertThat(type.icon()).map(JsonNode::asText).contains("smiley");
        assertThat(type.declaredAttributes().propertyStream().map(e -> e.getKey()))
                .containsExactly("b", "a");
        assertThat(type.providesContext().get("acme/id").asText()).isEqualTo("b");
        assertThat(type.usesContext()).containsExactly("postId");
        assertThat(type.supports().get("html").asBoolean()).isFalse();
        assertThat(type.styles()).hasSize(1);
        // the editor script's file gets the handle WordPress generates; render and unknown keys are ignored
        assertThat(type.editorScriptHandles()).containsExactly("acme-notice-editor-script");
        assertThat(type.styleHandles()).isEmpty();
        assertThat(type.example()).isEmpty();
        assertThat(type.variations()).isEmpty();
        assertThat(type.blockHooks()).isEmpty();
        assertThat(type.selectors()).isEmpty();
    }

    @Test
    void defaultsAreWordPresss() {
        BlockType type = BlockType.builder("acme/plain").build();

        assertThat(type.title()).isEmpty();
        assertThat(type.description()).isEmpty();
        assertThat(type.apiVersion()).isEqualTo(1);
        assertThat(type.category()).isEmpty();
        assertThat(type.icon()).isEmpty();
        assertThat(type.keywords()).isEmpty();
        assertThat(type.declaredAttributes()).isEmpty();
        assertThat(type.scriptHandles()).isEmpty();
        assertThat(type.viewScriptModuleIds()).isEmpty();
    }

    @Test
    void nodesAreCopies() {
        BlockType type = BlockType.builder("acme/plain")
                .attributes(JSON.createObjectNode().put("x", 1))
                .build();

        ObjectNode attributes = type.declaredAttributes();
        attributes.put("y", 2);

        assertThat(type.declaredAttributes().has("y")).isFalse();
    }

    @Test
    void fromBlockJsonIgnoresWrongTypedValues() throws Exception {
        BlockType type = BlockType.fromBlockJson(json("""
                {"name": "acme/odd", "title": 5, "description": ["x"], "apiVersion": "3", "category": null,
                 "keywords": ["a", 1], "parent": "core/group", "attributes": [], "supports": "yes",
                 "styles": {}, "variations": {}, "usesContext": [true], "icon": null, "example": null}
                """));

        assertThat(type.title()).isEmpty();
        assertThat(type.description()).isEmpty();
        assertThat(type.apiVersion()).isEqualTo(1);
        assertThat(type.category()).isEmpty();
        assertThat(type.keywords()).isEmpty();
        assertThat(type.parent()).isEmpty();
        assertThat(type.declaredAttributes()).isEmpty();
        assertThat(type.supports()).isEmpty();
        assertThat(type.styles()).isEmpty();
        assertThat(type.variations()).isEmpty();
        assertThat(type.usesContext()).isEmpty();
        assertThat(type.icon()).isEmpty();
        assertThat(type.example()).isEmpty();
    }

    @Test
    void aRenderContextCopiesItsAttributes() {
        ObjectNode attributes = JSON.createObjectNode().put("a", 1);
        BlockRenderContext context = new BlockRenderContext("acme/x", attributes, java.util.OptionalLong.empty());

        attributes.put("b", 2);
        context.attributes().put("c", 3);

        assertThat(context.attributes().propertyStream().map(e -> e.getKey())).containsExactly("a");
        assertThatThrownBy(() -> new BlockRenderContext("acme/x", null, java.util.OptionalLong.empty()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void namesAreNamespacedLowerCase() {
        assertThat(BlockType.builder("acme/notice").build().name()).isEqualTo("acme/notice");
        assertThat(BlockType.builder("a1-b/c-2").build().name()).isEqualTo("a1-b/c-2");
        for (String name :
                List.of("Acme/notice", "notice", "acme/", "/notice", "a/b/c", "acme/_x", "1acme/x", "acme/-x", "")) {
            assertThatThrownBy(() -> BlockType.builder(name))
                    .as(name)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("QuarkWord: a block type name is <namespace>/<name> in lower-case letters, digits"
                            + " and dashes: " + name);
        }
    }

    /**
     * WordPress's {@code migrate_experimental_duotone_support_flag} on a {@code block.json}: a set legacy
     * {@code color.__experimentalDuotone} gives {@code filter.duotone} its PHP truthiness unless that is already set
     * (not null); a missing or non-object {@code filter} is replaced. Expected supports are php's answers on the
     * WordPress 7.1.3 tree (input supports, then the migrated supports).
     */
    @Test
    void migratesTheExperimentalDuotoneFlag() throws Exception {
        String[][] rows = {
            {
                "{\"color\":{\"__experimentalDuotone\":\"> img\"}}",
                "{\"color\":{\"__experimentalDuotone\":\"> img\"},\"filter\":{\"duotone\":true}}"
            },
            {
                "{\"color\":{\"__experimentalDuotone\":\"0\"}}",
                "{\"color\":{\"__experimentalDuotone\":\"0\"},\"filter\":{\"duotone\":false}}"
            },
            {"{\"color\":{\"__experimentalDuotone\":null}}", "{\"color\":{\"__experimentalDuotone\":null}}"},
            {
                "{\"filter\":{\"duotone\":false},\"color\":{\"__experimentalDuotone\":true}}",
                "{\"filter\":{\"duotone\":false},\"color\":{\"__experimentalDuotone\":true}}"
            },
            {
                "{\"filter\":{\"duotone\":null},\"color\":{\"__experimentalDuotone\":true}}",
                "{\"filter\":{\"duotone\":true},\"color\":{\"__experimentalDuotone\":true}}"
            },
            {
                "{\"filter\":\"x\",\"color\":{\"__experimentalDuotone\":true}}",
                "{\"filter\":{\"duotone\":true},\"color\":{\"__experimentalDuotone\":true}}"
            },
            {"{\"color\":\"abc\"}", "{\"color\":\"abc\"}"},
            {
                "{\"color\":{\"__experimentalDuotone\":[]}}",
                "{\"color\":{\"__experimentalDuotone\":[]},\"filter\":{\"duotone\":false}}"
            },
            {
                "{\"filter\":[],\"color\":{\"__experimentalDuotone\":{\"a\":1}}}",
                "{\"filter\":{\"duotone\":true},\"color\":{\"__experimentalDuotone\":{\"a\":1}}}"
            },
            {
                "{\"color\":{\"__experimentalDuotone\":0.0}}",
                "{\"color\":{\"__experimentalDuotone\":0.0},\"filter\":{\"duotone\":false}}"
            },
            {
                "{\"filter\":{\"duotone\":\"x\"},\"color\":{\"__experimentalDuotone\":true}}",
                "{\"filter\":{\"duotone\":\"x\"},\"color\":{\"__experimentalDuotone\":true}}"
            },
            {
                "{\"filter\":[5],\"color\":{\"__experimentalDuotone\":\"x\"}}",
                "{\"filter\":{\"0\":5,\"duotone\":true},\"color\":{\"__experimentalDuotone\":\"x\"}}"
            },
            {
                "{\"color\":{\"__experimentalDuotone\":\"\"}}",
                "{\"color\":{\"__experimentalDuotone\":\"\"},\"filter\":{\"duotone\":false}}"
            },
            {
                "{\"color\":{\"__experimentalDuotone\":{}}}",
                "{\"color\":{\"__experimentalDuotone\":{}},\"filter\":{\"duotone\":false}}"
            },
            {
                "{\"color\":{\"__experimentalDuotone\":false}}",
                "{\"color\":{\"__experimentalDuotone\":false},\"filter\":{\"duotone\":false}}"
            },
            {"{\"color\":[1],\"x\":2}", "{\"color\":[1],\"x\":2}"},
            {
                "{\"filter\":{\"a\":1,\"duotone\":null,\"b\":2},\"color\":{\"__experimentalDuotone\":1}}",
                "{\"filter\":{\"a\":1,\"duotone\":true,\"b\":2},\"color\":{\"__experimentalDuotone\":1}}"
            },
            {
                "{\"filter\":{\"a\":1},\"color\":{\"__experimentalDuotone\":\"0.0\"}}",
                "{\"filter\":{\"a\":1,\"duotone\":true},\"color\":{\"__experimentalDuotone\":\"0.0\"}}"
            },
            {
                "{\"filter\":5,\"color\":{\"__experimentalDuotone\":\" \"}}",
                "{\"filter\":{\"duotone\":true},\"color\":{\"__experimentalDuotone\":\" \"}}"
            },
            {
                "{\"filter\":true,\"color\":{\"__experimentalDuotone\":1}}",
                "{\"filter\":{\"duotone\":true},\"color\":{\"__experimentalDuotone\":1}}"
            },
        };
        for (String[] row : rows) {
            BlockType type = BlockType.fromBlockJson(json("{\"name\":\"acme/duo\",\"supports\":" + row[0] + "}"));
            assertThat(type.supports().toString())
                    .as(row[0])
                    .isEqualTo(json(row[1]).toString());
        }
        // only block.json types are migrated: a built type keeps its supports
        ObjectNode legacy = (ObjectNode) json("{\"color\":{\"__experimentalDuotone\":\"> img\"}}");
        assertThat(BlockType.builder("acme/duo").supports(legacy).build().supports())
                .isEqualTo(legacy);
    }

    @Test
    void supportsIsOneReadOnlyTree() throws Exception {
        // renders ask for a type's supports once per block: the same tree each time, never copied, and no caller can
        // change it for the others
        ObjectNode given = (ObjectNode)
                json("{\"align\":[\"wide\",\"full\"],\"color\":{\"text\":true,\"link\":{\"a\":[1]}},\"html\":false}");
        BlockType type = BlockType.builder("acme/frozen").supports(given).build();
        ObjectNode supports = type.supports();
        assertThat(type.supports()).isSameAs(supports).isEqualTo(given);
        assertThat(supports.toString()).isEqualTo(given.toString());
        assertThatThrownBy(() -> supports.put("html", true)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> supports.remove("align")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ((ObjectNode) supports.get("color")).put("text", false))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ((com.fasterxml.jackson.databind.node.ArrayNode) supports.get("align")).add("left"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ((com.fasterxml.jackson.databind.node.ArrayNode)
                                supports.get("color").get("link").get("a"))
                        .removeAll())
                .isInstanceOf(UnsupportedOperationException.class);
        // the builder's input stays the caller's, and a copy is free to change
        given.put("html", true);
        assertThat(type.supports().get("html").asBoolean()).isFalse();
        ObjectNode copy = supports.deepCopy();
        copy.put("html", true);
        assertThat(copy.get("html").asBoolean()).isTrue();
        assertThat(type.supports().get("html").asBoolean()).isFalse();
    }
}
