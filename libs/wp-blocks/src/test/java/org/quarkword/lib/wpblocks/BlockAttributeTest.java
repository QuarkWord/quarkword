package org.quarkword.lib.wpblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.POJONode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** One attribute read without copying the block's other attributes. */
class BlockAttributeTest {

    private static Block parsed(String json) {
        return WpBlocks.parse("<!-- wp:group " + json + " --><div></div><!-- /wp:group -->")
                .get(0);
    }

    @Test
    void oneAttributeAndOneKeyOfAnObjectAttribute() {
        Block block = parsed(
                "{\"className\":\"a b\",\"style\":{\"css\":\"color:red\",\"color\":{\"text\":\"#000\"}},\"n\":1.5}");
        assertThat(block.attribute("className").textValue()).isEqualTo("a b");
        assertThat(block.attribute("n").doubleValue()).isEqualTo(1.5);
        assertThat(block.attribute("style")).isEqualTo(block.attributes().get("style"));
        assertThat(block.attribute("style", "css").textValue()).isEqualTo("color:red");
        assertThat(block.attribute("style", "color"))
                .isEqualTo(block.attributes().path("style").path("color"));
        assertThat(block.attribute("missing")).isNull();
        assertThat(block.attribute("style", "missing")).isNull();
        assertThat(block.attribute("className", "css")).isNull();
        assertThat(block.attribute("missing", "css")).isNull();
        assertThat(parsed("{\"style\":null}").attribute("style").isNull()).isTrue();
        assertThat(parsed("{\"style\":[{\"css\":\"x\"}]}").attribute("style", "css"))
                .isNull();
        assertThat(Block.freeform("x").attribute("className")).isNull();
        assertThatThrownBy(() -> block.attribute(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> block.attribute("style", null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void theValueIsACopy() {
        Block block = parsed("{\"style\":{\"color\":{\"text\":\"#000\"}}}");
        ((ObjectNode) block.attribute("style")).put("css", "x");
        ((ObjectNode) block.attribute("style", "color")).put("text", "#fff");
        JsonNode style = block.attributes().get("style");
        assertThat(style.has("css")).isFalse();
        assertThat(style.path("color").path("text").textValue()).isEqualTo("#000");
    }

    @Test
    void withAttributeEqualsWithAttributesAndSharesTheRest() {
        Block block = WpBlocks.parse("<!-- wp:group {\"className\":\"a\",\"n\":1} --><div><!-- wp:paragraph --><p>x</p>"
                        + "<!-- /wp:paragraph --></div><!-- /wp:group -->")
                .get(0)
                .withExtra("parentLayout", JsonNodeFactory.instance.objectNode().put("type", "flex"));
        for (String name : new String[] {"className", "added"}) {
            JsonNode value = JsonNodeFactory.instance.textNode("a b");
            ObjectNode all = block.attributes();
            all.set(name, value);
            Block expected = block.withAttributes(all);
            Block actual = block.withAttribute(name, value);
            assertThat(actual).isEqualTo(expected);
            assertThat(actual.attributes().toString())
                    .isEqualTo(expected.attributes().toString());
            assertThat(actual.rawAttributes()).isEmpty();
            assertThat(actual.attributesValid()).isTrue();
            assertThat(actual.innerBlocks()).isSameAs(block.innerBlocks());
            assertThat(actual.innerContent()).isEqualTo(block.innerContent());
            assertThat(actual.innerHtml()).isEqualTo(block.innerHtml());
            assertThat(actual.extras()).isEqualTo(block.extras());
            assertThat(WpBlocks.serialize(List.of(actual))).isEqualTo(WpBlocks.serialize(List.of(expected)));
        }
        // the original is unchanged, the value is copied and normalised
        ObjectNode value = JsonNodeFactory.instance.objectNode().put("n", (short) 2);
        Block changed = block.withAttribute("style", value);
        value.put("x", 1);
        assertThat(changed.attribute("style").toString()).isEqualTo("{\"n\":2}");
        assertThat(changed.attribute("style").get("n").isInt()).isTrue();
        assertThat(block.attribute("style")).isNull();
        assertThat(block.attribute("className").textValue()).isEqualTo("a");
    }

    @Test
    void withAttributeRefusesFreeformAndNonJsonValues() {
        assertThatThrownBy(() -> Block.freeform("x").withAttribute("a", JsonNodeFactory.instance.textNode("b")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Block.of("group").withAttribute("a", new POJONode(new Object())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Block.of("group").withAttribute(null, JsonNodeFactory.instance.nullNode()))
                .isInstanceOf(NullPointerException.class);
    }
}
