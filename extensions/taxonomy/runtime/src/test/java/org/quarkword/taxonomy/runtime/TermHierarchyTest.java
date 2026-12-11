package org.quarkword.taxonomy.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.quarkword.core.TermId;

class TermHierarchyTest {

    private static TermId t(long id) {
        return TermId.of(id);
    }

    /** A (1) > B (2) > C (3). */
    private static final Map<TermId, TermId> PARENTS = Map.of(t(2), t(1), t(3), t(2));

    private static Optional<TermId> stored(TermId id) {
        return Optional.ofNullable(PARENTS.get(id));
    }

    @Test
    void aParentThatIsADescendantIsDropped() {
        assertThat(TermHierarchy.check(t(1), Optional.of(t(3)), TermHierarchyTest::stored))
                .isEqualTo(new TermHierarchy.Decision(Optional.empty(), List.of()));
        assertThat(TermHierarchy.check(t(2), Optional.of(t(2)), TermHierarchyTest::stored)
                        .parent())
                .isEmpty();
        assertThat(TermHierarchy.check(t(3), Optional.of(t(1)), TermHierarchyTest::stored))
                .isEqualTo(new TermHierarchy.Decision(Optional.of(t(1)), List.of()));
    }

    @Test
    void aLoopFurtherUpIsCutAndTheParentKept() {
        Map<TermId, TermId> loop = new HashMap<>(Map.of(t(5), t(6), t(6), t(5)));
        TermHierarchy.Decision decision =
                TermHierarchy.check(t(9), Optional.of(t(5)), id -> Optional.ofNullable(loop.get(id)));
        assertThat(decision.parent()).contains(t(5));
        assertThat(decision.cut()).containsExactly(t(5), t(6));
    }

    @Test
    void ancestorsRunFromTheParentToTheRoot() {
        assertThat(TermHierarchy.ancestors(t(3), TermHierarchyTest::stored)).containsExactly(t(2), t(1));
        assertThat(TermHierarchy.ancestors(t(1), TermHierarchyTest::stored)).isEmpty();
        Map<TermId, TermId> loop = Map.of(t(7), t(8), t(8), t(7));
        assertThat(TermHierarchy.ancestors(t(7), id -> Optional.ofNullable(loop.get(id))))
                .containsExactly(t(8), t(7));
    }

    @Test
    void childrenListDirectChildrenThenEachChildsDescendants() {
        // A (1) has B (2) and C (3); B has D (4); D has E (5); C has F (6)
        Map<TermId, List<TermId>> children = Map.of(
                t(1), List.of(t(2), t(3)),
                t(2), List.of(t(4)),
                t(4), List.of(t(5)),
                t(3), List.of(t(6)));
        assertThat(TermHierarchy.children(t(1), children)).containsExactly(t(2), t(3), t(4), t(5), t(6));
        assertThat(TermHierarchy.children(t(5), children)).isEmpty();
        Map<TermId, List<TermId>> loop = Map.of(t(1), List.of(t(2)), t(2), List.of(t(1)));
        assertThat(TermHierarchy.children(t(1), loop)).containsExactly(t(2));
        // a term stored as its own parent is listed among its own children, once
        Map<TermId, List<TermId>> own = Map.of(t(1), List.of(t(1), t(2)));
        assertThat(TermHierarchy.children(t(1), own)).containsExactly(t(1), t(2));
    }

    @Test
    void deepChainIsLinear() {
        // 300,000 terms, each the parent of the next; checking each step against the listed ones one by one would
        // take minutes, a set takes milliseconds
        int depth = 300_000;
        List<TermId> chain = assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () -> TermHierarchy.ancestors(
                        t(depth), id -> id.value() > 1 ? Optional.of(t(id.value() - 1)) : Optional.empty()));
        assertThat(chain).hasSize(299_999);
        assertThat(chain.get(0)).isEqualTo(t(299_999));
        assertThat(chain.get(chain.size() - 1)).isEqualTo(t(1));

        // the same chain closed into a loop: the walk lists every term once, the term itself last, then stops
        List<TermId> loop = assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () -> TermHierarchy.ancestors(
                        t(depth), id -> Optional.of(id.value() > 1 ? t(id.value() - 1) : t(depth))));
        assertThat(loop).hasSize(300_000);
        assertThat(loop.get(299_998)).isEqualTo(t(1));
        assertThat(loop.get(299_999)).isEqualTo(t(depth));
    }

    @Test
    void deepChildrenNeedNoStack() throws Exception {
        // 20,000 terms, each the only child of the one before, and the last one the parent of the first: on a
        // 256 KB thread a walk that recursed once per level would overflow
        int depth = 20_000;
        Map<TermId, List<TermId>> children = new HashMap<>();
        for (long id = 1; id < depth; id++) {
            children.put(t(id), List.of(t(id + 1)));
        }
        children.put(t(depth), List.of(t(1)));
        AtomicReference<List<TermId>> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread walker = new Thread(
                null,
                () -> {
                    try {
                        result.set(TermHierarchy.children(t(1), children));
                    } catch (Throwable thrown) {
                        failure.set(thrown);
                    }
                },
                "term-children",
                256 * 1024);
        walker.start();
        walker.join(TimeUnit.SECONDS.toMillis(10));
        assertThat(walker.isAlive()).isFalse();
        assertThat(failure.get()).isNull();
        List<TermId> walked = result.get();
        assertThat(walked).hasSize(19_999);
        assertThat(walked.get(0)).isEqualTo(t(2));
        assertThat(walked.get(19_998)).isEqualTo(t(depth));
    }

    @Test
    void childrenOfSeveralBranchesKeepTheirOrderWithoutRecursion() {
        // A (1) has B (2), C (3) and D (4); B has E (5) and F (6); E has G (7); C has H (8) and also E, listed
        // under B already; D has B again
        Map<TermId, List<TermId>> children = Map.of(
                t(1), List.of(t(2), t(3), t(4)),
                t(2), List.of(t(5), t(6)),
                t(5), List.of(t(7)),
                t(3), List.of(t(8), t(5)),
                t(4), List.of(t(2)));
        assertThat(TermHierarchy.children(t(1), children)).containsExactly(t(2), t(3), t(4), t(5), t(6), t(7), t(8));
    }
}
