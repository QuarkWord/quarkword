package org.quarkword.blocks;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpblocks.Block;

class BlockInstanceTest {

    /** An instance that no render pipeline made, as a direct rendering or a test would build one. */
    private static final BlockInstance PLAIN = new BlockInstance() {
        @Override
        public Optional<String> name() {
            return Optional.of("acme/x");
        }

        @Override
        public Optional<BlockType> type() {
            return Optional.empty();
        }

        @Override
        public ObjectNode attributes() {
            return JsonNodeFactory.instance.objectNode();
        }

        @Override
        public ObjectNode context() {
            return JsonNodeFactory.instance.objectNode();
        }

        @Override
        public ObjectNode availableContext() {
            return JsonNodeFactory.instance.objectNode();
        }

        @Override
        public Block parsedBlock() {
            return Block.of("acme/x");
        }

        @Override
        public List<BlockInstance> innerBlocks() {
            return List.of();
        }

        @Override
        public String innerHtml() {
            return "";
        }

        @Override
        public List<String> innerContent() {
            return List.of();
        }
    };

    @Test
    void anInstanceWithoutARenderPipelineCannotRenderItself() {
        assertThatThrownBy(PLAIN::render)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("render pipeline");
        assertThatThrownBy(() -> PLAIN.render(false)).isInstanceOf(UnsupportedOperationException.class);
    }
}
