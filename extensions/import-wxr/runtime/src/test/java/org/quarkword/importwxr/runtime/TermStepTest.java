package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.runtime.TermEntries.Entry;
import org.quarkword.importwxr.runtime.TermEntries.Group;

/** The parts of the terms phase that need no database: problem lines and skipped kinds. */
class TermStepTest {

    @Test
    void problemsCarryTheLineWordPressPrints() {
        assertThat(TermStep.problem(entry(Group.CATEGORY, "category", "news", "News")))
                .isEqualTo(ImportProblem.about("term_failed", "news", "Failed to import category news"));
        assertThat(TermStep.problem(entry(Group.TAG, "post_tag", "t1", "T One")))
                .isEqualTo(ImportProblem.about("term_failed", "T One", "Failed to import post tag T One"));
        assertThat(TermStep.problem(entry(Group.TERM, "mystery", "x", "X")))
                .isEqualTo(ImportProblem.about("term_failed", "X", "Failed to import mystery X"));
        assertThat(TermStep.problem(entry(Group.TERM, "", "no-tax", "No Tax")))
                .isEqualTo(ImportProblem.about("term_failed", "No Tax", "Failed to import  No Tax"));
    }

    @Test
    void longNamesAreCutInProblems() {
        String cut = "n".repeat(80) + "…";

        ImportProblem problem = TermStep.problem(entry(Group.TERM, "t".repeat(500), "s".repeat(500), "n".repeat(500)));

        assertThat(problem.item()).contains(cut);
        assertThat(problem.message()).isEqualTo("Failed to import " + "t".repeat(80) + "… " + cut);
    }

    @Test
    void unknownTaxonomiesAreCountedByNameUpToALimit() {
        Counts counts = Counts.empty();
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < TermStep.MAX_UNKNOWN_KINDS + 10; i++) {
                TermStep.skipUnknownTaxonomy(counts, "ghost-" + i);
            }
        }
        TermStep.skipUnknownTaxonomy(counts, "g".repeat(500));

        assertThat(counts.skipped()).hasSize(TermStep.MAX_UNKNOWN_KINDS + 1);
        assertThat(counts.skipped("unknown_taxonomy:ghost-0")).isEqualTo(2);
        assertThat(counts.skipped("unknown_taxonomy:ghost-" + (TermStep.MAX_UNKNOWN_KINDS - 1)))
                .isEqualTo(2);
        assertThat(counts.skipped("unknown_taxonomy:ghost-" + TermStep.MAX_UNKNOWN_KINDS))
                .isZero();
        assertThat(counts.skipped("unknown_taxonomy:(others)")).isEqualTo(21);
        assertThat(counts.skipped().keySet())
                .allSatisfy(kind -> assertThat(kind.length()).isLessThan(120));
    }

    private static Entry entry(Group group, String taxonomy, String slug, String name) {
        return new Entry(group, taxonomy, slug, name, "", "", List.of(), taxonomy + ":slug:" + slug);
    }
}
