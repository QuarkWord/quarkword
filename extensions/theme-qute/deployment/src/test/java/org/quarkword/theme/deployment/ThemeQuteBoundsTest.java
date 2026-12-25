package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.runtime.patterns.PatternFiles;

/**
 * The build's check of theme Qute files past the usual sizes finishes within a minute per theme root and never stops
 * the build with anything but a problem naming the file. The first case runs first in its class, which has a JVM of
 * its own, so its time includes the first parse.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ThemeQuteBoundsTest {

    private static final Duration LIMIT = Duration.ofSeconds(60);

    private static final int MEBIBYTES = 4 * 1024 * 1024;

    private static final int PATTERN_FILES = 5_000;

    /** The 5,000 pattern files take about a tenth of a second here: a bound of more than eight times that. */
    private static final Duration PATTERNS_LIMIT = Duration.ofSeconds(5);

    private static final Path WORK = Path.of("target/theme-qute-bounds").toAbsolutePath();

    @Test
    @Order(1)
    void aFourMebibyteFileIsCheckedInTime() throws IOException {
        StringBuilder text = new StringBuilder(MEBIBYTES + 64);
        while (text.length() < MEBIBYTES) {
            text.append("<p>{site.name} {#if request.search}{request.searchQuery}{/if}</p>\n");
        }
        Path root = theme("big", text.toString());
        List<String> problems = assertTimeoutPreemptively(LIMIT, () -> check(root));
        assertThat(problems).isEmpty();
        // the same size, every line a problem: the problems are cut, the file is still checked in time
        StringBuilder bad = new StringBuilder(MEBIBYTES + 64);
        while (bad.length() < MEBIBYTES) {
            bad.append("{config:x}{site.nosuch}\n");
        }
        Path badRoot = theme("bigbad", bad.toString());
        List<String> badProblems = assertTimeoutPreemptively(LIMIT, () -> check(badRoot));
        assertThat(badProblems).hasSize(21);
        assertThat(badProblems.get(0))
                .isEqualTo(badRoot + "/qwbounds/qute/index.html: line 1: the namespace config: is not available to a"
                        + " theme file, in {config:x}");
        assertThat(badProblems.get(1))
                .isEqualTo(badRoot + "/qwbounds/qute/index.html: line 1: site has no member" + " nosuch");
        assertThat(badProblems.get(20))
                .startsWith(badRoot + "/qwbounds/qute/index.html: and ")
                .endsWith(" more problems");
    }

    @Test
    @Order(2)
    void twoHundredNestedSectionsAreCheckedInTime() throws IOException {
        String text = "{#if request.search}\n".repeat(200) + "{site.name}\n" + "{/if}\n".repeat(200);
        Path root = theme("nested", text);
        assertThat(assertTimeoutPreemptively(LIMIT, () -> check(root))).isEmpty();
        // the same nesting with a name outside the API at the bottom: its line is named
        Path bad = theme("nestedbad", "{#if request.search}\n".repeat(200) + "{site.nosuch}\n" + "{/if}\n".repeat(200));
        assertThat(assertTimeoutPreemptively(LIMIT, () -> check(bad)))
                .containsExactly(bad + "/qwbounds/qute/index.html: line 201: site has no member nosuch");
    }

    @Test
    @Order(3)
    void nestingPastTheParserIsAProblem() throws IOException {
        String text = "{#if request.search}".repeat(100_000) + "x" + "{/if}".repeat(100_000);
        Path root = theme("deep", text);
        assertThat(assertTimeoutPreemptively(LIMIT, () -> check(root)))
                .containsExactly(
                        root + "/qwbounds/qute/index.html: line 1: the sections are nested too deeply to be parsed");
    }

    @Test
    @Order(4)
    void aFileTooLargeToBeReadIsAProblem() throws IOException {
        Path root = theme("large", "");
        try (RandomAccessFile file =
                new RandomAccessFile(root.resolve("qwbounds/qute/index.html").toFile(), "rw")) {
            // sparse: no disk space is used
            file.setLength(ThemeFile.READ_LIMIT + 1);
        }
        assertThat(assertTimeoutPreemptively(LIMIT, () -> check(root)))
                .containsExactly(root + "/qwbounds/qute/index.html: larger than 67108864 bytes, so it is never read");
    }

    @Test
    @Order(5)
    void aFileThatCannotBeReadIsAProblem() throws IOException {
        Path root = theme("unreadable", "{site.name}\n");
        Path index = root.resolve("qwbounds/qute/index.html");
        Files.setPosixFilePermissions(index, Set.of());
        try {
            // a user who reads every file (root) cannot make one unreadable: nothing to check then
            assumeFalse(Files.isReadable(index));
            assertThat(check(root))
                    .singleElement()
                    .asString()
                    .startsWith(root + "/qwbounds/qute/index.html: the file cannot be read: "
                            + "java.nio.file.AccessDeniedException");
        } finally {
            Files.setPosixFilePermissions(index, PosixFilePermissions.fromString("rw-r--r--"));
        }
    }

    @Test
    @Order(6)
    void fiveThousandPatternFilesBuild() throws IOException {
        // a block theme with 5,000 pattern files, half of them Qute patterns: the build's checks find nothing, and
        // the theme's patterns are listed by their headers, all within the bound
        Path root = WORK.resolve("patterns");
        ThemeApp.deleteTree(root);
        Path theme = root.resolve("qwbounds");
        Files.createDirectories(theme.resolve("templates"));
        Files.createDirectories(theme.resolve("patterns"));
        Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QW Bounds\nVersion: 1.0\n*/\n");
        Files.writeString(
                theme.resolve("templates/index.html"), "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\n");
        for (int i = 0; i < PATTERN_FILES / 2; i++) {
            String name = String.format("p-%04d", i);
            Files.writeString(
                    theme.resolve("patterns/" + name + ".html"),
                    "<!--\nTitle: Plain " + i + "\nSlug: qwbounds/" + name + "\nCategories: text\n-->\n"
                            + "<!-- wp:paragraph --><p>" + name + "</p><!-- /wp:paragraph -->\n");
            String qute = String.format("q-%04d", i);
            Files.writeString(
                    theme.resolve("patterns/" + qute + ".qute.html"),
                    "{!\nTitle: Qute " + i + "\nSlug: qwbounds/" + qute + "\n!}\n<!-- wp:image --><figure"
                            + " class=\"wp-block-image\"><img src=\"{theme:templateUri}/assets/" + qute + ".webp\""
                            + " alt=\"\"/></figure><!-- /wp:image -->\n");
        }
        List<String> slugs = assertTimeoutPreemptively(PATTERNS_LIMIT, () -> {
            ThemeIndexer.ScannedRoot scanned =
                    ThemeIndexer.scan(new ThemeRoot(root.toString(), root, false), ThemeIndexer.Limits.DEFAULT);
            assertThat(scanned.problems()).isEmpty();
            assertThat(ThemeQuteProcessor.quteProblems(scanned)).isEmpty();
            ThemeQuteProcessor.PatternCheck check = ThemeQuteProcessor.patternChecks(scanned);
            assertThat(check.problems()).isEmpty();
            assertThat(check.warnings()).isEmpty();
            assertThat(ThemeIndexer.resolve(List.of(scanned), Optional.empty()).problems())
                    .isEmpty();
            return listed(root.resolve("qwbounds"), scanned.candidates().get(0).files());
        });
        assertThat(slugs).hasSize(PATTERN_FILES);
        assertThat(slugs.get(0)).isEqualTo("qwbounds/p-0000");
        assertThat(slugs.get(PATTERN_FILES / 2)).isEqualTo("qwbounds/q-0000");
        assertThat(slugs.get(PATTERN_FILES - 1)).isEqualTo("qwbounds/q-2499");
    }

    /** The slugs of the theme's pattern files, in the order the theme registers them, as their headers give them. */
    private static List<String> listed(Path theme, List<String> files) throws IOException {
        List<String> patterns = new ArrayList<>(
                files.stream().filter(PatternFiles::isPatternFile).toList());
        patterns.sort(PatternFiles.ORDER);
        List<String> slugs = new ArrayList<>();
        for (String file : patterns) {
            PatternFiles.parse(file, Files.readAllBytes(theme.resolve(file)))
                    .pattern()
                    .ifPresent(pattern -> slugs.add(pattern.slug()));
        }
        return slugs;
    }

    /** A theme root holding the classic theme {@code qwbounds}, its index {@code text}. */
    private static Path theme(String name, String text) throws IOException {
        Path root = WORK.resolve(name);
        ThemeApp.deleteTree(root);
        Path theme = root.resolve("qwbounds");
        Files.createDirectories(theme.resolve("qute"));
        Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QW Bounds\nVersion: 1.0\n*/\n");
        Files.writeString(theme.resolve("qute/index.html"), text);
        return root;
    }

    /** What the build's check finds in the root, as the build step reads it. */
    private static List<String> check(Path root) {
        return ThemeQuteProcessor.quteProblems(
                ThemeIndexer.scan(new ThemeRoot(root.toString(), root, false), ThemeIndexer.Limits.DEFAULT));
    }
}
