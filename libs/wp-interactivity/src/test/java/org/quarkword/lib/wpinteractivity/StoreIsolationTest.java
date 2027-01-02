package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.StoreTest.NODES;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Instances share nothing: one request's store, derived values and notices never reach another's. */
class StoreIsolationTest {

    private static final int THREADS = 8;
    private static final int WORKLOADS = 16;
    private static final int ROUNDS = 200;

    /** What one instance gave: its processed markup, client data, body, notices and one state value. */
    private record Outcome(String processed, String data, String body, List<Notice> notices, String value) {}

    /** The work of request {@code n}: its own namespaces, values, derived values and refused calls. */
    private static Outcome workload(int n) {
        Interactivity api = new Interactivity(InteractivityOptions.defaults(() -> "http://example.org/" + n));
        ObjectNode state = NODES.objectNode();
        state.put("n", n);
        state.putArray("list").add(n).add("x" + n);
        state.set("d", DerivedState.value(context -> NODES.numberNode(n)));
        state.set("w", DerivedState.value(context -> {
            context.state("ns" + (n % 3), (ObjectNode) NODES.objectNode().put("written", "by " + n));
            return NODES.textNode(
                    context.namespace() + " " + context.context().path("k").asText("-"));
        }));
        api.state("ns" + (n % 3), state);
        api.mergeState("shared", (ObjectNode) NODES.objectNode().put("k" + n, n));
        api.config("ns" + n, (ObjectNode) NODES.objectNode().put("c", "config " + n));
        for (int i = 0; i < n % 4; i++) {
            api.state(i % 2 == 0 ? "" : "0", (ObjectNode) NODES.objectNode().put("x", i));
        }
        api.store().recordDerived("ns" + (n % 3), "state.d" + n);
        String processed =
                api.processDirectives("<div data-wp-interactive=\"ns" + (n % 3) + "\" data-wp-context='{\"k\":"
                        + n
                        + "}'><p data-wp-text=\"state.w\">.</p><p data-wp-t"
                        + "ext=\"state.d\">.</p><p data-wp-text=\"state.wri" + "tten\">."
                        + "</p><p data-wp-bind--title=\"state.list.1\" data"
                        + "-wp-class--c=\"context.k\" data-wp-text=\"bad\">" + ".</p></div>");
        return new Outcome(
                processed,
                api.clientData().map(StoreTest::json).orElse("<none>"),
                api.clientDataJson().orElse("<none>"),
                api.notices(),
                api.stateValue("shared").map(StoreTest::json).orElse("<none>"));
    }

    @Test
    void instancesShareNothing() throws Exception {
        List<Outcome> expected = new ArrayList<>();
        for (int n = 0; n < WORKLOADS; n++) {
            expected.add(workload(n));
        }
        assertThat(expected.get(5).value()).isEqualTo("{\"k5\":5}");
        assertThat(expected.get(3).notices()).hasSize(3);
        // a derived value's write lands in its own instance and is read by the next reference
        assertThat(expected.get(5).processed()).contains(">ns2 5</p>", ">by 5</p>", "title=\"x5\"");
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<Boolean>> runs = new ArrayList<>();
            for (int round = 0; round < ROUNDS; round++) {
                for (int n = 0; n < WORKLOADS; n++) {
                    int id = n;
                    runs.add(pool.submit(() -> workload(id).equals(expected.get(id))));
                }
            }
            for (Future<Boolean> run : runs) {
                assertThat(run.get(60, TimeUnit.SECONDS)).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
