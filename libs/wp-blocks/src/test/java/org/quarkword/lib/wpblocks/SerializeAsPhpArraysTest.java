package org.quarkword.lib.wpblocks;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Blocks written as WordPress writes blocks it decoded itself, as its block-hooks pass over a registered pattern does:
 * the value WordPress 7.1.3's pattern registry gave for a theme pattern holding a group with {@code "spacing":{}} and a
 * class name with {@code --}.
 */
class SerializeAsPhpArraysTest {

    private static final String PATTERN = "<!-- wp:group {\"className\":\"qwp--box\",\"style\":{\"spacing\":{}}} -->\n"
            + "<div class=\"wp-block-group qwp--box\"><!-- wp:paragraph --><p>in a group</p><!-- /wp:paragraph --></div>\n"
            + "<!-- /wp:group -->\n";

    @Test
    void emptyObjectsAreListsAtEveryDepth() {
        assertThat(WpBlocks.serializeCanonicalAsPhpArrays(WpBlocks.parse(PATTERN)))
                .isEqualTo("<!-- wp:group {\"className\":\"qwp\\u002d\\u002dbox\",\"style\":{\"spacing\":[]}} -->\n"
                        + "<div class=\"wp-block-group qwp--box\"><!-- wp:paragraph --><p>in a group</p>"
                        + "<!-- /wp:paragraph --></div>\n<!-- /wp:group -->\n");
        // the canonical form keeps the object
        assertThat(WpBlocks.serializeCanonical(WpBlocks.parse(PATTERN))).contains("\"spacing\":{}");
        // inner blocks, objects keyed 0, 1, ... and attributes left empty
        assertThat(WpBlocks.serializeCanonicalAsPhpArrays(WpBlocks.parse(
                        "<!-- wp:group --><div><!-- wp:x {\"a\":{\"0\":\"p\",\"1\":\"q\"},\"b\":{\"c\":{}}} /--></div>"
                                + "<!-- /wp:group -->")))
                .isEqualTo("<!-- wp:group --><div><!-- wp:x {\"a\":[\"p\",\"q\"],\"b\":{\"c\":[]}} /--></div>"
                        + "<!-- /wp:group -->");
    }
}
