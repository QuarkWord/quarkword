package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wpcoreblocks.build.CoreAssetExtraction;

/**
 * The closed pattern evaluator over every pattern file of the release's default block theme, read from the pinned
 * archive unpacked under {@code target/wp-release/}: each file evaluates, and with the parent theme's URL token
 * replaced by WordPress's {@code get_template_directory_uri()}, each output equals what including the file prints on
 * WordPress booted with that theme ({@code src/test/php/core-assets-driver.php}). The evaluated files are written
 * under {@code target/theme-patterns/} only. Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ThemePatternEvaluationPhpParityTest {

    static final String THEME = "twentytwentyfive";

    @Test
    void everyThemePatternEvaluates() throws Exception {
        Path folder = CoreAssetPhpParityTest.releaseTree().resolve("wp-content/themes/" + THEME + "/patterns");
        JsonNode php = CoreAssetPhpParityTest.run(THEME);
        String templateUri = php.path("templateUri").asText();
        assertThat(templateUri).startsWith(CoreAssetPhpParityTest.SITE + "/");
        JsonNode printed = php.path("themePatterns");
        Path out = Path.of("target/theme-patterns").toAbsolutePath();
        Files.createDirectories(out);
        List<Path> files;
        try (Stream<Path> list = Files.list(folder)) {
            files = list.filter(file -> file.getFileName().toString().endsWith(".php"))
                    .sorted()
                    .toList();
        }
        assertThat(files).hasSize(98);
        assertThat(printed.size()).isEqualTo(98);
        int tokens = 0;
        List<String> escapedQuotes = new ArrayList<>();
        for (Path file : files) {
            String name = file.getFileName().toString();
            Object evaluated =
                    CoreAssetExtraction.evaluatePattern(name, Files.readString(file, StandardCharsets.UTF_8));
            assertThat(evaluated).as(name).isInstanceOf(String.class);
            String text = (String) evaluated;
            Files.writeString(out.resolve(name.replace(".php", ".html")), text, StandardCharsets.UTF_8);
            tokens += count(text, CoreAssetExtraction.TEMPLATE_URI);
            assertThat(text.replace(CoreAssetExtraction.TEMPLATE_URI, templateUri))
                    .as(name)
                    .isEqualTo(printed.path(name).textValue());
            if (text.contains("&#039;")) {
                escapedQuotes.add(name);
            }
        }
        // every get_template_directory_uri() call is a token; the escaped apostrophes are those of two files
        assertThat(tokens).isEqualTo(65);
        assertThat(escapedQuotes).containsExactly("banner-intro.php", "hidden-404.php");
    }

    private static int count(String text, String token) {
        int count = 0;
        for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + token.length())) {
            count++;
        }
        return count;
    }
}
