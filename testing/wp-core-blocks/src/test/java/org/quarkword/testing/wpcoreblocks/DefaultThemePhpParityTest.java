package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wpcoreblocks.build.CoreAssetExtraction;
import org.quarkword.testing.wpcoreblocks.build.ExtractCoreAssets;
import org.quarkword.testing.wporacle.PinnedDownload;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * The release's default theme as {@link CoreAssetExtraction#convertDefaultTheme} converts it from the pinned archive,
 * checked against the sums of {@code testing/wp-default-theme}, compared with WordPress booted on that theme
 * ({@code src/test/php/core-assets-driver.php}): the converted folder holds WordPress's list of the theme's files with
 * the skipped ones left out and each pattern file under its converted name, and each pattern WordPress registers for
 * the theme has a converted file whose markup is what including the pattern file prints on WordPress, with the theme
 * URL token as WordPress's {@code get_template_directory_uri()}. The converted folder is written under
 * {@code target/default-theme-check/} only. Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class DefaultThemePhpParityTest {

    static final String THEME = CoreAssetExtraction.DEFAULT_THEME;

    /** The default theme's sums, kept by the module that packages the converted theme. */
    static final Path SUMS = Path.of("../wp-default-theme/src/main/resources/org/quarkword/testing/wpdefaulttheme")
            .resolve("wp-default-theme-" + CoreAssetExtraction.VERSION + ".sha256");

    static final Set<String> SKIPPED =
            Set.of("readme.txt", "contributing.txt", "package.json", "package-lock.json", "functions.php");

    @Test
    void convertedPatternsAsRegistered() throws Exception {
        PinnedDownload pin = PinnedDownload.load(ExtractCoreAssets.PIN);
        Path zip = WordPressSources.ensure(pin);
        Path out = Path.of("target/default-theme-check").toAbsolutePath();
        CoreAssetExtraction.convertDefaultTheme(zip, pin.sha256(), SUMS, out);
        Path converted = out.resolve(CoreAssetExtraction.DEFAULT_THEME_ROOT);
        Path source = CoreAssetPhpParityTest.releaseTree().resolve("wp-content/themes/" + THEME);

        JsonNode php = CoreAssetPhpParityTest.run(THEME);
        String templateUri = php.path("templateUri").asText();
        assertThat(templateUri).startsWith(CoreAssetPhpParityTest.SITE + "/");

        // the theme's pattern files as WordPress reads them, by file name, and the slug each registers
        Map<String, String> fileOfSlug = new LinkedHashMap<>();
        php.path("themePatternFiles")
                .properties()
                .forEach(entry -> fileOfSlug.put(entry.getValue().path("slug").asText(), entry.getKey()));
        assertThat(fileOfSlug).hasSize(98);

        // the converted folder: WordPress's file list without the skipped files, each pattern under its new name
        List<String> expectedFiles = new ArrayList<>();
        List<String> copied = new ArrayList<>();
        for (JsonNode file : php.path("themeFiles")) {
            String name = file.asText();
            if (SKIPPED.contains(name)) {
                continue;
            }
            if (name.startsWith("patterns/")) {
                expectedFiles.add(convertedName(converted, name));
            } else {
                expectedFiles.add(name);
                copied.add(name);
            }
        }
        assertThat(php.path("themeFiles")).hasSize(235);
        assertThat(files(converted)).containsExactlyInAnyOrderElementsOf(expectedFiles);
        assertThat(expectedFiles).hasSize(230);
        for (String name : copied) {
            assertThat(Files.mismatch(converted.resolve(name), source.resolve(name)))
                    .as(name)
                    .isEqualTo(-1L);
        }

        // each registered pattern of the theme: its file's header text, then a line feed and the printed markup
        JsonNode registered = php.path("themeRegistered");
        assertThat(registered).hasSize(98);
        int qute = 0;
        int tokens = 0;
        for (JsonNode pattern : registered) {
            String name = pattern.path("name").asText();
            String file = fileOfSlug.get(name);
            assertThat(file).as(name).isNotNull();
            String sourceText = Files.readString(source.resolve("patterns").resolve(file), StandardCharsets.UTF_8);
            String header = sourceText.substring(sourceText.indexOf("/**") + 3, sourceText.indexOf("*/"));
            String convertedName = convertedName(converted, "patterns/" + file);
            String text = Files.readString(converted.resolve(convertedName), StandardCharsets.UTF_8);
            boolean isQute = convertedName.endsWith(".qute.html");
            String opening = isQute ? "{!" + header + "!}\n" : "<!--" + header + "-->\n";
            assertThat(text).as(name).startsWith(opening);
            String body = text.substring(opening.length());
            assertThat(body.contains(CoreAssetExtraction.TEMPLATE_URI)).as(name).isEqualTo(isQute);
            assertThat(body.replace(CoreAssetExtraction.TEMPLATE_URI, templateUri))
                    .as(name)
                    .isEqualTo(php.path("themePatterns").path(file).textValue());
            qute += isQute ? 1 : 0;
            tokens += count(body, CoreAssetExtraction.TEMPLATE_URI);
        }
        assertThat(qute).isEqualTo(30);
        assertThat(tokens).isEqualTo(65);
    }

    /** The converted name of {@code patterns/<stem>.php}: whichever of the two converted names exists. */
    private static String convertedName(Path converted, String file) {
        String stem = file.substring(0, file.length() - ".php".length());
        boolean html = Files.isRegularFile(converted.resolve(stem + ".html"));
        boolean qute = Files.isRegularFile(converted.resolve(stem + ".qute.html"));
        assertThat(html ^ qute).as(file + " converted once").isTrue();
        return stem + (qute ? ".qute.html" : ".html");
    }

    private static List<String> files(Path root) throws Exception {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(path -> root.relativize(path).toString())
                    .toList();
        }
    }

    private static int count(String text, String token) {
        int count = 0;
        for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + token.length())) {
            count++;
        }
        return count;
    }
}
