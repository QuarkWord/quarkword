package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.lib.wpthemejson.BlockTypeData;

class BlockTypesDataTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void aTypeKeepsItsSelectorsSupportsAndNamedStyles() throws Exception {
        BlockType card = BlockType.builder("qwgs/card")
                .selectors(
                        (ObjectNode) JSON.readTree("{\"root\":\".qwgs-card\",\"color\":{\"text\":\".qwgs-card p\"}}"))
                .supports((ObjectNode) JSON.readTree("{\"color\":{\"text\":true},\"spacing\":{\"padding\":true}}"))
                .styles((ArrayNode)
                        JSON.readTree("[{\"name\":\"a\"},{\"label\":\"no name\"},{\"name\":5},{\"name\":null},"
                                + "{\"name\":\"b\"}]"))
                .build();

        List<BlockTypeData> data = BlockTypesData.of(List.of(card));

        assertThat(data).hasSize(1);
        assertThat(data.get(0).name()).isEqualTo("qwgs/card");
        assertThat(data.get(0).selectors().toString())
                .isEqualTo("{\"root\":\".qwgs-card\",\"color\":{\"text\":\".qwgs-card p\"}}");
        assertThat(data.get(0).supports().toString())
                .isEqualTo("{\"color\":{\"text\":true},\"spacing\":{\"padding\":true}}");
        assertThat(data.get(0).styleNames()).containsExactly("a", "b");
    }

    @Test
    void missingSelectorsAndSupportsAreEmptyObjects() {
        List<BlockTypeData> data =
                BlockTypesData.of(List.of(BlockType.builder("qwgs/plain").build()));

        assertThat(data.get(0).selectors().isObject()).isTrue();
        assertThat(data.get(0).selectors().isEmpty()).isTrue();
        assertThat(data.get(0).supports().isObject()).isTrue();
        assertThat(data.get(0).supports().isEmpty()).isTrue();
        assertThat(data.get(0).styleNames()).isEmpty();
    }

    @Test
    void theRegistrationOrderIsKept() {
        List<BlockType> registered = List.of(
                BlockType.builder("qwgs/zeta").build(),
                BlockType.builder("qwgs/alpha").build(),
                BlockType.builder("qwgs/mid").build());

        assertThat(BlockTypesData.of(registered))
                .extracting(BlockTypeData::name)
                .containsExactly("qwgs/zeta", "qwgs/alpha", "qwgs/mid");
    }

    @Test
    void aNullListIsRefused() {
        assertThatThrownBy(() -> BlockTypesData.of(null)).isInstanceOf(NullPointerException.class);
    }
}
