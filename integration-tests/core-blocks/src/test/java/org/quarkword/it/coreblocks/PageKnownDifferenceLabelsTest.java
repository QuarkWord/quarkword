package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wprenderparity.CaseGlob;

/**
 * The known differences of the page cases of the render comparison ({@code page-parity-known-differences.txt}) and the
 * "Differences from WordPress" table of the theme engine's README name the same differences: every label an entry uses
 * is a current row of the table, or the tag of the later slice that closes an open gap ({@code M3h}, {@code M3j} or
 * {@code M3l}); every entry names a page aspect and a page case (or is a {@code none} line); and every current row
 * that names this file is used by an entry. Reads the files only: no application, no database, no php.
 */
class PageKnownDifferenceLabelsTest {

    static final Path KNOWN = RenderParityRun.PAGE_KNOWN;

    static final Path README = Path.of("..", "..", "extensions", "theme-qute", "README.md");

    @Test
    void theKnownDifferencesAndTheReadmeNameTheSameDifferences() throws IOException {
        List<String> used = KnownDifferenceLabelsTest.usedLabels(Files.readAllLines(KNOWN, StandardCharsets.UTF_8));
        List<String[]> table = KnownDifferenceLabelsTest.readmeRows(Files.readAllLines(README, StandardCharsets.UTF_8));
        List<String> rows = new ArrayList<>();
        List<String> current = new ArrayList<>();
        List<String> citing = new ArrayList<>();
        for (String[] row : table) {
            rows.add(row[0]);
            if (!row[1].startsWith(KnownDifferenceLabelsTest.RETIRED)) {
                current.add(row[0]);
                if (row[1].contains(KNOWN.getFileName().toString())) {
                    citing.add(row[0]);
                }
            }
        }
        List<String> labels =
                used.stream().filter(KnownDifferenceLabelsTest::isLabel).toList();

        assertThat(used).as("labels used by %s", KNOWN).allMatch(KnownDifferenceLabelsTest::isLabelOrSliceTag);
        assertThat(rows)
                .as("rows of the differences table in %s", README)
                .isNotEmpty()
                .doesNotHaveDuplicates();
        assertThat(current)
                .as("current rows of the differences table in %s", README)
                .containsAll(labels);
        assertThat(labels).as("labels used by %s", KNOWN).containsAll(citing);
    }

    @Test
    void entriesNameAPageAspectAndAPageCase() throws IOException {
        KnownDifferenceLabelsTest.assertAspects(KNOWN, RenderParityRun.PAGE_ASPECTS);
        List<String> pageCases = new ArrayList<>();
        for (Path folder : RenderParityRun.CASE_FOLDERS) {
            pageCases.addAll(RenderParityRun.idsOfMode(RenderParityRun.allCases(folder), true));
        }
        for (String entry : RenderParityRun.entries(KNOWN)) {
            String caseGlob = RenderParityRun.caseGlob(entry);
            if (caseGlob.equals("none")) {
                continue;
            }
            assertThat(pageCases)
                    .as("page cases matched by %s in %s", entry, KNOWN)
                    .anyMatch(id -> CaseGlob.matches(caseGlob, id));
        }
    }
}
