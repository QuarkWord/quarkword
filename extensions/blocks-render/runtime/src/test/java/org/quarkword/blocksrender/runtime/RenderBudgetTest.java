package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.smallrye.config.WithDefault;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * One render budget per request: every block render counts, and so do the characters the renders started from inside
 * a render write; once either is used up, every render started from inside a render gives {@code ""}, with one
 * warning, while the top-level call's own blocks still render.
 */
class RenderBudgetTest {

    private static final String STATIC = "<!-- wp:test/static --><p>s</p><!-- /wp:test/static -->";
    private static final String CONTENT = "<!-- wp:test/static --><p>d</p><!-- /wp:test/static -->";

    private final List<LogRecord> warnings = new CopyOnWriteArrayList<>();
    private final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record);
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void record() {
        Logger.getLogger(RequestRenderScope.class.getName()).addHandler(recorder);
    }

    @AfterEach
    void stopRecording() {
        Logger.getLogger(RequestRenderScope.class.getName()).removeHandler(recorder);
    }

    private List<String> budgetWarnings() {
        return warnings.stream()
                .map(r -> r.getParameters() == null ? r.getMessage() : String.format(r.getMessage(), r.getParameters()))
                .filter(m -> m.contains("render budget"))
                .toList();
    }

    private static Pipeline pipeline(RenderBudget budget) {
        return new Pipeline(
                TestBlocks.types(), TestBlocks.filters(List.of(), List.of()), Pipeline.parseOptions(512), budget);
    }

    @Test
    void aReEntryPastTheBlockBudgetGivesNothing() {
        Pipeline pipeline = pipeline(new RenderBudget(3, 1_000));
        BlockRenders renders = new PipelineBlockRenders(pipeline);
        Block statik = WpBlocks.parse(STATIC).get(0);
        ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            // as inside a running render
            scope.takeLevels(1);
            // each re-entered render runs one block: three fit
            for (int i = 0; i < 3; i++) {
                assertThat(renders.withinRenderBudget()).isTrue();
                assertThat(renders.render(statik, TestBlocks.object("{}"), true))
                        .isEqualTo("<p>s</p>");
            }
            assertThat(scope.blocksRendered()).isEqualTo(3);
            assertThat(budgetWarnings()).isEmpty();
            // used up: every way in gives "", and a renderer asking is told so
            assertThat(renders.withinRenderBudget()).isFalse();
            assertThat(renders.render(statik, TestBlocks.object("{}"), true)).isEmpty();
            assertThat(renders.instance(statik, TestBlocks.object("{}")).render())
                    .isEmpty();
            assertThat(renders.doBlocks(CONTENT)).isEmpty();
            assertThat(pipeline.doBlocks(CONTENT, TestBlocks.Context.NONE)).isEmpty();
            assertThat(pipeline.renderBlock(statik)).isEmpty();
            assertThat(scope.blocksRendered()).isEqualTo(3);
            scope.releaseLevels(1);
            // the top-level call's own blocks still render, and count
            assertThat(pipeline.doBlocks(CONTENT + CONTENT, TestBlocks.Context.NONE))
                    .isEqualTo("<p>d</p><p>d</p>");
            assertThat(scope.blocksRendered()).isEqualTo(5);
            return null;
        });
        assertThat(budgetWarnings())
                .containsExactly("QuarkWord: block rendering stopped at the request's render budget (3 of 3 blocks,"
                        + " 24 of 1000 characters): renders started from inside a render write nothing, and no block"
                        + " bindings source is called, from here on");
    }

    @Test
    void aReEntryPastTheOutputBudgetGivesNothing() {
        Pipeline pipeline = pipeline(new RenderBudget(1_000, 20));
        BlockRenders renders = new PipelineBlockRenders(pipeline);
        Block statik = WpBlocks.parse(STATIC).get(0);
        ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            // the top-level call's characters are not counted
            assertThat(pipeline.doBlocks(CONTENT.repeat(10), TestBlocks.Context.NONE))
                    .isEqualTo("<p>d</p>".repeat(10));
            assertThat(scope.outputWritten()).isZero();
            scope.takeLevels(1);
            // 8 characters each: after two, 16 of 20 are written, so a third starts and takes the total to 24
            for (int i = 0; i < 3; i++) {
                assertThat(renders.render(statik, TestBlocks.object("{}"), true))
                        .isEqualTo("<p>s</p>");
            }
            assertThat(scope.outputWritten()).isEqualTo(24);
            assertThat(renders.render(statik, TestBlocks.object("{}"), true)).isEmpty();
            assertThat(renders.withinRenderBudget()).isFalse();
            scope.releaseLevels(1);
            return null;
        });
        assertThat(budgetWarnings()).hasSize(1);
    }

    @Test
    void theBudgetIsAtLeastOneOfEach() {
        assertThatThrownBy(() -> RenderBudget.of(0, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("quarkword.blocks-render.max-blocks");
        assertThatThrownBy(() -> RenderBudget.of(1, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("quarkword.blocks-render.max-output");
        assertThat(RenderBudget.of(1, 1)).isEqualTo(new RenderBudget(1, 1));
    }

    @Test
    void theDefaultsAreTheConfigurationsDefaults() throws Exception {
        long blocks = Long.parseLong(BlocksRenderConfig.class
                .getMethod("maxBlocks")
                .getAnnotation(WithDefault.class)
                .value());
        long output = Long.parseLong(BlocksRenderConfig.class
                .getMethod("maxOutput")
                .getAnnotation(WithDefault.class)
                .value());
        assertThat(RenderBudget.DEFAULTS).isEqualTo(new RenderBudget(blocks, output));
    }
}
