package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * {@code wp_get_block_css_selector} (BT22, BT54): the core image and cover duotone selectors of BT-G77, the
 * {@code selectors.filter.duotone} of BT-G78's probe type, and WordPress's answers (php through the parity driver's
 * {@code supports_call}, a {@code WP_Block_Type} built from the arguments, named {@code qw/unregistered}) for the
 * root, feature and subfeature paths with and without the fallback.
 */
class BlockSelectorsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static BlockType core(String name) {
        return CoreBlockFixtures.types().stream()
                .filter(t -> t.name().equals(name))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void duotoneSelectorsOfTheItems() {
        assertThat(BlockSelectors.of(core("core/image"), List.of("filter", "duotone"), true))
                .map(JsonNode::asText)
                .contains(".wp-block-image img, .wp-block-image .components-placeholder");
        assertThat(BlockSelectors.of(core("core/cover"), List.of("filter", "duotone"), true))
                .map(JsonNode::asText)
                .contains(".wp-block-cover > .wp-block-cover__image-background, .wp-block-cover >"
                        + " .wp-block-cover__video-background");
        assertThat(BlockSelectors.of(SupportTestBlocks.type("qw/duo"), List.of("filter", "duotone"), true))
                .map(JsonNode::asText)
                .contains(".wp-block-qw-duo img, .wp-block-qw-duo .placeholder");
        assertThat(BlockSelectors.root(core("core/paragraph")).asText()).isEqualTo("p");
        assertThat(BlockSelectors.of(core("core/paragraph"), List.of("filter", "duotone"), false))
                .isEmpty();
    }

    /** One row: the type's arguments, the target, the fallback and WordPress's answer as JSON. */
    @Test
    void phpAnswers() throws Exception {
        String[][] rows = {
            {"{\"supports\": {}}", "[\"filter\"]", "false", "null"},
            {"{\"supports\": {}}", "[]", "true", "null"},
            {"{\"supports\": {}}", "[\"filter\", \"duotone\", \"x\"]", "false", "null"},
            {
                "{\"supports\": {\"__experimentalSelector\": 5}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {"{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}}", "[]", "false", "null"},
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}}",
                "[\"a\", \"b\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {"{\"supports\": {\"__experimentalSelector\": \"\"}}", "[\"a\"]", "false", "null"},
            {"{\"supports\": {}, \"selectors\": {}}", "[\"root\"]", "true", "\".wp-block-qw-unregistered\""},
            {"{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {}}", "null", "false", "null"},
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {}}",
                "null",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {}}",
                "[\"a\", \"b\"]",
                "false",
                "null"
            },
            {"{\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {}}", "[]", "true", "null"},
            {"{\"supports\": {}, \"selectors\": {\"root\": \".r\"}}", "[]", "false", "null"},
            {
                "{\"supports\": {}, \"selectors\": {\"root\": \".r\"}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\"}}",
                "[\"a\"]",
                "true",
                "\".r\""
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\"}}",
                "\"root\"",
                "false",
                "\".r\""
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\"}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\"}}",
                "[\"a\"]",
                "true",
                "\".r\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\"}}",
                "[\"a\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": 5}}",
                "null",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": 5}}",
                "[\"root\"]",
                "true",
                "5"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": 5}}",
                "null",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": 5}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "true",
                "5"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": 5}}",
                "[\"root\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": 5}}",
                "[\"a\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \"\"}}",
                "[\"filter\", \"duotone\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \"\"}}",
                "[\"a\", \"b\"]",
                "true",
                "\"\""
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \"\"}}",
                "\"root\"",
                "false",
                "\"\""
            },
            {"{\"supports\": {}, \"selectors\": {\"filter\": \".f\"}}", "[\"filter\"]", "true", "\".f\""},
            {"{\"supports\": {}, \"selectors\": {\"filter\": \".f\"}}", "[\"filter\"]", "false", "\".f\""},
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": \".f\"}}",
                "[\"a\", \"b\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": \".f\"}}",
                "null",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}",
                "\"root\"",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}",
                "[\"filter\", \"duotone\"]",
                "true",
                "\".fr\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}",
                "[\"a\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}",
                "[\"filter\", \"duotone\"]",
                "true",
                "\".fd\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}",
                "\"root\"",
                "false",
                "\".es\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}",
                "null",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}",
                "[]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}",
                "null",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}",
                "[\"a\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}",
                "[\"a\", \"b\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}",
                "\"root\"",
                "false",
                "\".wp-block-qw-unregistered\""
            },
            {"{\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}", "[\"root\"]", "false", "null"},
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}",
                "[\"filter\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}",
                "[\"a\", \"b\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}",
                "null",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}",
                "[]",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}",
                "\"root\"",
                "false",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}",
                "null",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}",
                "[\"a\", \"b\"]",
                "true",
                "\".es\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}",
                "[\"a\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}",
                "null",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "true",
                "\".r\""
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}",
                "[\"a\", \"b\"]",
                "false",
                "null"
            },
            {"{\"supports\": {}, \"selectors\": {\"filter\": []}}", "[\"root\"]", "false", "null"},
            {
                "{\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": []}}",
                "[]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": []}}",
                "\"root\"",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {"{\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": []}}", "[]", "false", "null"},
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}",
                "[\"filter\", \"duotone\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}",
                "[]",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}",
                "[\"a\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": []}}",
                "[\"filter\", \"duotone\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {}, \"selectors\": {\"filter\": {\"root\": 5}}}",
                "[\"a\", \"b\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": 5}}}",
                "[\"a\", \"b\"]",
                "true",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": 5}}}",
                "\"root\"",
                "false",
                "\".wp-block-qw-unregistered\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": 5}}}",
                "[\"a\"]",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\", \"filter\"]",
                "true",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\", \"filter\"]",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\"]",
                "true",
                "\".er\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\"]",
                "false",
                "\".er\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\", \"\"]",
                "true",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\", \"\"]",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"filter\", \"\"]",
                "true",
                "\".fe\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"filter\", \"\"]",
                "false",
                "\".fe\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"0\", \"x\"]",
                "true",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"0\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"0\"]",
                "true",
                "\".zero\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"0\"]",
                "false",
                "\".zero\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\", \"x\"]",
                "true",
                "\".ex\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"\", \"x\"]",
                "false",
                "\".ex\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\".filter\"",
                "true",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\".filter\"",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"filter.\"",
                "true",
                "\".fe\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"filter.\"",
                "false",
                "\".fe\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"\"",
                "true",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"\"",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"root\"]",
                "true",
                "\".r\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"root\"]",
                "false",
                "\".r\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"root.x\"",
                "true",
                "\".r\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"root.x\"",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"x.root\"",
                "true",
                "\".r\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "\"x.root\"",
                "false",
                "null"
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"x\", \"root\"]",
                "true",
                "\".r\""
            },
            {
                "{\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}",
                "[\"x\", \"root\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\", \"filter\"]",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\", \"filter\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\"]",
                "true",
                "\".s .le\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\"]",
                "false",
                "\".s .le\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\", \"\"]",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\", \"\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"filter\", \"\"]",
                "true",
                "\".s\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"filter\", \"\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"0\", \"x\"]",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"0\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"0\"]",
                "true",
                "\".s .l0\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"0\"]",
                "false",
                "\".s .l0\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\", \"x\"]",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"\", \"x\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\".filter\"",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\".filter\"",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"filter.\"",
                "true",
                "\".s\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"filter.\"",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"\"",
                "true",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"\"",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"root\"]",
                "true",
                "\".s\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"root\"]",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"root.x\"",
                "true",
                "\".s\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"root.x\"",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"x.root\"",
                "true",
                "\".s\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "\"x.root\"",
                "false",
                "null"
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"x\", \"root\"]",
                "true",
                "\".s\""
            },
            {
                "{\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}",
                "[\"x\", \"root\"]",
                "false",
                "null"
            },
        };
        for (String[] row : rows) {
            JsonNode args = JSON.readTree(row[0]);
            BlockType.Builder builder = BlockType.builder("qw/unregistered");
            if (args.get("supports") instanceof ObjectNode supports) {
                builder.supports(supports);
            }
            if (args.get("selectors") instanceof ObjectNode selectors) {
                builder.selectors(selectors);
            }
            BlockType type = builder.build();
            JsonNode target = JSON.readTree(row[1]);
            boolean fallback = Boolean.parseBoolean(row[2]);
            Optional<JsonNode> found;
            if (target.isTextual()) {
                found = BlockSelectors.of(type, target.textValue(), fallback);
            } else if (target.isArray()) {
                List<String> path = new ArrayList<>();
                target.forEach(step -> path.add(step.asText()));
                found = BlockSelectors.of(type, path, fallback);
            } else {
                found = Optional.empty();
            }
            assertThat(found.orElse(NullNode.getInstance()))
                    .as(row[0] + " " + row[1] + " " + row[2])
                    .isEqualTo(JSON.readTree(row[3]));
        }
    }
}
