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
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.RenderPost;

/**
 * The block-hooks pass WordPress 7.1.3 runs over a block template when {@code get_block_templates} reads it, from the
 * database or from a theme file, against php runs on the theme {@code qwhybrid} and its child {@code qwhybridkid}: no
 * wrapper (a type hooked around {@code core/post-content} is placed as around any block, and a database row's
 * {@code _wp_ignored_hooked_blocks} meta changes nothing), the hooked blocks inserted, every anchor's hooked types
 * written into its {@code metadata.ignoredHookedBlocks}, and the active stylesheet given to every template part
 * without a theme.
 */
class BlockHooksTemplateTest {

    static final ObjectMapper JSON = new ObjectMapper();

    static final String PARTS =
            "<!-- wp:template-part {\"slug\":\"header\"} /--><!-- wp:template-part {\"slug\":\"footer\",\"theme\":\"other\"} /-->";

    /** A type hooked after every paragraph. */
    static final BlockHooks AFTER_PARAGRAPH =
            new BlockHooks(List.of(hooked("qw/hooked", "{\"core/paragraph\":\"after\"}")));

    /** Three types hooked around and inside {@code core/post-content}. */
    static final BlockHooks AROUND_POST_CONTENT = new BlockHooks(List.of(
            hooked("qw/first", "{\"core/post-content\":\"first_child\"}"),
            hooked("qw/pc", "{\"core/post-content\":\"after\"}"),
            hooked("qw/last", "{\"core/post-content\":\"last_child\"}")));

    static BlockType hooked(String name, String hooks) {
        return BlockType.builder(name).blockHooks(object(hooks)).build();
    }

    static ObjectNode object(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** A {@code wp_template} row, with the {@code _wp_ignored_hooked_blocks} meta when {@code ignored} is given. */
    static Optional<RenderPost> row(String ignored) {
        Map<String, List<JsonNode>> meta = ignored == null
                ? Map.of()
                : Map.of(BlockHooks.IGNORED_HOOKED_BLOCKS_META, List.of(TextNode.valueOf(ignored)));
        return Optional.of(TestBlocks.post(9, "wp_template", meta));
    }

    @Test
    void hookedBlocksAreInsertedAndRecordedOnEveryTemplate() {
        // a database row whose meta names the hooked type: the type is still inserted
        assertThat(AFTER_PARAGRAPH.applyToTemplate(
                        "<!-- wp:paragraph --><p>db single-post</p><!-- /wp:paragraph -->",
                        row("[\"qw/hooked\"]"),
                        "qwhybrid"))
                .isEqualTo("<!-- wp:paragraph {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><p>db"
                        + " single-post</p><!-- /wp:paragraph --><!-- wp:qw/hooked /-->");
        // a database row without the meta, with a template part
        assertThat(AFTER_PARAGRAPH.applyToTemplate(
                        "<!-- wp:paragraph --><p>db single</p><!-- /wp:paragraph --><!-- wp:template-part"
                                + " {\"slug\":\"header\"} /-->",
                        row(null),
                        "qwhybrid"))
                .isEqualTo("<!-- wp:paragraph {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><p>db"
                        + " single</p><!-- /wp:paragraph --><!-- wp:qw/hooked /--><!-- wp:template-part"
                        + " {\"slug\":\"header\",\"theme\":\"qwhybrid\"} /-->");
        // a theme file: its final line feed stays
        assertThat(AFTER_PARAGRAPH.applyToTemplate(
                        "<!-- wp:paragraph --><p>qwhybrid file page</p><!-- /wp:paragraph -->\n",
                        Optional.empty(),
                        "qwhybrid"))
                .isEqualTo("<!-- wp:paragraph {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><p>qwhybrid"
                        + " file page</p><!-- /wp:paragraph --><!-- wp:qw/hooked /-->\n");
    }

    @Test
    void noWrapperStandsForTheTemplate() {
        String stored = "<!-- wp:post-content /--><!-- wp:paragraph --><p>db single</p><!-- /wp:paragraph -->";
        String expected = "<!-- wp:post-content {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/pc\"]}} /--><!-- wp:qw/pc"
                + " /--><!-- wp:paragraph --><p>db single</p><!-- /wp:paragraph -->";
        assertThat(AROUND_POST_CONTENT.applyToTemplate(stored, row(null), "qwhybrid"))
                .isEqualTo(expected);
        // the meta of the row names a type hooked as the post content's first child: nothing changes
        assertThat(AROUND_POST_CONTENT.applyToTemplate(
                        stored.replace("db single", "db single-post"), row("[\"qw/first\"]"), "qwhybrid"))
                .isEqualTo(expected.replace("db single", "db single-post"));
        assertThat(AROUND_POST_CONTENT.applyToTemplate(
                        "<!-- wp:post-content /--><!-- wp:paragraph --><p>file hooks</p><!-- /wp:paragraph -->\n",
                        Optional.empty(),
                        "qwhybrid"))
                .isEqualTo("<!-- wp:post-content {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/pc\"]}} /--><!--"
                        + " wp:qw/pc /--><!-- wp:paragraph --><p>file hooks</p><!-- /wp:paragraph -->\n");
    }

    @Test
    void theActiveStylesheetOnTemplatePartsWithoutATheme() {
        BlockHooks none = new BlockHooks(List.of());
        assertThat(none.applyToTemplate(PARTS, row(null), "qwhybrid"))
                .isEqualTo(
                        "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwhybrid\"} /--><!-- wp:template-part"
                                + " {\"slug\":\"footer\",\"theme\":\"other\"} /-->");
        assertThat(none.applyToTemplate(PARTS + "\n", Optional.empty(), "qwhybridkid"))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwhybridkid\"} /--><!--"
                        + " wp:template-part {\"slug\":\"footer\",\"theme\":\"other\"} /-->\n");
    }

    @Test
    void theRenderApiRunsThePassWithTheActiveStylesheet() {
        BlockRenders renders = new PipelineBlockRenders(TestBlocks.pipeline(), AFTER_PARAGRAPH, () -> "qwhybrid");
        assertThat(renders.applyBlockHooksToTemplate(
                        "<!-- wp:paragraph --><p>qwhybrid file page</p><!-- /wp:paragraph -->\n", Optional.empty()))
                .isEqualTo("<!-- wp:paragraph {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><p>qwhybrid"
                        + " file page</p><!-- /wp:paragraph --><!-- wp:qw/hooked /-->\n");
        BlockRenders kid =
                new PipelineBlockRenders(TestBlocks.pipeline(), new BlockHooks(List.of()), () -> "qwhybridkid");
        assertThat(kid.applyBlockHooksToTemplate(PARTS + "\n", Optional.empty()))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwhybridkid\"} /--><!--"
                        + " wp:template-part {\"slug\":\"footer\",\"theme\":\"other\"} /-->\n");
    }
}
