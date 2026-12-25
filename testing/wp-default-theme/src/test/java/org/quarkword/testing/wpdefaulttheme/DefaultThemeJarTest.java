package org.quarkword.testing.wpdefaulttheme;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.qute.Engine;
import io.quarkus.qute.Expression;
import io.quarkus.qute.NamespaceResolver;
import io.quarkus.qute.Template;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wpcoreblocks.build.CoreAssetExtraction;

/**
 * The converted default theme on this module's class path: its file counts, no PHP file, the declaration's keys, the
 * pattern files' leading comments, the Qute patterns' only expression, and every file's sum.
 */
class DefaultThemeJarTest {

    static final String ROOT = CoreAssetExtraction.DEFAULT_THEME_ROOT;
    static final String SUMS = "org/quarkword/testing/wpdefaulttheme/wp-default-theme-7.1.3.sha256";
    static final String TOKEN = CoreAssetExtraction.TEMPLATE_URI;

    @Test
    void theThemeHoldsItsFilesAndNoPhp() throws Exception {
        List<String> files = files();
        assertThat(files).hasSize(231).noneMatch(file -> file.endsWith(".php"));
        assertThat(files)
                .contains(
                        "style.css",
                        "style.min.css",
                        "theme.json",
                        "screenshot.png",
                        "quarkword-theme.json",
                        "templates/index.html")
                .doesNotContain("readme.txt", "contributing.txt", "package.json", "package-lock.json");
        assertThat(files.stream().filter(file -> file.startsWith("templates/"))).hasSize(8);
        assertThat(files.stream().filter(file -> file.startsWith("parts/"))).hasSize(7);
        assertThat(files.stream().filter(file -> file.startsWith("styles/"))).hasSize(32);
        assertThat(files.stream().filter(file -> file.startsWith("assets/"))).hasSize(81);
        assertThat(files.stream().filter(file -> file.indexOf('/') < 0)).hasSize(5);
        List<String> patterns =
                files.stream().filter(file -> file.startsWith("patterns/")).toList();
        assertThat(patterns).hasSize(98).allMatch(file -> file.indexOf('/', "patterns/".length()) < 0);
        assertThat(patterns.stream().filter(file -> file.endsWith(".qute.html")))
                .hasSize(30);
        assertThat(patterns.stream().filter(file -> !file.endsWith(".qute.html")))
                .hasSize(68)
                .allMatch(file -> file.endsWith(".html"));
    }

    /** The theme declaration is one JSON object with exactly its seven keys, in the order the conversion writes. */
    @Test
    void theDeclarationHoldsItsSevenKeys() throws Exception {
        JsonNode declaration = new ObjectMapper()
                .readTree(root().resolve("quarkword-theme.json").toFile());
        assertThat(declaration.isObject()).isTrue();
        List<String> keys = new ArrayList<>();
        declaration.fieldNames().forEachRemaining(keys::add);
        assertThat(keys)
                .containsExactly(
                        "version",
                        "supports",
                        "editorStyles",
                        "styles",
                        "blockStyles",
                        "patternCategories",
                        "bindingSources");
        assertThat(declaration.path("version").isInt()).isTrue();
        assertThat(declaration.path("version").intValue()).isEqualTo(1);
        assertThat(declaration.path("bindingSources")).hasSize(1);
        assertThat(declaration.path("bindingSources").get(0).asText()).isEqualTo("twentytwentyfive/format");
    }

    @Test
    void everyPatternOpensWithItsHeaderComment() throws Exception {
        for (String file : files()) {
            if (!file.startsWith("patterns/")) {
                continue;
            }
            String text = Files.readString(root().resolve(file), StandardCharsets.UTF_8);
            boolean qute = file.endsWith(".qute.html");
            String open = qute ? "{!" : "<!--";
            String close = qute ? "!}\n" : "-->\n";
            assertThat(text).as(file).startsWith(open);
            int end = text.indexOf(close.substring(0, close.length() - 1));
            assertThat(text.startsWith(close, end))
                    .as(file + " header followed by a line feed")
                    .isTrue();
            String header = text.substring(open.length(), end);
            assertThat(header)
                    .as(file)
                    .contains(" * Title: ")
                    .contains(" * Slug: twentytwentyfive/")
                    .doesNotContain("<!--", "{");
            assertThat(text.substring(end + close.length()).contains(TOKEN))
                    .as(file + " holds the theme URL token exactly when it is a Qute file")
                    .isEqualTo(qute);
        }
    }

    /**
     * Qute itself finds no expression but the theme URL token in the Qute patterns (no {@code or}, {@code ?:} or
     * {@code ifTruthy}, no section), and renders each body as its text with only the token replaced.
     */
    @Test
    void theQutePatternsHoldOnlyTheThemeUrl() throws Exception {
        Engine engine = Engine.builder()
                .addDefaults()
                .addNamespaceResolver(NamespaceResolver.builder("theme")
                        .resolve(context -> "http://site.test/theme")
                        .build())
                .build();
        int tokens = 0;
        for (String file : files()) {
            if (!file.endsWith(".qute.html")) {
                continue;
            }
            String text = Files.readString(root().resolve(file), StandardCharsets.UTF_8);
            Template template = engine.parse(text);
            List<String> expressions = template.getExpressions().stream()
                    .map(Expression::toOriginalString)
                    .toList();
            assertThat(expressions).as(file).isNotEmpty().allMatch("theme:templateUri"::equals);
            tokens += expressions.size();
            assertThat(text).as(file).doesNotContain("{#", "{/", "{|");
            String body = text.substring(text.indexOf("!}\n") + 3);
            assertThat(engine.parse(body).render()).as(file).isEqualTo(body.replace(TOKEN, "http://site.test/theme"));
        }
        assertThat(tokens).isEqualTo(65);
    }

    @Test
    void everyFileHasItsExpectedSum() throws Exception {
        Map<String, String> sums = new TreeMap<>();
        try (InputStream in = DefaultThemeJarTest.class.getClassLoader().getResourceAsStream(SUMS)) {
            assertThat(in).as(SUMS).isNotNull();
            for (String line : new String(in.readAllBytes(), StandardCharsets.US_ASCII).split("\n")) {
                if (!line.isEmpty() && !line.startsWith("#")) {
                    sums.put(line.substring(66), line.substring(0, 64));
                }
            }
        }
        assertThat(sums.keySet()).containsExactlyInAnyOrderElementsOf(files());
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (Map.Entry<String, String> sum : sums.entrySet()) {
            assertThat(HexFormat.of().formatHex(digest.digest(Files.readAllBytes(root().resolve(sum.getKey())))))
                    .as(sum.getKey())
                    .isEqualTo(sum.getValue());
        }
    }

    private static Path root() throws Exception {
        URL style = DefaultThemeJarTest.class.getClassLoader().getResource(ROOT + "/style.css");
        assertThat(style).as("the converted theme on the class path").isNotNull();
        return Path.of(style.toURI()).getParent();
    }

    private static List<String> files() throws Exception {
        Path root = root();
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(path -> root.relativize(path).toString())
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
