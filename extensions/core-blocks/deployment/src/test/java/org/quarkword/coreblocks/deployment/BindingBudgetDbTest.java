package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.metaKey;
import static org.quarkword.coreblocks.deployment.BindingRequests.p;
import static org.quarkword.coreblocks.deployment.BindingRequests.paragraph;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * Bound values count against the request's render budget (blocks-render D11), on both databases: with
 * {@code quarkword.blocks-render.max-output} at 1 MiB, a post template over 30 posts whose items each bind a 64 KB
 * meta value stops once the request has written that much. The later items write nothing, a source in them is never
 * called, and the request logs one budget warning. A synced pattern's overrides count the same way: once they have
 * used the budget, the pattern's next bound block keeps its saved value and the later references write nothing, with
 * one warning. WordPress has no such budget.
 */
class BindingBudgetDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    BindingBudgetDbTest.class,
                    BindingBudgetDbTest.Counting.class,
                    BindingRequests.class,
                    BindingRequests.MetaKeys.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.blocks-render.max-output", "1048576");

    /** A test source that counts its calls and gives {@code counted}. */
    @ApplicationScoped
    public static class Counting implements BlockBindingSource {
        private final AtomicInteger calls = new AtomicInteger();

        /** The calls so far (a method, as the bean is reached through its client proxy). */
        int calls() {
            return calls.get();
        }

        void reset() {
            calls.set(0);
        }

        @Override
        public String name() {
            return "qw-test/count";
        }

        @Override
        public String label() {
            return "Count";
        }

        @Override
        public BindingValue value(BindingCall call) {
            calls.incrementAndGet();
            return BindingValue.text("counted");
        }
    }

    private static final int POSTS = 30;

    private static final String VALUE = "x".repeat(64 * 1024);

    /** Half the budget: two such overrides use it up. */
    private static final String OVERRIDE = "y".repeat(512 * 1024);

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    Counting counting;

    private final List<String> warnings = new CopyOnWriteArrayList<>();

    private final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(String.valueOf(record.getMessage()));
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    private static final String SCOPE_LOGGER = "org.quarkword.blocksrender.runtime.RequestRenderScope";

    @AfterEach
    void cleanUp() throws Exception {
        Logger.getLogger(SCOPE_LOGGER).removeHandler(recorder);
        // the extension keeps one instance of the class for all its tests
        warnings.clear();
        fixtures.cleanUp();
    }

    @Test
    void boundValuesCountAgainstTheRenderBudget() throws Exception {
        TermSnapshot category = fixtures.category("Large", 0);
        for (int i = 0; i < POSTS; i++) {
            PostSnapshot post = fixtures.create(PostFixtures.post(String.format("Post %02d", i), "")
                    .dateGmt(Instant.parse("2025-01-01T10:00:00Z").plusSeconds(i)));
            fixtures.terms(post, "category", category.id());
            fixtures.meta(post, "pub", TextNode.valueOf(VALUE));
        }
        String loop = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":" + POSTS + ",\"postType\":\"post\","
                + "\"order\":\"asc\",\"orderBy\":\"title\",\"inherit\":false,\"taxQuery\":{\"category\":["
                + category.id().value() + "]}}} --><div class=\"wp-block-query\"><!-- wp:post-template -->"
                + paragraph(metaKey("pub"), "Saved") + paragraph("{\"source\":\"qw-test/count\"}", "Saved")
                + "<!-- /wp:post-template --></div><!-- /wp:query -->";
        Logger.getLogger(SCOPE_LOGGER).addHandler(recorder);
        counting.reset();
        String html = requests.render(loop, Optional.empty());
        List<String> paragraphs = BindingRequests.paragraphs(html);
        int written = 0;
        while (written * 2 + 1 < paragraphs.size()
                && paragraphs.get(written * 2).equals(p(VALUE))
                && paragraphs.get(written * 2 + 1).equals(p("counted"))) {
            written++;
        }
        // every item within the budget has both values; none after it writes anything
        assertThat(paragraphs).hasSize(written * 2);
        assertThat(written).isBetween(1, POSTS - 1);
        assertThat(counting.calls()).isEqualTo(written);
        assertThat(html.length()).isLessThan(2 * 1024 * 1024);
        assertThat(warnings)
                .filteredOn(message -> message.contains("render budget"))
                .hasSize(1);
    }

    /**
     * One synced pattern of three blocks named {@code a}, {@code b} and {@code c}, referenced three times, each
     * reference overriding every block with 512 KB: the first two overrides use the 1 MiB budget, so the third block
     * keeps its saved text and the second and third references, entered past the budget, write nothing.
     */
    @Test
    void patternOverridesCountAgainstTheRenderBudget() throws Exception {
        PostSnapshot pattern = fixtures.syncedPattern(named("a") + named("b") + named("c"), "publish", "");
        String override = "{\"content\":\"" + OVERRIDE + "\"}";
        String ref = "<!-- wp:block {\"ref\":" + pattern.id().value() + ",\"content\":{\"a\":" + override + ",\"b\":"
                + override + ",\"c\":" + override + "}} /-->";
        Logger.getLogger(SCOPE_LOGGER).addHandler(recorder);
        String html = requests.render(ref.repeat(3), Optional.empty());
        assertThat(BindingRequests.paragraphs(html)).containsExactly(p(OVERRIDE), p(OVERRIDE), p("Original"));
        assertThat(warnings)
                .filteredOn(message -> message.contains("render budget"))
                .hasSize(1);
    }

    private static String named(String name) {
        return "<!-- wp:paragraph {\"metadata\":{\"name\":\"" + name + "\",\"bindings\":{\"__default\":{\"source\":"
                + "\"core/pattern-overrides\"}}}} --><p>Original</p><!-- /wp:paragraph -->";
    }
}
