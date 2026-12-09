package org.quarkword.it.coreblocks;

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

// Modelled on extensions/blocks-render's KnownDifferenceLabelsTest; keep in step.
/**
 * The known differences of the core blocks' two comparisons with WordPress (this module's render parity run,
 * {@code render-parity-known-differences.txt}, and the core-blocks module's markup comparison,
 * {@code markup-parity-known-differences.txt}) and the "Differences from WordPress" table of the core-blocks README
 * name the same differences: every label an entry of either file uses is a row of the table, so an entry never cites a
 * difference the README does not explain, and every current row is used by at least one entry of the two files (a case
 * that shows it, or a {@code none} line saying why none can), so together they are complete. A row that reads "(no
 * longer a difference: ...)" keeps its number and must not be used. Each file's entries name an aspect its own
 * comparison makes. Reads the three files only: no application, no database, no php.
 */
class KnownDifferenceLabelsTest {

    /** The file {@code RenderParityDbTest} reads. */
    static final Path KNOWN = RenderParityDbTest.KNOWN;

    /** The known differences of the core-blocks module's markup comparison ({@code CoreBlocksMarkupParity}). */
    static final Path MARKUP_KNOWN = Path.of(
            "..",
            "..",
            "extensions",
            "core-blocks",
            "deployment",
            "src",
            "test",
            "resources",
            "org",
            "quarkword",
            "coreblocks",
            "deployment",
            "markup-parity-known-differences.txt");

    /** The aspects the markup comparison makes (its {@code ASPECTS}; keep in step). */
    static final List<String> MARKUP_ASPECTS = List.of(
            "html", "styles", "scriptModules", "interactivityState", "interactivityConfig", "supportCss", "footer");

    static final Path README = Path.of("..", "..", "extensions", "core-blocks", "README.md");

    static final String TABLE = "## Differences from WordPress";

    static final String RETIRED = "(no longer a difference";

    @Test
    void theKnownDifferencesAndTheReadmeNameTheSameDifferences() throws IOException {
        List<String> lines = new ArrayList<>(Files.readAllLines(KNOWN, StandardCharsets.UTF_8));
        lines.addAll(Files.readAllLines(MARKUP_KNOWN, StandardCharsets.UTF_8));
        List<String> used = usedLabels(lines);
        List<String[]> table = readmeRows(Files.readAllLines(README, StandardCharsets.UTF_8));
        List<String> rows = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (String[] row : table) {
            rows.add(row[0]);
            if (!row[1].startsWith(RETIRED)) {
                current.add(row[0]);
            }
        }

        assertThat(used)
                .as("labels used by %s and %s", KNOWN, MARKUP_KNOWN)
                .isNotEmpty()
                .allMatch(KnownDifferenceLabelsTest::isLabel);
        assertThat(rows).as("rows of %s in %s", TABLE, README).isNotEmpty().doesNotHaveDuplicates();
        assertThat(current).as("current rows of %s in %s", TABLE, README).containsAll(used);
        assertThat(used).as("labels used by %s and %s", KNOWN, MARKUP_KNOWN).containsAll(current);
    }

    @Test
    void entriesNameAKnownAspect() throws IOException {
        assertAspects(KNOWN, RenderParityDbTest.ASPECTS);
        assertAspects(MARKUP_KNOWN, MARKUP_ASPECTS);
    }

    /** Every entry of {@code file} names one of {@code aspects}. */
    private static void assertAspects(Path file, List<String> aspects) throws IOException {
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String text = line.strip();
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            assertThat(aspects)
                    .as("aspect of %s in %s", text, file)
                    .contains(fields(text).get(1));
        }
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
            if (label.equals("Label") || label.startsWith("---")) {
                continue;
            }
            rows.add(new String[] {label, line.substring(end + 2).strip()});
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
