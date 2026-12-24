package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.lib.wpblocks.ParseOptions;

/**
 * The inline CSS of a block type's registered styles, as WordPress 7.1.3 adds it: to the type's own style handle, once
 * per request, printed only when a block of the type renders (its handle is queued then), whatever style class the
 * block has; a type whose style handle is not registered gets none.
 */
class BlockStyleInlineCssTest {

    static final String CHECK = "p.is-style-qw-check { list-style-type: square; }\np.is-style-qw-check b { x: 1; }";
    static final String PLAIN = "p.is-style-qw-plain { color: red; }";

    /** The styles of the paragraph type: two with inline CSS; asked once per request and type. */
    static final class Styles implements RegisteredBlockStyles {

        final List<String> asked = new ArrayList<>();

        @Override
        public boolean has(String blockName, String styleName) {
            return false;
        }

        @Override
        public List<String> inlineStyles(String blockName) {
            asked.add(blockName);
            return blockName.equals("core/paragraph") ? List.of(CHECK, PLAIN) : List.of();
        }
    }

    private static Pipeline pipeline(RegisteredBlockStyles styles) {
        return new Pipeline(
                TestBlocks.types(),
                TestBlocks.filters(List.of(), List.of()),
                ParseOptions.DEFAULTS,
                RenderBudget.DEFAULTS,
                BindingSources.none(),
                styles);
    }

    @Test
    void cssGoesOnTheTypesHandleOnceWhenItRenders() {
        Styles styles = new Styles();
        Pipeline pipeline = pipeline(styles);
        ScopeAccess.run(() -> {
            AssetCollector assets = ScopeAccess.current().assets();
            assertThat(assets.inlineStyles("wp-block-paragraph")).isEmpty();
            pipeline.doBlocks("<!-- wp:test/enq {\"out\":\"<b>x</b>\"} /-->", TestBlocks.Context.NONE);
            assertThat(assets.inlineStyles("wp-block-paragraph")).isEmpty();
            assertThat(assets.inlineStyles("qw-a")).isEmpty();
            // a paragraph without any style class still brings the type's CSS, as its handle is queued
            pipeline.doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(assets.styles()).containsExactly("qw-a", "wp-block-paragraph");
            assertThat(assets.inlineStyles("wp-block-paragraph")).containsExactly(CHECK, PLAIN);
            pipeline.doBlocks(
                    "<!-- wp:paragraph {\"className\":\"is-style-qw-check\"} --><p class=\"is-style-qw-check\">y</p>"
                            + "<!-- /wp:paragraph --><!-- wp:paragraph --><p>z</p><!-- /wp:paragraph -->",
                    TestBlocks.Context.NONE);
            assertThat(assets.inlineStyles("wp-block-paragraph")).containsExactly(CHECK, PLAIN);
            assertThat(assets.inlineStyles("wp-block-library")).isEmpty();
            return null;
        });
        assertThat(styles.asked).containsExactly("test/enq", "core/paragraph");
        // the next request starts again
        ScopeAccess.run(() -> {
            pipeline.doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(ScopeAccess.current().assets().inlineStyles("wp-block-paragraph"))
                    .containsExactly(CHECK, PLAIN);
            return null;
        });
    }

    @Test
    void anEmptyBlockLeavesItsHandleUnqueued() {
        ScopeAccess.run(() -> {
            AssetCollector assets = ScopeAccess.current().assets();
            Pipeline pipeline = pipeline(new Styles());
            assertThat(pipeline.doBlocks("<!-- wp:paragraph /-->", TestBlocks.Context.NONE))
                    .isEqualTo("");
            assertThat(assets.styles()).isEmpty();
            pipeline.doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(assets.styles()).containsExactly("wp-block-paragraph");
            assertThat(assets.inlineStyles("wp-block-paragraph")).containsExactly(CHECK, PLAIN);
            return null;
        });
    }

    @Test
    void anUnregisteredHandleGetsNoCss() {
        RequestRenderScope scope = new RequestRenderScope(handle -> handle.equals("qw-a"));
        ScopeAccess.runIn(scope, () -> {
            pipeline(new Styles())
                    .doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(scope.assets().styles()).isEmpty();
            assertThat(scope.assets().inlineStyles("wp-block-paragraph")).isEmpty();
            return null;
        });
    }

    @Test
    void theDefaultRegistersNoCss() {
        RegisteredBlockStyles none = (block, style) -> true;
        assertThat(none.inlineStyles("core/list")).isEmpty();
        ScopeAccess.run(() -> {
            pipeline(none).doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(ScopeAccess.current().assets().inlineStyles("wp-block-paragraph"))
                    .isEmpty();
            return null;
        });
    }
}
