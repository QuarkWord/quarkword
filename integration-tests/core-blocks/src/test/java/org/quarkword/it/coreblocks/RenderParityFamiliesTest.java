package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wprenderparity.RenderCases;

/**
 * The family filter of the render parity run: which case files it runs and which known differences it then asserts.
 * Reads the case files and the known differences only: no application, no database, no php.
 */
class RenderParityFamiliesTest {

    @Test
    void aFilterRunsTheMatchingFilesAndAssertsTheirEntriesOnly() throws Exception {
        assertThat(RenderParityDbTest.caseFiles(Optional.of(List.of("f1-*"))))
                .extracting(RenderCases::fixturesName)
                .containsExactly("base");
        assertThat(RenderParityDbTest.caseFiles(Optional.of(List.of("f1-groundwork.json"))))
                .hasSize(1);
        assertThat(RenderParityDbTest.caseFiles(Optional.of(List.of("nothing-*"))))
                .isEmpty();
        assertThat(RenderParityDbTest.caseFiles(Optional.empty())).hasSizeGreaterThanOrEqualTo(1);

        Files.createDirectories(RenderParityDbTest.OUT);
        List<String> kept = Files.readAllLines(
                RenderParityDbTest.knownDifferencesOf(RenderParityDbTest.caseFiles(Optional.of(List.of("f1-*")))));
        // the content case's entry stays; the lines no case can show are never asserted
        assertThat(kept).isNotEmpty().allMatch(line -> !line.startsWith("none ") && !line.startsWith("#"));
        assertThat(kept).anyMatch(line -> line.startsWith("content-single styles D6 "));
        assertThat(Files.readAllLines(RenderParityDbTest.knownDifferencesOf(List.of())))
                .isEmpty();
    }
}
