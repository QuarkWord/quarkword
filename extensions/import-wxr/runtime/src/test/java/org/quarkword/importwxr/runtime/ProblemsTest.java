package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.quarkword.importwxr.ImportProblem;

class ProblemsTest {

    @Test
    void reservedSlotsAreLeftFreeForTheProblemsTheyAreKeptFor() {
        Problems problems = Problems.empty(5);
        problems.reserve(2);
        for (int i = 1; i <= 4; i++) {
            problems.add(ImportProblem.of("item", "item " + i));
        }
        // three fit beside the two slots, the fourth is only counted
        assertThat(problems.kept()).hasSize(3);
        problems.addReserved(ImportProblem.of("wxr:truncated", "cut off"));
        problems.addReserved(ImportProblem.of("wxr:bare_ampersand", "&"));
        // a third has no slot left
        problems.addReserved(ImportProblem.of("wxr:bare_ampersand", "& again"));
        assertThat(problems.list())
                .extracting(ImportProblem::code)
                .containsExactly("item", "item", "item", "wxr:truncated", "wxr:bare_ampersand", Problems.TOO_MANY);
        assertThat(problems.count()).isEqualTo(7);
        assertThat(problems.list().get(5).message()).isEqualTo("2 more problems were not kept.");
    }

    @Test
    void aReservationIsCappedRestoredAndCanBeLetGo() {
        Problems problems = Problems.empty(3);
        problems.reserve(10);
        problems.add(ImportProblem.of("item", "kept nowhere"));
        assertThat(problems.kept()).isEmpty();
        // a batch that rolls back gives its reserved slot back
        Problems before = problems.copy();
        problems.addReserved(ImportProblem.of("wxr:truncated", "cut off"));
        problems.restore(before);
        assertThat(problems.kept()).isEmpty();
        problems.add(ImportProblem.of("item", "still kept nowhere"));
        assertThat(problems.kept()).isEmpty();
        // let go, the slots take any problem
        problems.reserve(0);
        problems.add(ImportProblem.of("item", "kept"));
        assertThat(problems.kept()).extracting(ImportProblem::message).containsExactly("kept");
        assertThatThrownBy(() -> problems.reserve(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}
