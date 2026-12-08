package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * One render depth budget per request: every block render counts, whoever starts it, so a post that reaches itself
 * through renderers stops at the limit with an empty render instead of overflowing the thread's stack.
 */
class DepthBudgetTest {

    /** The application's default, {@code quarkword.blocks-render.max-depth}. */
    private static final int MAX = 512;

    private static final String SELF = "qw-test/self";
    private static final String LEAF = "<!-- wp:qw-test/self /-->";
    private static final String WITH_INNER = "<!-- wp:qw-test/self --><b>" + LEAF + "</b><!-- /wp:qw-test/self -->";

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

    private List<String> depthWarnings() {
        return warnings.stream()
                .map(r -> r.getParameters() == null ? r.getMessage() : String.format(r.getMessage(), r.getParameters()))
                .filter(m -> m.contains("depth limit"))
                .toList();
    }

    /**
     * A block that renders itself again, through each way a renderer can re-enter the pipeline in turn: its own
     * {@code doBlocks} of content holding it, the render API on its own parsed block, {@code BlockInstance.render} on
     * itself, and the inner render of its own inner blocks. Each call wraps what the nested render gave in
     * {@code <x>}; after {@code calls} calls it stops by itself.
     */
    private static Pipeline selfRenderingPipeline(int calls, int[] made) {
        BlockRenders[] renders = new BlockRenders[1];
        Pipeline[] pipeline = new Pipeline[1];
        BlockType self = BlockType.builder(SELF).build();
        Block withInner = WpBlocks.parse(WITH_INNER).get(0);
        BlockRenderer renderer = new TestBlocks.Renderer(SELF, true, c -> {
            int call = made[0]++;
            if (call >= calls) {
                return "<x></x>";
            }
            var block = c.block().orElseThrow();
            String nested = switch (call % 4) {
                case 0 -> pipeline[0].doBlocks(LEAF, TestBlocks.Context.NONE);
                case 1 -> renders[0].render(withInner, block.availableContext(), true);
                case 2 -> block.render();
                default ->
                    block.innerBlocks().isEmpty()
                            ? pipeline[0].doBlocks(LEAF, TestBlocks.Context.NONE)
                            : renders[0].renderInner(block, TestBlocks.object("{}"));
            };
            return "<x>" + nested + "</x>";
        });
        pipeline[0] = new Pipeline(
                BlockRendersTest.typesWith(List.of(self), Map.of(SELF, renderer)),
                TestBlocks.filters(List.of(), List.of()),
                Pipeline.parseOptions(MAX));
        renders[0] = new PipelineBlockRenders(pipeline[0]);
        return pipeline[0];
    }

    /**
     * The first block takes one level; each re-entry takes 32 (its block's level included), and the inner render one
     * more for the inner block it renders: four calls take 129 levels, so call 4m runs at 1 + 129m levels and call 15
     * at 484; its inner render would go past 512 and gives "".
     */
    private static final int SELF_CALLS = 16;

    /** A post that reaches itself through renderers, at any nesting, on an application worker's stack and half of it. */
    @Test
    void nestedReEntryThroughRenderersStopsAtTheBudgetOnAOneMegabyteThread() throws Exception {
        for (long stack : new long[] {1L << 20, 1L << 19}) {
            warnings.clear();
            int[] made = new int[1];
            Pipeline pipeline = selfRenderingPipeline(10_000, made);
            String out = onThread(
                    "self-rendering post on a " + stack / 1024 + " KB thread",
                    stack,
                    MAX,
                    () -> ScopeAccess.run(() -> pipeline.doBlocks(LEAF, TestBlocks.Context.NONE)));
            assertThat(made[0]).isEqualTo(SELF_CALLS);
            assertThat(out).isEqualTo(expectedSelfRender(SELF_CALLS));
            assertThat(depthWarnings())
                    .containsExactly("QuarkWord: block rendering stopped at the depth limit of " + MAX + " levels");
        }
    }

    /**
     * The same, cold: a fresh JVM that only interprets (its frames are several times a compiled frame's, as on the first
     * request after start-up), on a 512 KB thread and on a 1 MB one.
     */
    @Test
    void nestedReEntryFitsHalfAMegabyteInAFreshInterpretingJvm() throws Exception {
        for (long stack : new long[] {1L << 19, 1L << 20}) {
            Path java = Path.of(System.getProperty("java.home"), "bin", "java");
            Process process = new ProcessBuilder(
                            java.toString(),
                            "-Xint",
                            "-cp",
                            System.getProperty("java.class.path"),
                            Cold.class.getName(),
                            String.valueOf(stack))
                    .redirectErrorStream(true)
                    .start();
            String printed = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
            assertThat(printed).as("cold run on a %d KB thread", stack / 1024).contains("calls=" + SELF_CALLS + " ok");
        }
    }

    /** The cold run's entry point: the self-rendering post on a thread of the stack size given in bytes. */
    public static final class Cold {
        public static void main(String[] args) throws Exception {
            int[] made = new int[1];
            Pipeline pipeline = selfRenderingPipeline(10_000, made);
            String[] out = new String[1];
            Throwable[] failure = new Throwable[1];
            Thread thread = new Thread(
                    null,
                    () -> {
                        try {
                            out[0] = ScopeAccess.run(() -> pipeline.doBlocks(LEAF, TestBlocks.Context.NONE));
                        } catch (Throwable t) {
                            failure[0] = t;
                        }
                    },
                    "render-cold",
                    Long.parseLong(args[0]));
            thread.start();
            thread.join(50_000);
            boolean ok = failure[0] == null && expectedSelfRender(SELF_CALLS).equals(out[0]);
            System.out.println("calls=" + made[0] + (ok ? " ok" : " failed " + failure[0]));
        }
    }

    /** The markup of {@code calls} nested renderer calls: each wraps in x, the inner render also in its saved b. */
    private static String expectedSelfRender(int calls) {
        StringBuilder open = new StringBuilder();
        StringBuilder close = new StringBuilder();
        for (int call = 0; call < calls; call++) {
            open.append("<x>");
            close.insert(0, "</x>");
            // the last call's re-entry is refused, so it renders nothing inside its x
            if (call % 4 == 3 && call < calls - 1) {
                open.append("<b>");
                close.insert(0, "</b>");
            }
        }
        return open.append(close).toString();
    }

    @Test
    void theRequestWarnsOnceAndANewRequestStartsAFreshBudget() {
        int[] made = new int[1];
        Pipeline pipeline = selfRenderingPipeline(10_000, made);
        ScopeAccess.run(() -> {
            pipeline.doBlocks(LEAF, TestBlocks.Context.NONE);
            pipeline.doBlocks(LEAF + LEAF, TestBlocks.Context.NONE);
            // the levels are given back: a render after the stopped ones starts at the top again
            assertThat(ScopeAccess.currentImpl().renderDepth()).isZero();
            return null;
        });
        assertThat(depthWarnings()).hasSize(1);
        made[0] = 0;
        String second = ScopeAccess.run(() -> pipeline.doBlocks(LEAF, TestBlocks.Context.NONE));
        assertThat(made[0]).isEqualTo(SELF_CALLS);
        assertThat(second).startsWith("<x><x>");
        assertThat(depthWarnings()).hasSize(2);
    }

    @Test
    void aStoppedRenderQueuesNothing() {
        // test/enq queues qw-a when it renders; three test/dyn levels around it
        String nested =
                "<!-- wp:test/dyn --><!-- wp:test/dyn --><!-- wp:test/dyn --><!-- wp:test/enq {\"out\":\"E\"} /-->"
                        + "<!-- /wp:test/dyn --><!-- /wp:test/dyn --><!-- /wp:test/dyn -->";
        for (int budget : new int[] {4, 3}) {
            Pipeline pipeline = new Pipeline(
                    TestBlocks.types(), TestBlocks.filters(List.of(), List.of()), Pipeline.parseOptions(budget));
            String[] out = new String[1];
            List<String> styles = ScopeAccess.run(() -> {
                out[0] = pipeline.doBlocks(nested, TestBlocks.Context.NONE);
                return List.copyOf(ScopeAccess.current().assets().styles());
            });
            if (budget == 4) {
                assertThat(out[0]).contains(">E</div>");
                assertThat(styles).containsExactly("qw-a");
            } else {
                // the fourth level is refused: no output, no filter, no handle
                assertThat(out[0]).endsWith("\"></div></div></div>").doesNotContain("E<");
                assertThat(styles).isEmpty();
            }
        }
    }

    @Test
    void aReEntryTakesThirtyTwoLevels() {
        Pipeline pipeline =
                new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of()), Pipeline.parseOptions(64));
        BlockRenders renders = new PipelineBlockRenders(pipeline);
        Block statik = WpBlocks.parse("<!-- wp:test/static --><p>s</p><!-- /wp:test/static -->")
                .get(0);
        String content = "<!-- wp:test/static --><p>d</p><!-- /wp:test/static -->";
        ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            // at the top of the request a render takes one level
            assertThat(renders.render(statik, TestBlocks.object("{}"), true)).isEqualTo("<p>s</p>");
            scope.takeLevels(32);
            // 32 levels left: a re-entry fits exactly, through each entry point
            assertThat(renders.render(statik, TestBlocks.object("{}"), true)).isEqualTo("<p>s</p>");
            assertThat(renders.instance(statik, TestBlocks.object("{}")).render())
                    .isEqualTo("<p>s</p>");
            assertThat(pipeline.doBlocks(content, TestBlocks.Context.NONE)).isEqualTo("<p>d</p>");
            assertThat(pipeline.renderBlock(statik)).isEqualTo("<p>s</p>");
            assertThat(depthWarnings()).isEmpty();
            scope.takeLevels(1);
            // 31 left: every re-entry gives ""
            assertThat(renders.render(statik, TestBlocks.object("{}"), true)).isEmpty();
            assertThat(renders.instance(statik, TestBlocks.object("{}")).render())
                    .isEmpty();
            assertThat(pipeline.doBlocks(content, TestBlocks.Context.NONE)).isEmpty();
            assertThat(pipeline.renderBlock(statik)).isEmpty();
            assertThat(scope.renderDepth()).isEqualTo(33);
            scope.releaseLevels(33);
            return null;
        });
        assertThat(depthWarnings()).hasSize(1);
    }

    @Test
    void aNestedDoBlocksParsesWithWhatIsLeftOfTheBudget() {
        Pipeline pipeline =
                new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of()), Pipeline.parseOptions(40));
        String three = "<!-- wp:test/static --><!-- wp:test/static --><!-- wp:test/static -->x"
                + "<!-- /wp:test/static --><!-- /wp:test/static --><!-- /wp:test/static -->";
        String tooDeep = "<!-- wp:test/static -->".repeat(41) + "<!-- /wp:test/static -->".repeat(41);
        ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            scope.takeLevels(6);
            // six taken and 31 more for the re-entry: three left, so three levels parse and render
            assertThat(pipeline.doBlocks(three, TestBlocks.Context.NONE)).isEqualTo("x");
            assertThat(depthWarnings()).isEmpty();
            scope.takeLevels(1);
            // two left: the nested content is refused as a whole and renders as "", with the depth warning
            assertThat(pipeline.doBlocks("a" + three, TestBlocks.Context.NONE)).isEmpty();
            assertThat(depthWarnings()).hasSize(1);
            // content even the pipeline's own cap refuses gives "" inside a render too
            assertThat(pipeline.doBlocks(tooDeep, TestBlocks.Context.NONE)).isEmpty();
            assertThat(scope.renderDepth()).isEqualTo(7);
            scope.releaseLevels(7);
            return null;
        });
        // at the top of the request the refusal is the caller's, as before
        assertThatThrownBy(() -> ScopeAccess.run(() -> pipeline.doBlocks(tooDeep, TestBlocks.Context.NONE)))
                .isInstanceOf(BlockParseException.class);
    }

    /** A filter bean of each kind that renders blocks itself while it runs for test/static. */
    private static Pipeline reEnteringFilterPipeline(String kind, int[] calls, Pipeline[] self) {
        Supplier<String> reEnter = () -> {
            calls[0]++;
            return self[0].doBlocks(STATIC, TestBlocks.Context.NONE);
        };
        Object filter = switch (kind) {
            case "pre" ->
                (BlockPreRender) (previous, parsed, parent, scope) ->
                        "test/static".equals(parsed.name()) ? Optional.of("<p>" + reEnter.get() + "</p>") : previous;
            case "data" ->
                (BlockDataFilter) (parsed, source, parent, scope) -> {
                    if ("test/static".equals(parsed.name())) {
                        reEnter.get();
                    }
                    return parsed;
                };
            default ->
                (BlockContextFilter) (context, parsed, parent, scope) -> {
                    if ("test/static".equals(parsed.name())) {
                        reEnter.get();
                    }
                    return context;
                };
        };
        self[0] = new Pipeline(
                TestBlocks.types(), TestBlocks.filters(List.of(), List.of(filter)), Pipeline.parseOptions(MAX));
        return self[0];
    }

    private static final String STATIC = "<!-- wp:test/static --><p>s</p><!-- /wp:test/static -->";

    @Test
    void aBlockFilterThatRendersAtTheTopIsBounded() throws Exception {
        for (String kind : List.of("pre", "data", "context")) {
            warnings.clear();
            int[] calls = new int[1];
            Pipeline pipeline = reEnteringFilterPipeline(kind, calls, new Pipeline[1]);
            String out = onThread(
                    kind + " filter rendering itself",
                    1L << 20,
                    MAX,
                    () -> ScopeAccess.run(() -> pipeline.doBlocks(STATIC, TestBlocks.Context.NONE)));
            // the block holds its level while its filters run: the filter's renders are re-entries, at 1, 33, ...,
            // 481 levels, and the sixteenth's would go past 512
            assertThat(calls[0]).as(kind).isEqualTo(16);
            assertThat(depthWarnings()).as(kind).hasSize(1);
            if (kind.equals("pre")) {
                assertThat(out).isEqualTo("<p>".repeat(16) + "</p>".repeat(16));
            } else {
                assertThat(out).isEqualTo("<p>s</p>");
            }
        }
    }

    @Test
    void flatSiblingsAreNotLimited() {
        int count = 100_000;
        String content = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->\n".repeat(count);
        Pipeline pipeline =
                new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of()), Pipeline.parseOptions(MAX));
        String out = Bounded.bounded(
                "100k sibling paragraphs",
                content.length(),
                () -> ScopeAccess.run(() -> pipeline.doBlocks(content, TestBlocks.Context.NONE)));
        assertThat(out).isEqualTo("<p class=\"wp-block-paragraph\">a</p>\n".repeat(count));
        assertThat(depthWarnings()).isEmpty();
    }

    /**
     * Runs {@code work} on a thread with a {@code stack}-byte stack (1 MB is an application worker's): it finishes within
     * 10 seconds, allocates at most {@code 200 * size + 10 MB} on that thread, and throws nothing (a
     * {@link StackOverflowError} included).
     */
    private static <T> T onThread(String label, long stack, long size, Supplier<T> work) throws InterruptedException {
        Object[] result = new Object[1];
        long[] allocated = new long[1];
        Throwable[] failure = new Throwable[1];
        Thread thread = new Thread(
                null,
                () -> {
                    var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
                    long before = threads.getCurrentThreadAllocatedBytes();
                    try {
                        result[0] = work.get();
                    } catch (Throwable t) {
                        failure[0] = t;
                    }
                    allocated[0] = threads.getCurrentThreadAllocatedBytes() - before;
                },
                "render-" + stack / 1024 + "kb",
                stack);
        thread.start();
        thread.join(10_000);
        assertThat(thread.isAlive()).as("%s finished within 10 s", label).isFalse();
        assertThat(failure[0]).as(label).isNull();
        assertThat(allocated[0]).as("bytes allocated for %s", label).isLessThan(200L * size + 10_000_000L);
        @SuppressWarnings("unchecked")
        T value = (T) result[0];
        return value;
    }
}
