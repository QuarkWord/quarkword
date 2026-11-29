package org.quarkword.lib.wpblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.POJONode;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The top-level keys a {@code render_block_data} filter adds to a parsed block, such as {@code parentLayout}. */
class BlockExtrasTest {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private static ObjectNode layout() {
        return F.objectNode().put("type", "flex").put("flexWrap", "nowrap");
    }

    @Test
    void parsedAndBuiltBlocksHaveNoExtras() {
        List<Block> parsed = WpBlocks.parse("<!-- wp:group --><div></div><!-- /wp:group -->");
        assertThat(parsed.get(0).extras().isEmpty()).isTrue();
        assertThat(Block.of("paragraph").extras().isEmpty()).isTrue();
        assertThat(Block.freeform("x").extras().isEmpty()).isTrue();
        assertThat(Block.builder("group").build().extras().isEmpty()).isTrue();
    }

    @Test
    void withExtraAppendsKeysInOrderAndReplacesAnExistingOneInPlace() {
        Block b = Block.of("group")
                .withExtra("parentLayout", layout())
                .withExtra("second", F.numberNode(2))
                .withExtra("parentLayout", F.booleanNode(false));
        ObjectNode extras = b.extras();
        assertThat(extras.fieldNames()).toIterable().containsExactly("parentLayout", "second");
        assertThat(extras.get("parentLayout").isBoolean()).isTrue();
        assertThat(extras.get("second").intValue()).isEqualTo(2);

        Block withNull = Block.of("group").withExtra("parentLayout", null);
        assertThat(withNull.extras().get("parentLayout").isNull()).isTrue();
        assertThatThrownBy(() -> Block.of("group").withExtra(null, layout())).isInstanceOf(NullPointerException.class);
    }

    @Test
    void extrasAreCopiedInAndOut() {
        ObjectNode layout = layout();
        Block b = Block.of("group").withExtra("parentLayout", layout);
        layout.put("type", "grid");
        assertThat(b.extras().get("parentLayout").get("type").textValue()).isEqualTo("flex");
        b.extras().put("added", 1);
        assertThat(b.extras().has("added")).isFalse();
        assertThatThrownBy(() -> Block.of("group").withExtra("bad", new POJONode(new Object())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void extrasAreCarriedByEveryCopyAndByTheBuilder() {
        Block inner = Block.of("paragraph");
        Block b = Block.builder("group")
                .text("<div>")
                .inner(inner)
                .text("</div>")
                .extra("parentLayout", layout())
                .build();
        assertThat(b.extras().get("parentLayout")).isEqualTo(layout());

        assertThat(b.withAttributes(F.objectNode().put("a", 1)).extras()).isEqualTo(b.extras());
        assertThat(b.withInnerBlocks(List.of(inner, inner)).extras()).isEqualTo(b.extras());
        assertThat(b.withInnerContent(List.of(inner), Arrays.asList("<div>", null, "</div>"))
                        .extras())
                .isEqualTo(b.extras());
        assertThat(Block.freeform("x")
                        .withExtra("k", F.textNode("v"))
                        .extras()
                        .get("k")
                        .textValue())
                .isEqualTo("v");
    }

    @Test
    void extrasTakePartInEquality() {
        Block plain = Block.of("group");
        Block withLayout = plain.withExtra("parentLayout", layout());
        Block sameLayout = plain.withExtra("parentLayout", layout());
        Block otherLayout = plain.withExtra("parentLayout", F.objectNode().put("type", "grid"));

        assertThat(withLayout).isEqualTo(sameLayout).hasSameHashCodeAs(sameLayout);
        assertThat(withLayout).isNotEqualTo(plain);
        assertThat(plain).isNotEqualTo(withLayout);
        assertThat(withLayout).isNotEqualTo(otherLayout);
        // numbers compare by value, as attributes do
        assertThat(plain.withExtra("n", F.numberNode(3))).isEqualTo(plain.withExtra("n", F.numberNode(3.0)));
    }

    @Test
    void extrasAreNeverSerialised() {
        String source = "<!-- wp:group {\"layout\":{\"type\":\"flex\"}} --><div>"
                + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->";
        List<Block> parsed = WpBlocks.parse(source);
        Block group = parsed.get(0);
        Block decorated = group.withExtra("parentLayout", layout())
                .withInnerBlocks(List.of(group.innerBlocks().get(0).withExtra("parentLayout", layout())));
        Block plainCopy = group.withInnerBlocks(group.innerBlocks());

        assertThat(WpBlocks.serialize(List.of(decorated))).isEqualTo(WpBlocks.serialize(List.of(plainCopy)));
        assertThat(WpBlocks.serializeCanonical(List.of(decorated)))
                .isEqualTo(WpBlocks.serializeCanonical(List.of(plainCopy)));
        assertThat(WpBlocks.serializeCanonical(List.of(group.withExtra("parentLayout", layout()))))
                .isEqualTo(WpBlocks.serializeCanonical(parsed));
        assertThat(WpBlocks.serialize(List.of(decorated))).doesNotContain("parentLayout");
        assertThat(WpBlocks.parse(WpBlocks.serialize(List.of(decorated)))
                        .get(0)
                        .extras()
                        .isEmpty())
                .isTrue();
        JsonNode attrs = decorated.attributes();
        assertThat(attrs.has("parentLayout")).isFalse();
    }
}
