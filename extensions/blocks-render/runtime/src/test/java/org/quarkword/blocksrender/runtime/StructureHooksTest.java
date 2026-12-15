package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.core.RenderPost;

/**
 * The block-hooks passes WordPress runs when it reads a database template part and a registered pattern, against php
 * runs on Twenty Twenty-Five: the template part wrapper, the ignored lists written onto every anchor, the order they are
 * written in, single-instance types left out, a map-shaped list renumbered, and content without blocks left alone. The
 * post-object pass, which writes no list, is pinned on the same content for a {@code wp_navigation}, a page and a
 * {@code wp_template_part} post.
 */
class StructureHooksTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String THEME = "twentytwentyfive";

    static final String PART =
            "<!-- wp:core/paragraph --><p>plain</p><!-- /wp:core/paragraph --><!-- wp:separator --><hr class=\"wp-"
                    + "block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:template-part {\"slug\":\"x\"}"
                    + " /-->";
    static final String SEPARATOR =
            "<!-- wp:separator --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --"
                    + ">";
    static final String SEPARATOR_IGNORING =
            "<!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\",\"other/x\"]}} --><hr class=\"wp-bloc"
                    + "k-separator has-alpha-channel-opacity\"/><!-- /wp:separator -->";
    static final String SEPARATOR_OTHER =
            "<!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"other/x\"],\"name\":\"S\"}} --><hr class=\"wp-block"
                    + "-separator has-alpha-channel-opacity\"/><!-- /wp:separator -->";
    static final String GROUP =
            "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>g</p><!-- /wp:paragraph --></di"
                    + "v><!-- /wp:group -->";
    static final String SEPARATOR_MAP =
            "<!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":{\"k\":\"other/x\",\"3\":\"other/y\"}}} --><hr class=\"w"
                    + "p-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator -->";
    static final String NAV_LINK = "<!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->";

    static BlockType hooked(String name, String hooks) {
        return BlockType.builder(name).blockHooks(object(hooks)).build();
    }

    static BlockType once(String name, String hooks) {
        return BlockType.builder(name)
                .blockHooks(object(hooks))
                .supports(object("{\"multiple\":false}"))
                .build();
    }

    static ObjectNode object(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    static RenderPost post(String type, String ignored) {
        Map<String, List<JsonNode>> meta = ignored == null
                ? Map.of()
                : Map.of(BlockHooks.IGNORED_HOOKED_BLOCKS_META, List.of(TextNode.valueOf(ignored)));
        return TestBlocks.post(7, type, meta);
    }

    /** One type hooked as a part's first child, after a separator, and as a navigation's and a synced pattern's first child. */
    static final BlockHooks FIRST = new BlockHooks(List.of(hooked(
            "qw/hooked",
            "{\"core/template-part\":\"first_child\",\"core/separator\":\"after\","
                    + "\"core/navigation\":\"first_child\",\"core/block\":\"first_child\"}")));

    /** The first type hooked at more anchors, and a single-instance type hooked before a separator. */
    static final BlockHooks LISTS = new BlockHooks(List.of(
            hooked(
                    "qw/hooked",
                    "{\"core/template-part\":\"first_child\",\"core/separator\":\"after\","
                            + "\"core/navigation\":\"first_child\",\"core/group\":\"last_child\","
                            + "\"core/post-content\":\"first_child\"}"),
            once("qw/once", "{\"core/separator\":\"before\"}")));

    @Test
    void aDatabasePartIsWrappedAsATemplatePartAndItsAnchorsRecordTheirTypes() {
        assertThat(FIRST.applyToTemplatePart(PART, Optional.of(post("wp_template_part", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:paragraph --><p>plain</p><!-- /wp:paragraph --><!-- wp:separator {\"met"
                                + "adata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opa"
                                + "city\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twenty"
                                + "twentyfive\"} /-->");
        // the part's own ignored list keeps the type out of its first child
        assertThat(FIRST.applyToTemplatePart(PART, Optional.of(post("wp_template_part", "[\"qw/hooked\"]")), THEME))
                .isEqualTo(
                        "<!-- wp:paragraph --><p>plain</p><!-- /wp:paragraph --><!-- wp:separator {\"metadata\":{\"ignoredHooked"
                                + "Blocks\":[\"qw/hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separa"
                                + "tor --><!-- wp:qw/hooked /--><!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twentytwentyfive\"} /-->");
    }

    @Test
    void aPatternHasNoWrapperAndItsAnchorsRecordTheirTypes() {
        assertThat(FIRST.applyToPattern(PART, THEME))
                .isEqualTo(
                        "<!-- wp:paragraph --><p>plain</p><!-- /wp:paragraph --><!-- wp:separator {\"metadata\":{\"ignoredHooked"
                                + "Blocks\":[\"qw/hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separa"
                                + "tor --><!-- wp:qw/hooked /--><!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twentytwentyfive\"} /-->");
    }

    @Test
    void listsAreMergedAndSingleInstanceTypesAreNotRecorded() {
        String content = SEPARATOR + SEPARATOR_IGNORING + SEPARATOR_OTHER + GROUP;
        assertThat(LISTS.applyToTemplatePart(content, Optional.of(post("wp_template_part", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:qw/once /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/"
                                + "hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- w"
                                + "p:qw/hooked /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\",\"other/x\"]}} --><h"
                                + "r class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:separator {\"me"
                                + "tadata\":{\"ignoredHookedBlocks\":[\"other/x\",\"qw/hooked\"],\"name\":\"S\"}} --><hr class=\"wp-block-separator"
                                + " has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- wp:group {\"metadata\":{"
                                + "\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>g</p><!"
                                + "-- /wp:paragraph --><!-- wp:qw/hooked /--></div><!-- /wp:group -->");
        assertThat(LISTS.applyToPattern(content, THEME))
                .isEqualTo(
                        "<!-- wp:qw/once /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><hr clas"
                                + "s=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- w"
                                + "p:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\",\"other/x\"]}} --><hr class=\"wp-block-sepa"
                                + "rator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:separator {\"metadata\":{\"ignoredHooke"
                                + "dBlocks\":[\"other/x\",\"qw/hooked\"],\"name\":\"S\"}} --><hr class=\"wp-block-separator has-alpha-channel-opa"
                                + "city\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- wp:group {\"metadata\":{\"ignoredHookedBlocks\":"
                                + "[\"qw/hooked\"]}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>g</p><!-- /wp:paragraph --><!"
                                + "-- wp:qw/hooked /--></div><!-- /wp:group -->");
    }

    @Test
    void thePostObjectPassRecordsNothing() {
        String content = SEPARATOR + SEPARATOR_IGNORING + SEPARATOR_OTHER + GROUP;
        assertThat(LISTS.apply(content, Optional.of(post("wp_navigation", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:qw/once /--><!-- wp:separator --><hr class=\"wp-block-separator has-alp"
                                + "ha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- wp:separator {\"metadata\":{\"ign"
                                + "oredHookedBlocks\":[\"qw/hooked\",\"other/x\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opaci"
                                + "ty\"/><!-- /wp:separator --><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"other/x\"],\"name\":\""
                                + "S\"}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/h"
                                + "ooked /--><!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>g</p><!-- /wp:paragra"
                                + "ph --><!-- wp:qw/hooked /--></div><!-- /wp:group -->");
        assertThat(LISTS.apply(content, Optional.of(post("page", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:qw/once /--><!-- wp:separator --><hr class=\"wp-block-separator has-alp"
                                + "ha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- wp:separator {\"metadata\":{\"ign"
                                + "oredHookedBlocks\":[\"qw/hooked\",\"other/x\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opaci"
                                + "ty\"/><!-- /wp:separator --><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"other/x\"],\"name\":\""
                                + "S\"}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/h"
                                + "ooked /--><!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>g</p><!-- /wp:paragra"
                                + "ph --><!-- wp:qw/hooked /--></div><!-- /wp:group -->");
    }

    @Test
    void thePostObjectPassWrapsByPostType() {
        assertThat(FIRST.apply(NAV_LINK, Optional.of(post("wp_navigation", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->");
        assertThat(FIRST.apply(NAV_LINK, Optional.of(post("page", null)), THEME))
                .isEqualTo("<!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->");
        assertThat(FIRST.apply(NAV_LINK, Optional.of(post("wp_navigation", "[\"qw/hooked\"]")), THEME))
                .isEqualTo("<!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->");
        // a template part post read as a post (the_content) is a post-content, not a template part
        BlockHooks both = new BlockHooks(List.of(
                hooked("qw/tp", "{\"core/template-part\":\"first_child\"}"),
                hooked("qw/pc", "{\"core/post-content\":\"first_child\"}")));
        assertThat(both.apply(SEPARATOR, Optional.of(post("wp_template_part", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/pc /--><!-- wp:separator --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-"
                                + "- /wp:separator -->");
    }

    @Test
    void recordsInVisitOrderAndLeavesAlreadyPresentSingleTypesOut() {
        BlockHooks before = new BlockHooks(List.of(
                hooked("qw/before", "{\"core/separator\":\"before\",\"core/group\":\"first_child\"}"),
                once("qw/once", "{\"core/separator\":\"after\",\"core/group\":\"last_child\"}")));
        assertThat(before.applyToPattern(SEPARATOR + SEPARATOR + GROUP, THEME))
                .isEqualTo(
                        "<!-- wp:qw/before /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/before\"]}} --><hr cl"
                                + "ass=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/once /--><!-- w"
                                + "p:qw/before /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/before\"]}} --><hr class=\"w"
                                + "p-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:group {\"metadata\":{\"igno"
                                + "redHookedBlocks\":[\"qw/before\"]}} --><div class=\"wp-block-group\"><!-- wp:qw/before /--><!-- wp:paragr"
                                + "aph --><p>g</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        assertThat(before.applyToPattern(SEPARATOR + "<!-- wp:qw/once /-->", THEME))
                .isEqualTo(
                        "<!-- wp:qw/before /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/before\"]}} --><hr cl"
                                + "ass=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/once /-->");
        BlockHooks four = new BlockHooks(List.of(
                hooked("qw/z-after", "{\"core/group\":\"after\",\"core/separator\":\"after\"}"),
                hooked("qw/y-last", "{\"core/group\":\"last_child\"}"),
                hooked("qw/x-first", "{\"core/group\":\"first_child\"}"),
                hooked("qw/w-before", "{\"core/group\":\"before\",\"core/separator\":\"before\"}")));
        // before, after, first child, last child; a map-shaped list keeps its text keys and counts its number keys
        // again from 0
        assertThat(four.applyToPattern(GROUP + SEPARATOR_MAP, THEME))
                .isEqualTo(
                        "<!-- wp:qw/w-before /--><!-- wp:group {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/w-before\",\"qw/z-after\""
                                + ",\"qw/x-first\",\"qw/y-last\"]}} --><div class=\"wp-block-group\"><!-- wp:qw/x-first /--><!-- wp:paragraph"
                                + " --><p>g</p><!-- /wp:paragraph --><!-- wp:qw/y-last /--></div><!-- /wp:group --><!-- wp:qw/z-after /"
                                + "--><!-- wp:qw/w-before /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":{\"k\":\"other/x\",\"0\":\""
                                + "other/y\",\"1\":\"qw/w-before\",\"2\":\"qw/z-after\"}}} --><hr class=\"wp-block-separator has-alpha-channel-op"
                                + "acity\"/><!-- /wp:separator --><!-- wp:qw/z-after /-->");
        BlockHooks three = new BlockHooks(List.of(
                hooked("qw/all", "{\"core/group\":\"first_child\",\"core/paragraph\":\"after\"}"),
                hooked("qw/two", "{\"core/group\":\"before\"}"),
                hooked("qw/three", "{\"core/group\":\"last_child\"}")));
        assertThat(three.applyToPattern(GROUP, THEME))
                .isEqualTo(
                        "<!-- wp:qw/two /--><!-- wp:group {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/two\",\"qw/all\",\"qw/three\"]}}"
                                + " --><div class=\"wp-block-group\"><!-- wp:qw/all /--><!-- wp:paragraph {\"metadata\":{\"ignoredHookedBloc"
                                + "ks\":[\"qw/all\"]}} --><p>g</p><!-- /wp:paragraph --><!-- wp:qw/all /--><!-- wp:qw/three /--></div><!--"
                                + " /wp:group -->");
    }

    @Test
    void contentWithoutBlocksIsLeftAlone() {
        BlockHooks hooks = new BlockHooks(
                List.of(hooked("qw/hooked", "{\"core/template-part\":\"first_child\",\"core/freeform\":\"after\"}")));
        assertThat(hooks.applyToTemplatePart(
                        "Just \"text\"\n\nhere", Optional.of(post("wp_template_part", null)), THEME))
                .isEqualTo("Just \"text\"\n\nhere");
        assertThat(hooks.applyToPattern("Just \"text\"\n\nhere", THEME)).isEqualTo("Just \"text\"\n\nhere");
        assertThat(hooks.applyToTemplatePart("", Optional.of(post("wp_template_part", null)), THEME))
                .isEqualTo("");
    }

    /** A type hooked as a template part's first child and after a separator, and one as a post's first child. */
    static final BlockHooks TP = new BlockHooks(List.of(
            hooked("qw/tp", "{\"core/template-part\":\"first_child\",\"core/separator\":\"after\"}"),
            hooked("qw/pc", "{\"core/post-content\":\"first_child\"}")));

    static String separatorWithMetadata(String metadata) {
        return "<!-- wp:separator {\"metadata\":" + metadata
                + "} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator -->";
    }

    @Test
    void aTemplatePartPostReadAsAPostIsAPostContentAndReadAsAPartIsATemplatePart() {
        assertThat(TP.apply(SEPARATOR, Optional.of(post("wp_template_part", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/pc /--><!-- wp:separator --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-"
                                + "- /wp:separator --><!-- wp:qw/tp /-->");
        assertThat(TP.applyToTemplatePart(SEPARATOR, Optional.of(post("wp_template_part", null)), THEME))
                .isEqualTo(
                        "<!-- wp:qw/tp /--><!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/tp\"]}} --><hr class=\"wp-"
                                + "block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/tp /-->");
    }

    @Test
    void aFilePartTakesTheTemplatePartPassWithoutAPost() {
        // get_block_file_template of a child theme's part, and of Twenty Twenty-Five's footer
        assertThat(TP.applyToTemplatePart(
                        "<!-- wp:paragraph --><p>f</p><!-- /wp:paragraph -->" + SEPARATOR, Optional.empty(), THEME))
                .isEqualTo(
                        "<!-- wp:qw/tp /--><!-- wp:paragraph --><p>f</p><!-- /wp:paragraph --><!-- wp:separator {\"metadata\":{"
                                + "\"ignoredHookedBlocks\":[\"qw/tp\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- "
                                + "/wp:separator --><!-- wp:qw/tp /-->");
        assertThat(TP.applyToTemplatePart(
                        "<!-- wp:pattern {\"slug\":\"twentytwentyfive/footer\"} /-->\n", Optional.empty(), THEME))
                .isEqualTo("<!-- wp:qw/tp /--><!-- wp:pattern {\"slug\":\"twentytwentyfive/footer\"} /-->\n");
    }

    @Test
    void theTemplatePartPassHoldsNothingBackAroundTemplateParts() {
        BlockHooks around = new BlockHooks(List.of(
                hooked("qw/ba", "{\"core/template-part\":\"after\"}"),
                hooked("qw/bb", "{\"core/template-part\":\"before\"}")));
        // the wrapper gets the types too, so taking it off leaves its delimiters and drops the hooked blocks
        assertThat(around.applyToTemplatePart(
                        "<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph --><!-- wp:template-part {\"slug\":\"x\"} /-->",
                        Optional.of(post("wp_template_part", null)),
                        THEME))
                .isEqualTo(
                        "<!-- wp:template-part {\"theme\":\"twentytwentyfive\",\"metadata\":{\"ignoredHookedBlocks\":[\"qw/bb\",\"qw/ba\""
                                + "]}} --><!-- wp:paragraph --><p>p</p><!-- /wp:paragraph --><!-- wp:qw/bb /--><!-- wp:template-part {\""
                                + "slug\":\"x\",\"theme\":\"twentytwentyfive\",\"metadata\":{\"ignoredHookedBlocks\":[\"qw/bb\",\"qw/ba\"]}} /--><!-- "
                                + "wp:qw/ba /--><!-- /wp:template-part -->");
        BlockHooks after = new BlockHooks(List.of(hooked("qw/ba", "{\"core/template-part\":\"after\"}")));
        assertThat(after.applyToTemplatePart(
                        "<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->",
                        Optional.of(post("wp_template_part", null)),
                        THEME))
                .isEqualTo("<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph --><!-- /wp:template-part -->");
        // a pattern and a post hold nothing back around a nested part either; only the post-object wrapper is spared
        assertThat(after.applyToPattern("<!-- wp:template-part {\"slug\":\"x\"} /-->", THEME))
                .isEqualTo(
                        "<!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twentytwentyfive\",\"metadata\":{\"ignoredHookedBlocks\":[\"qw/"
                                + "ba\"]}} /--><!-- wp:qw/ba /-->");
        assertThat(after.apply("<!-- wp:template-part {\"slug\":\"x\"} /-->", Optional.of(post("page", null)), THEME))
                .isEqualTo(
                        "<!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twentytwentyfive\"} /--><!-- wp:qw/ba /-->");
    }

    @Test
    void aListMetadataKeepsItsItemsAsWordPressWritesThem() {
        assertThat(TP.applyToPattern(separatorWithMetadata("[\"a\"]"), THEME))
                .isEqualTo(
                        "<!-- wp:separator {\"metadata\":{\"0\":\"a\",\"ignoredHookedBlocks\":[\"qw/tp\"]}} --><hr class=\"wp-block-sepa"
                                + "rator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/tp /-->");
        // false, null, an empty list and a null ignored list all become the written list
        for (String metadata : List.of("false", "null", "[]", "{\"ignoredHookedBlocks\":null}")) {
            assertThat(TP.applyToPattern(separatorWithMetadata(metadata), THEME))
                    .as(metadata)
                    .isEqualTo(
                            "<!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/tp\"]}} --><hr class=\"wp-block-separator ha"
                                    + "s-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/tp /-->");
        }
    }

    @Test
    void scalarMetadataOrIgnoredListsAreReplaced() {
        // WordPress stops with a type error on each of these in the recording pass (README D3)
        for (String metadata :
                List.of("\"x\"", "5", "true", "{\"ignoredHookedBlocks\":\"x\"}", "{\"ignoredHookedBlocks\":true}")) {
            assertThat(TP.applyToPattern(separatorWithMetadata(metadata), THEME))
                    .as(metadata)
                    .isEqualTo(
                            "<!-- wp:separator {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/tp\"]}} --><hr"
                                    + " class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:qw/tp /-->");
        }
    }
}
