package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@code excerpt_remove_blocks} against WordPress 7.1.3's answers (RP-G101–G114): the allowed leaves, the wrappers
 * whose inner blocks are flattened, the blocks dropped whole, hidden blocks, and the kept free text. The block
 * supports are not applied yet (README D1), so where WordPress adds layout classes the saved class list is pinned.
 */
class ExcerptBlocksTest {

    private final TestChain chain = TestChain.standard();
    private final ExcerptBlocks blocks = new ExcerptBlocks(chain.pipeline());

    private String remove(String content) {
        return ScopeAccess.run(() -> blocks.remove(content));
    }

    @Test
    void contentWithoutBlocksIsUnchanged() {
        // RP-G101: has_blocks is true for the text, but it parses as one free-text chunk returned as it is
        String content = "<p>x</p>\n<!-- wp:paragraph without block marker";
        assertThat(remove(content)).isEqualTo(content);
        assertThat(remove("plain <b>text</b>")).isEqualTo("plain <b>text</b>");
    }

    @Test
    void allowedLeafIsRenderedAndOthersDropped() {
        // RP-G102
        assertThat(
                        remove(
                                "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --><!-- wp:image --><figure"
                                        + " class=\"wp-block-image\"><img src=\"x.jpg\"/></figure><!-- /wp:image --><!-- wp:test/dyn /-->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p>");
    }

    @Test
    void freeTextBetweenBlocksIsKept() {
        // RP-G103
        assertThat(remove("intro\n<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->\noutro"))
                .isEqualTo("intro\n<p class=\"wp-block-paragraph\">a</p>\noutro");
    }

    @Test
    void wrapperInnerBlocksAreRenderedWithoutTheWrapper() {
        // RP-G104
        assertThat(remove("<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>in group</p>"
                        + "<!-- /wp:paragraph --><!-- wp:image --><figure><img src=\"y\"/></figure><!-- /wp:image --></div>"
                        + "<!-- /wp:group -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">in group</p>");
    }

    @Test
    void columnsAreFlattenedRecursively() {
        // RP-G105
        assertThat(remove("<!-- wp:columns --><div class=\"wp-block-columns\"><!-- wp:column --><div"
                        + " class=\"wp-block-column\"><!-- wp:paragraph --><p>c1</p><!-- /wp:paragraph --></div>"
                        + "<!-- /wp:column --><!-- wp:column --><div class=\"wp-block-column\"><!-- wp:heading --><h2"
                        + " class=\"wp-block-heading\">h</h2><!-- /wp:heading --></div><!-- /wp:column --></div>"
                        + "<!-- /wp:columns -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">c1</p><h2 class=\"wp-block-heading\">h</h2>");
    }

    @Test
    void quoteWithLeafChildrenIsRenderedWhole() {
        // RP-G106; WordPress adds "is-layout-flow wp-block-quote-is-layout-flow" through the layout support (D1)
        assertThat(remove("<!-- wp:quote --><blockquote class=\"wp-block-quote\"><!-- wp:paragraph --><p>q</p>"
                        + "<!-- /wp:paragraph --></blockquote><!-- /wp:quote -->"))
                .isEqualTo("<blockquote class=\"wp-block-quote\"><p class=\"wp-block-paragraph\">q</p></blockquote>");
    }

    @Test
    void nonWrapperWithNestedOrDisallowedChildrenIsDropped() {
        // RP-G107
        assertThat(remove("<!-- wp:quote --><blockquote class=\"wp-block-quote\"><!-- wp:group --><div>"
                        + "<!-- wp:paragraph --><p>q</p><!-- /wp:paragraph --></div><!-- /wp:group --></blockquote>"
                        + "<!-- /wp:quote -->"))
                .isEmpty();
        // RP-G108
        assertThat(remove("<!-- wp:quote --><blockquote class=\"wp-block-quote\"><!-- wp:image --><figure><img"
                        + " src=\"z\"/></figure><!-- /wp:image --></blockquote><!-- /wp:quote -->"))
                .isEmpty();
        // RP-G109: core/list-item is not a leaf, so a list is always dropped
        assertThat(remove("<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item --><li>one</li>"
                        + "<!-- /wp:list-item --></ul><!-- /wp:list -->"))
                .isEmpty();
    }

    @Test
    void hiddenBlocksAreSkipped() {
        // RP-G110
        assertThat(remove("<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":false}} --><p>hidden</p>"
                        + "<!-- /wp:paragraph --><!-- wp:group --><div><!-- wp:paragraph"
                        + " {\"metadata\":{\"blockVisibility\":false}} --><p>hidden2</p><!-- /wp:paragraph -->"
                        + "<!-- wp:paragraph --><p>shown</p><!-- /wp:paragraph --></div><!-- /wp:group -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">shown</p>");
        // only the boolean false hides: "false", 0 and null do not
        assertThat(remove("<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":\"false\"}} --><p>a</p>"
                        + "<!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"blockVisibility\":0}} --><p>b</p>"
                        + "<!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"blockVisibility\":null}} --><p>c</p>"
                        + "<!-- /wp:paragraph -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p><p class=\"wp-block-paragraph\">b</p>"
                        + "<p class=\"wp-block-paragraph\">c</p>");
    }

    @Test
    void whitespaceInsideWrappersIsLost() {
        // RP-G111
        assertThat(remove("<!-- wp:group --><div>\n<!-- wp:group --><div>\n<!-- wp:paragraph --><p>a</p>"
                        + "<!-- /wp:paragraph -->\n\n<!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->\n</div>"
                        + "<!-- /wp:group -->\n</div><!-- /wp:group -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p><p class=\"wp-block-paragraph\">b</p>");
    }

    @Test
    void emptyWrapperIsRenderedAsABlock() {
        // RP-G112; WordPress adds "is-layout-flow wp-block-group-is-layout-flow" through the layout support (D1)
        assertThat(remove("<!-- wp:group --><div class=\"wp-block-group\"></div><!-- /wp:group -->"))
                .isEqualTo("<div class=\"wp-block-group\"></div>");
    }

    @Test
    void everyLeafTypeIsKept() {
        // RP-G113
        assertThat(remove("<!-- wp:heading --><h2>H</h2><!-- /wp:heading --><!-- wp:html --><span>raw</span>"
                        + "<!-- /wp:html --><!-- wp:preformatted --><pre>pre</pre><!-- /wp:preformatted --><!-- wp:verse -->"
                        + "<pre class=\"wp-block-verse\">v</pre><!-- /wp:verse --><!-- wp:freeform --><b>ff</b>"
                        + "<!-- /wp:freeform -->"))
                .isEqualTo("<h2 class=\"wp-block-heading\">H</h2><span>raw</span><pre>pre</pre>"
                        + "<pre class=\"wp-block-verse\">v</pre><b>ff</b>");
    }

    @Test
    void widenedListsAllowMoreTypes() {
        // RP-G114: test/dyn allowed and core/quote a wrapper
        ExcerptBlocks widened = new ExcerptBlocks(chain.pipeline(), List.of("test/dyn"), List.of("core/quote"));
        assertThat(
                        ScopeAccess.run(
                                () -> widened.remove(
                                        "<!-- wp:test/dyn /--><!-- wp:quote --><blockquote><!-- wp:group --><div><!-- wp:paragraph -->"
                                                + "<p>q</p><!-- /wp:paragraph --></div><!-- /wp:group --></blockquote><!-- /wp:quote -->")))
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"></div>"
                        + "<p class=\"wp-block-paragraph\">q</p>");
    }

    @Test
    void keptBlocksConsumeIdsAndAssets() {
        // each kept block renders through the pipeline, so its style handles are queued
        ScopeAccess.run(() -> {
            blocks.remove("<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->");
            assertThat(ScopeAccess.current().assets().styles()).containsExactly("wp-block-paragraph");
            return null;
        });
    }

    @Test
    void parseLimitLeavesTheContentAsStored() {
        // the parser's depth cap (README D11): WordPress's parser has none
        int depth = 1025;
        String content = "<!-- wp:group -->".repeat(depth) + "x" + "<!-- /wp:group -->".repeat(depth);
        assertThat(remove(content)).isEqualTo(content);
    }
}
