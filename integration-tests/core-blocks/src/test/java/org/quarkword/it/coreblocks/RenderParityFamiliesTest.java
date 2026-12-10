package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wprenderparity.RenderCases;

/**
 * The two render parity runs and their family filter: which case files each runs and which known differences it then
 * asserts. Reads the case files and the known differences only: no application, no database, no php.
 */
class RenderParityFamiliesTest {

    @Test
    void aFilterRunsTheMatchingFilesAndAssertsTheirEntriesOnly() throws Exception {
        RenderParityRun base = RenderParityDbTest.RUN;
        assertThat(base.caseFiles(Optional.of(List.of("f1-*"))))
                .extracting(RenderCases::fixturesName)
                .containsExactly("base");
        assertThat(base.caseFiles(Optional.of(List.of("f1-groundwork.json")))).hasSize(1);
        assertThat(base.caseFiles(Optional.of(List.of("nothing-*")))).isEmpty();
        assertThat(base.caseFiles(Optional.empty())).hasSizeGreaterThanOrEqualTo(1);

        Files.createDirectories(base.out());
        List<String> kept = Files.readAllLines(base.knownDifferencesOf(base.caseFiles(Optional.of(List.of("f1-*")))));
        // the content case's entry stays; the lines no case can show are never asserted
        assertThat(kept).isNotEmpty().allMatch(line -> !line.startsWith("none ") && !line.startsWith("#"));
        assertThat(kept).anyMatch(line -> line.startsWith("content-single styles D6 "));
        assertThat(Files.readAllLines(base.knownDifferencesOf(List.of()))).isEmpty();
    }

    @Test
    void eachRunHasItsOwnCasesFixturesAndOutput() throws Exception {
        RenderParityRun base = RenderParityDbTest.RUN;
        RenderParityRun singular = SingularRenderParityDbTest.RUN;
        assertThat(base.caseFiles(Optional.empty()))
                .isNotEmpty()
                .extracting(RenderCases::fixturesName)
                .containsOnly("base");
        assertThat(singular.caseFiles(Optional.empty()))
                .isNotEmpty()
                .extracting(RenderCases::fixturesName)
                .containsOnly("singular");
        // the same family filter picks a file of one run only
        assertThat(singular.caseFiles(Optional.of(List.of("f3-probe")))).hasSize(1);
        assertThat(base.caseFiles(Optional.of(List.of("f3-probe")))).isEmpty();
        assertThat(SingularRenderParityDbTest.caseIds())
                .isNotEmpty()
                .allMatch(id -> id.startsWith(SingularRenderParityDbTest.CASE_PREFIX));
        assertThat(base.out()).isNotEqualTo(singular.out());
        assertThat(base.cases()).isNotEqualTo(singular.cases());
    }

    @Test
    void everyEntryBelongsToTheCasesOfOneRun() throws Exception {
        assertThat(RenderParityRun.entriesOfNoOrBothFolders()).isEmpty();
        // a run asserts only the entries of its own cases: the base run's entries are not the singular run's
        Files.createDirectories(SingularRenderParityDbTest.RUN.out());
        RenderParityRun singular = SingularRenderParityDbTest.RUN;
        assertThat(Files.readAllLines(singular.knownDifferencesOf(singular.caseFiles(Optional.empty()))))
                .noneMatch(line -> line.startsWith("content-single "));
    }
}
