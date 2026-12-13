package org.quarkword.taxonomy.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * The {@code childOf} step of a term query: the descendants of a term among the query's results, as WordPress's
 * {@code _get_term_children} lists them, without recursion and in time linear in the results.
 */
class TermDescendantsTest {

    private static TermId t(long id) {
        return TermId.of(id);
    }

    /** A result term {@code id} under {@code parent} (0 for none). */
    private static TermSnapshot term(long id, long parent) {
        return new TermSnapshot(
                t(id),
                SiteId.of(1),
                "category",
                "T" + id,
                "t" + id,
                "",
                parent == 0 ? Optional.empty() : Optional.of(t(parent)),
                0,
                0);
    }

    /** The children map of {@code results}, as the stored parents give it. */
    private static Map<TermId, List<TermId>> children(List<TermSnapshot> results) {
        Map<TermId, List<TermId>> children = new HashMap<>();
        for (TermSnapshot term : results) {
            term.parent()
                    .ifPresent(parent -> children.computeIfAbsent(parent, id -> new ArrayList<>())
                            .add(term.id()));
        }
        return children;
    }

    private static List<Long> ids(List<TermSnapshot> terms) {
        return terms.stream().map(term -> term.id().value()).toList();
    }

    @Test
    void depthFirstWithSiblingsInResultOrder() {
        // results by name: 5 (under 1), 3 (under 1), 7 (under 5), 2 (top), 4 (under 3), 6 (under 2)
        List<TermSnapshot> results =
                List.of(term(5, 1), term(3, 1), term(7, 5), term(2, 0), term(4, 3), term(6, 2), term(1, 0));
        assertThat(ids(TermQueries.descendants(t(1), results, children(results))))
                .containsExactly(5L, 7L, 3L, 4L);
        assertThat(ids(TermQueries.descendants(t(3), results, children(results))))
                .containsExactly(4L);
        // a term that is nobody's parent has no descendants
        assertThat(TermQueries.descendants(t(4), results, children(results))).isEmpty();
    }

    @Test
    void aStoredLoopEndsTheWalk() {
        // 1 > 2 > 3 > 1: each term once, and the start, below its last descendant, not again
        List<TermSnapshot> results = List.of(term(1, 3), term(2, 1), term(3, 2));
        assertThat(ids(TermQueries.descendants(t(1), results, children(results))))
                .containsExactly(2L, 3L);
        // a term that is its own parent
        List<TermSnapshot> own = List.of(term(1, 1), term(2, 1));
        assertThat(ids(TermQueries.descendants(t(1), own, children(own)))).containsExactly(2L);
    }

    @Test
    void aDeepChainNeedsNoStackAndAWideTreeNoSquare() throws Exception {
        // 20,000 terms, each the only child of the one before: on a 256 KB thread a walk that recursed once per level
        // would overflow; then 200,000 children of one term, which a walk scanning every result per parent would take
        // minutes over
        int depth = 20_000;
        List<TermSnapshot> chain = new ArrayList<>();
        for (long id = 1; id <= depth; id++) {
            chain.add(term(id, id - 1));
        }
        int width = 200_000;
        List<TermSnapshot> wide = new ArrayList<>();
        wide.add(term(1, 0));
        for (long id = 2; id <= width + 1; id++) {
            wide.add(term(id, 1));
        }
        Map<TermId, List<TermId>> chainChildren = children(chain);
        Map<TermId, List<TermId>> wideChildren = children(wide);
        AtomicReference<List<TermSnapshot>> deep = new AtomicReference<>();
        AtomicReference<List<TermSnapshot>> broad = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread walker = new Thread(
                null,
                () -> {
                    try {
                        deep.set(TermQueries.descendants(t(1), chain, chainChildren));
                        broad.set(TermQueries.descendants(t(1), wide, wideChildren));
                    } catch (Throwable thrown) {
                        failure.set(thrown);
                    }
                },
                "term-descendants",
                256 * 1024);
        walker.start();
        walker.join(TimeUnit.SECONDS.toMillis(10));
        assertThat(walker.isAlive()).isFalse();
        assertThat(failure.get()).isNull();
        assertThat(deep.get()).hasSize(depth - 1);
        assertThat(deep.get().get(0).id()).isEqualTo(t(2));
        assertThat(deep.get().get(depth - 2).id()).isEqualTo(t(depth));
        assertThat(broad.get()).hasSize(width);
    }
}
