package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

// Modelled on the blocks-render KnownDifferenceLabelsTest; keep in step.
/**
 * The parity skip file ({@code wp-parity-skip.txt}) and the "Differences from WordPress" table of this module's
 * README name the same differences: every label an entry uses is a row of the table, so an entry never cites a
 * difference the README does not explain, and every row is used by at least one entry (a case that shows it, or a
 * {@code none} line saying why none can), so the file is complete. A row that reads "(no longer a difference: ...)"
 * keeps its number and must not be used. Reads both files only, without php.
 */
class KnownDifferenceLabelsTest {

    /** The file {@code ThemeJsonParityTest} reads. */
    static final Path SKIPS = Path.of("src", "test", "resources", "wp-parity-skip.txt");

    static final Path README = Path.of("README.md");

    static final String TABLE = "## Differences from WordPress";

    static final String RETIRED = "(no longer a difference";

    @Test
    void theSkipFileAndTheReadmeNameTheSameDifferences() throws IOException {
        List<String> used = usedLabels(Files.readAllLines(SKIPS, StandardCharsets.UTF_8));
        List<String[]> table = readmeRows(Files.readAllLines(README, StandardCharsets.UTF_8));
        List<String> rows = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (String[] row : table) {
            rows.add(row[0]);
            if (!row[1].startsWith(RETIRED)) {
                current.add(row[0]);
            }
        }

        assertThat(used).as("labels used by %s", SKIPS).isNotEmpty().allMatch(this::isLabel);
        assertThat(rows).as("rows of %s in %s", TABLE, README).isNotEmpty().doesNotHaveDuplicates();
        assertThat(current).as("current rows of %s in %s", TABLE, README).containsAll(used);
        assertThat(used).as("labels used by %s", SKIPS).containsAll(current);
    }

    /**
     * The user-origin guard and the caps on user data are off in parity runs, so no oracle case can show them: their
     * labels are used by {@code none} lines only.
     */
    @Test
    void theGuardAndTheCapsAreNoneLinesOnly() throws IOException {
        List<String> noneLabels = new ArrayList<>();
        for (String line : Files.readAllLines(SKIPS, StandardCharsets.UTF_8)) {
            String text = line.strip();
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            List<String> fields = fields(text);
            if (fields.get(2).equals("D1") || fields.get(2).equals("D2")) {
                assertThat(fields.get(0)).as("entry %s", text).isEqualTo("none");
                noneLabels.add(fields.get(2));
            }
        }
        assertThat(noneLabels).containsExactlyInAnyOrder("D1", "D2");
    }

    /** The third field of each entry (case, aspect, label, reason), in order of first use. */
    static List<String> usedLabels(List<String> lines) {
        Set<String> labels = new LinkedHashSet<>();
        for (String line : lines) {
            String text = line.strip();
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            List<String> fields = fields(text);
            assertThat(fields).as("entry %s", text).hasSizeGreaterThanOrEqualTo(4);
            labels.add(fields.get(2));
        }
        return new ArrayList<>(labels);
    }

    /** The first two cells of each row of the differences table, from its heading to the next heading. */
    static List<String[]> readmeRows(List<String> lines) {
        List<String[]> rows = new ArrayList<>();
        boolean inTable = false;
        for (String line : lines) {
            if (line.startsWith("## ")) {
                inTable = line.strip().equals(TABLE);
                continue;
            }
            if (!inTable || !line.startsWith("| ")) {
                continue;
            }
            int end = line.indexOf(" |", 2);
            if (end <= 2) {
                continue;
            }
            String label = line.substring(2, end).strip();
            if (label.equals("#") || label.equals("Label") || label.startsWith("---")) {
                continue;
            }
            rows.add(new String[] {label, line.substring(end + 2).strip()});
        }
        return rows;
    }

    /** {@code D} and digits. */
    boolean isLabel(String label) {
        if (label.length() < 2 || label.charAt(0) != 'D') {
            return false;
        }
        for (int i = 1; i < label.length(); i++) {
            if (label.charAt(i) < '0' || label.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    private static List<String> fields(String text) {
        List<String> fields = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < text.length() && !Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            if (i > start) {
                fields.add(text.substring(start, i));
            }
        }
        return fields;
    }
}
