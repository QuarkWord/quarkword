package org.quarkword.it.theme;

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

/**
 * The block themes' REST parity known differences ({@code theme-rest-parity-known-differences.txt}) and the
 * "Differences from WordPress" tables they cite name the same differences: every label an entry uses is a current row
 * of the REST extension's README or of the theme extension's README (a row that reads "(no longer a difference: ...)"
 * is not current), so an entry never cites a difference no README explains; and every current row of those tables that
 * names this file is used by at least one entry (a scenario that shows it, or a {@code none} line saying why none
 * can). Reads the files only: no application, no database.
 */
class ThemeRestKnownDifferenceLabelsTest {

    static final String FILE = "theme-rest-parity-known-differences.txt";

    static final Path KNOWN = Path.of("src", "test", "resources", FILE);

    static final List<Path> READMES = List.of(
            Path.of("..", "..", "extensions", "rest-wp-v2", "README.md"),
            Path.of("..", "..", "extensions", "theme-qute", "README.md"));

    static final String TABLE = "## Differences from WordPress";

    static final String RETIRED = "(no longer a difference";

    /** A table row: its label and its text. */
    record Row(String label, String text) {}

    @Test
    void theKnownDifferencesCiteCurrentRowsAndTheRowsNamingTheFileAreUsed() throws IOException {
        List<String> used = usedLabels(Files.readAllLines(KNOWN, StandardCharsets.UTF_8));
        List<Row> rows = new ArrayList<>();
        for (Path readme : READMES) {
            List<Row> own = rows(Files.readAllLines(readme, StandardCharsets.UTF_8));
            assertThat(own).as("rows of %s in %s", TABLE, readme).isNotEmpty();
            rows.addAll(own);
        }
        List<String> current = rows.stream().map(Row::label).toList();
        assertThat(used).as("labels used by %s", KNOWN).allMatch(ThemeRestKnownDifferenceLabelsTest::isLabel);
        assertThat(current).as("current rows of both READMEs").containsAll(used);
        List<String> naming = rows.stream()
                .filter(row -> row.text().contains(FILE))
                .map(Row::label)
                .toList();
        assertThat(used).as("labels used by %s", KNOWN).containsAll(naming);
    }

    /** The third field of each entry (scenario, aspect, label, reason), in order of first use. */
    static List<String> usedLabels(List<String> lines) {
        Set<String> labels = new LinkedHashSet<>();
        for (String line : lines) {
            String text = line.strip();
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            String[] fields = text.split("\\s+", 4);
            assertThat(fields).as("entry %s", text).hasSize(4);
            labels.add(fields[2]);
        }
        return new ArrayList<>(labels);
    }

    /** The current rows of the differences table, from its heading to the next heading: a retired row is left out. */
    static List<Row> rows(List<String> lines) {
        List<Row> rows = new ArrayList<>();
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
            if (end > 2 && !line.substring(end + 2).strip().startsWith(RETIRED)) {
                String label = line.substring(2, end).strip();
                if (!label.equals("Label") && !label.startsWith("---")) {
                    rows.add(new Row(label, line.substring(end + 2)));
                }
            }
        }
        return rows;
    }

    /** {@code D} and digits. */
    static boolean isLabel(String label) {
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
}
