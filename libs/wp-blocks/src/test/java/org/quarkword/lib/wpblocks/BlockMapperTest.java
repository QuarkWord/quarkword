package org.quarkword.lib.wpblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Properties;

class BlockMapperTest {

    /** Returns every block unchanged. */
    private static final UnaryOperator<Block> IDENTITY = b -> b;

    /** Returns a new instance of every block with the same markup, so every parent is rebuilt. */
    private static final UnaryOperator<Block> REBUILD = b -> b.withExtra("seen", BooleanNode.TRUE);

    private static String mapped(String doc, UnaryOperator<Block> fn) {
        return WpBlocks.serialize(BlockMapper.map(WpBlocks.parse(doc), fn));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "post_paragraphs_headings.html",
                "post_columns_nested.html",
                "post_classic.html",
                "post_mixed_classic_and_blocks.html",
                "post_reusable_block.html",
                "post_broken_closer.html"
            })
    void identityKeepsEveryByte(String name) throws IOException {
        String doc = WordPressCorpusTest.fixture(name);
        assertThat(mapped(doc, IDENTITY)).isEqualTo(doc);
        assertThat(mapped(doc, REBUILD)).isEqualTo(doc);
    }

    @Test
    void identityKeepsEveryByteOfGeneratedDocuments() {
        for (var family : List.of(
                new Family("documents", RoundTripPropertyTest.documents()),
                new Family("soup", BlockMarkupArbitraries.commentSoup()),
                new Family("delimiters", BlockMarkupArbitraries.delimiterVariants()))) {
            Properties.check("BlockMapperTest.identity." + family.name(), 2000, family.gen(), doc -> {
                assertThat(mapped(doc, IDENTITY)).isEqualTo(doc);
                assertThat(mapped(doc, REBUILD)).isEqualTo(doc);
            });
        }
    }

    private record Family(String name, Gen<String> gen) {}

    @Test
    @EnabledIfSystemProperty(named = "gutenberg.fixtures.dir", matches = ".+")
    void identityKeepsEveryByteOfGutenbergFixtures() throws Exception {
        Path dir = GutenbergFixtures.ensure();
        List<String> names = GutenbergConformanceTest.listFixtureNames(dir);
        assertThat(names).hasSizeGreaterThanOrEqualTo(GutenbergConformanceTest.MIN_FIXTURES);
        for (String name : names) {
            String doc = Files.readString(dir.resolve(name + ".html"), StandardCharsets.UTF_8);
            assertThat(mapped(doc, IDENTITY)).as(name).isEqualTo(doc);
            assertThat(mapped(doc, REBUILD)).as(name).isEqualTo(doc);
        }
    }

    @Test
    void unchangedBlocksAreTheSameInstances() {
        List<Block> blocks =
                WpBlocks.parse("<!-- wp:group --><div><!-- wp:image {\"id\":10} /--></div><!-- /wp:group -->");
        List<Block> out = BlockMapper.map(blocks, IDENTITY);
        assertThat(out.get(0)).isSameAs(blocks.get(0));
    }

    @Test
    void changingAChildKeepsTheParentDelimiterBytes() {
        String doc = "<!-- wp:group {\"a\" : 1} --><div><!-- wp:image {\"id\":10} /--></div><!-- /wp:group -->";
        UnaryOperator<Block> remap =
                b -> "core/image".equals(b.name()) ? b.withAttribute("id", IntNode.valueOf(12)) : b;
        assertThat(mapped(doc, remap))
                .isEqualTo("<!-- wp:group {\"a\" : 1} --><div><!-- wp:image {\"id\":12} /--></div><!-- /wp:group -->");
    }

    @Test
    void childrenArePassedBeforeTheirParentAndTheParentSeesTheNewChildren() {
        String doc = "<!-- wp:a --><!-- wp:b --><!-- wp:c /--><!-- /wp:b --><!-- wp:d /--><!-- /wp:a -->x";
        List<String> order = new ArrayList<>();
        List<Block> out = BlockMapper.map(WpBlocks.parse(doc), b -> {
            order.add(b.isFreeform() ? "freeform" : b.name());
            if ("core/c".equals(b.name())) {
                return b.withAttribute("k", IntNode.valueOf(1));
            }
            if ("core/a".equals(b.name())) {
                assertThat(b.innerBlocks().get(0).innerBlocks().get(0).attribute("k"))
                        .isEqualTo(IntNode.valueOf(1));
            }
            return b;
        });
        assertThat(order).containsExactly("core/c", "core/b", "core/d", "core/a", "freeform");
        assertThat(WpBlocks.serialize(out))
                .isEqualTo("<!-- wp:a --><!-- wp:b --><!-- wp:c {\"k\":1} /--><!-- /wp:b -->"
                        + "<!-- wp:d /--><!-- /wp:a -->x");
    }

    @Test
    void textBetweenChildrenAndOddClosersAreKept() {
        String doc = "<!-- wp:columns  {\"x\":1}  -->\n<div>\n<!-- wp:column -->\n<p>a</p>\n<!-- /wp:column -->\n"
                + "<!-- wp:column -->\n<p>b</p>\n<!-- /wp:column -->\n</div>\n<!--   /wp:columns   -->";
        UnaryOperator<Block> tag =
                b -> "core/column".equals(b.name()) ? b.withAttribute("width", IntNode.valueOf(50)) : b;
        assertThat(mapped(doc, tag))
                .isEqualTo("<!-- wp:columns  {\"x\":1}  -->\n<div>\n<!-- wp:column {\"width\":50} -->\n<p>a</p>\n"
                        + "<!-- /wp:column -->\n<!-- wp:column {\"width\":50} -->\n<p>b</p>\n<!-- /wp:column -->\n"
                        + "</div>\n<!--   /wp:columns   -->");
    }

    @Test
    void aParentLeftOpenKeepsItsMissingCloser() {
        String doc = "<!-- wp:a -->x<!-- wp:b {\"id\":1} /-->z<!-- wp:c -->w";
        UnaryOperator<Block> remap = b -> "core/b".equals(b.name()) ? b.withAttribute("id", IntNode.valueOf(2)) : b;
        assertThat(mapped(doc, remap)).isEqualTo("<!-- wp:a -->x<!-- wp:b {\"id\":2} /-->z<!-- wp:c -->w");
    }

    @Test
    void recoveredCopiesAreNotPassed() {
        String doc = "p<!-- wp:a -->x<!-- wp:b -->y<!-- wp:c /-->z";
        List<Block> blocks = WpBlocks.parse(doc);
        assertThat(blocks).extracting(Block::isRecoveredCopy).containsExactly(true, true, false, false);
        List<Block> passed = new ArrayList<>();
        List<Block> out = BlockMapper.map(blocks, b -> {
            passed.add(b);
            return REBUILD.apply(b);
        });
        assertThat(passed).noneMatch(Block::isRecoveredCopy);
        assertThat(passed).extracting(Block::name).containsExactly(null, "core/a");
        assertThat(out.get(0)).isSameAs(blocks.get(0));
        assertThat(out.get(1)).isSameAs(blocks.get(1));
        assertThat(WpBlocks.serialize(out)).isEqualTo(doc);
    }

    @Test
    void aNullResultIsRefused() {
        assertThatThrownBy(() -> BlockMapper.map(WpBlocks.parse("<!-- wp:a /-->"), b -> null))
                .isInstanceOf(NullPointerException.class);
    }
}
