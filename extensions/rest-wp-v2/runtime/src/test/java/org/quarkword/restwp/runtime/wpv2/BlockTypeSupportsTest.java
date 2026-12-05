package org.quarkword.restwp.runtime.wpv2;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;

/**
 * The {@code supports} field of a block type read from a {@code block.json} file: WordPress decodes the file into PHP
 * arrays, so an empty object prints as {@code []}, the legacy duotone flag included after its migration.
 */
class BlockTypeSupportsTest {

    @Test
    void anEmptyLegacyDuotoneObjectPrintsAsWordPressWritesIt() throws Exception {
        BlockType type = BlockType.fromBlockJson(new ObjectMapper()
                .readTree("{\"apiVersion\":3,\"name\":\"qw/duo-legacy\",\"title\":\"Duo\",\"supports\":{\"color\":"
                        + "{\"__experimentalDuotone\":{},\"text\":true},\"filter\":[]}}"));
        // php: register_block_type_from_metadata, then the block types controller's supports
        assertThat(BlockTypeFields.phpArrays(type.supports()).toString())
                .isEqualTo("{\"color\":{\"__experimentalDuotone\":[],\"text\":true},\"filter\":{\"duotone\":false}}");
    }
}
