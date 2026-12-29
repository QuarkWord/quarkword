package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockAssetHandles;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.lib.wpblocks.ParseOptions;

/**
 * The inline CSS of a block type's registered styles, as WordPress 7.1.3 adds it: to the type's generated style handle
 * ({@code wp-block-x} for {@code core/x}, {@code ns-name-style} for any other name), once per request, printed only
 * when a block of the type renders (its handle is queued then), whatever style class the block has; a type whose
 * generated handle is not registered gets none here, whatever its own style handle is.
 */
class BlockStyleInlineCssTest {

    static final String CHECK = "p.is-style-qw-check { list-style-type: square; }\np.is-style-qw-check b { x: 1; }";
    static final String PLAIN = "p.is-style-qw-plain { color: red; }";
    static final String BOXED = ".is-style-qw-boxed-x{outline:2px solid blue}";

    /** The styles of the paragraph type: two with inline CSS; asked once per request and type. */
    static class Styles implements RegisteredBlockStyles {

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
        return pipeline(TestBlocks.types(), styles);
    }

    private static Pipeline pipeline(BlockTypes types, RegisteredBlockStyles styles) {
        return new Pipeline(
                types,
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
        // test/enq's generated handle (test-enq-style) is not queued: its styles are not asked for
        assertThat(styles.asked).containsExactly("core/paragraph");
        // the next request starts again
        ScopeAccess.run(() -> {
            pipeline.doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(ScopeAccess.current().assets().inlineStyles("wp-block-paragraph"))
                    .containsExactly(CHECK, PLAIN);
            return null;
        });
    }

    @Test
    void hb19GeneratedHandleRule() {
        assertThat(BlockAssetHandles.style("core/paragraph")).isEqualTo("wp-block-paragraph");
        assertThat(BlockAssetHandles.style("qw/box")).isEqualTo("qw-box-style");
        assertThat(BlockAssetHandles.style("qw/boxed")).isEqualTo("qw-boxed-style");
        assertThat(BlockAssetHandles.style("qwv/a-b")).isEqualTo("qwv-a-b-style");
        // a static type whose own style is the handle qw-boxed-css, registered and queued when it renders
        BlockType boxed = BlockType.builder("qw/boxed")
                .styleHandles(List.of("qw-boxed-css"))
                .build();
        BlockTypes base = TestBlocks.types();
        BlockTypes types = new BlockTypes(
                name -> name.equals("qw/boxed") ? Optional.of(boxed) : base.find(name),
                base::renderer,
                BlockSupports::attributes);
        RegisteredBlockStyles styles = new Styles() {
            @Override
            public List<String> inlineStyles(String blockName) {
                return blockName.equals("qw/boxed") ? List.of(BOXED) : super.inlineStyles(blockName);
            }
        };
        Set<String> registered = Set.of("wp-block-paragraph", "qw-boxed-css");
        RequestRenderScope scope = new RequestRenderScope(registered::contains);
        ScopeAccess.runIn(scope, () -> {
            pipeline(types, styles)
                    .doBlocks(
                            "<!-- wp:qw/boxed --><div class=\"wp-block-qw-boxed\">boxed</div><!-- /wp:qw/boxed -->"
                                    + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->",
                            TestBlocks.Context.NONE);
            AssetCollector assets = scope.assets();
            assertThat(assets.styles()).containsExactly("qw-boxed-css", "wp-block-paragraph");
            // the paragraph's styles on its generated handle, registered and queued
            assertThat(assets.inlineStyles("wp-block-paragraph")).containsExactly(CHECK, PLAIN);
            // the boxed type's style on no handle: its generated handle is not registered, its own is another one
            assertThat(assets.inlineStyles("qw-boxed-css")).isEmpty();
            assertThat(assets.inlineStyles("qw-boxed-style")).isEmpty();
            assertThat(assets.inlineStyles("wp-block-library")).isEmpty();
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
