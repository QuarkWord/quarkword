package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
 * the skipped ones left out, each pattern file under its converted name and the theme declaration added; each pattern
 * WordPress registers for the theme has a converted file whose markup is what including the pattern file prints on
 * WordPress, with the theme URL token as WordPress's {@code get_template_directory_uri()}; and the declaration
 * registers what the theme's {@code functions.php} registers on WordPress. The converted folder is written under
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

    /** The file the conversion writes from the theme's {@code functions.php}. */
    static final String DECLARATION = "quarkword-theme.json";

    static final ObjectMapper JSON = new ObjectMapper();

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
        expectedFiles.add(DECLARATION);
        assertThat(php.path("themeFiles")).hasSize(235);
        assertThat(files(converted)).containsExactlyInAnyOrderElementsOf(expectedFiles);
        assertThat(expectedFiles).hasSize(231);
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

    /**
     * The declaration converted from the theme's {@code functions.php} registers what WordPress registers for the
     * theme: its post formats, its editor style sheet, its style sheets with their handles, sources, dependencies,
     * versions, media and file to inline, its block styles with their labels and CSS, its pattern categories with
     * their labels and descriptions in registration order, and its block bindings source. What the theme registers is
     * what WordPress registers on it and not on the classic test theme, less the block style variations of the theme's
     * style partials (which come from their JSON files, not from {@code functions.php}).
     */
    @Test
    void declarationAsRegistered() throws Exception {
        PinnedDownload pin = PinnedDownload.load(ExtractCoreAssets.PIN);
        Path zip = WordPressSources.ensure(pin);
        Path out = Path.of("target/default-theme-check").toAbsolutePath();
        CoreAssetExtraction.convertDefaultTheme(zip, pin.sha256(), SUMS, out);
        Path converted = out.resolve(CoreAssetExtraction.DEFAULT_THEME_ROOT);
        JsonNode declaration = JSON.readTree(converted.resolve(DECLARATION).toFile());
        assertThat(fieldNames(declaration))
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

        JsonNode php = CoreAssetPhpParityTest.run(THEME);
        JsonNode classic = CoreAssetPhpParityTest.run("classic");

        // the post formats, in WordPress's order, and the editor style sheets
        JsonNode supports = php.path("themeSupports");
        assertThat(supports.path("post-formats")).hasSize(1);
        assertThat(supports.path("post-formats").get(0)).hasSize(9);
        assertThat(declaration.path("supports")).hasSize(1);
        assertThat(declaration.path("supports").get(0)).hasSize(2);
        assertThat(declaration.path("supports").get(0).get(0).asText()).isEqualTo("post-formats");
        assertThat(declaration.path("supports").get(0).get(1))
                .isEqualTo(supports.path("post-formats").get(0));
        assertThat(supports.path("editor-style").asBoolean()).isTrue();
        assertThat(declaration.path("editorStyles")).isEqualTo(supports.path("editor_styles"));

        // the style sheets: WordPress's registration of each, from the declaration and its defaults
        JsonNode registered = php.path("themeStyles").path("registered");
        List<String> handles = new ArrayList<>();
        for (JsonNode style : declaration.path("styles")) {
            String handle = style.path("handle").asText();
            handles.add(handle);
            JsonNode wordpress = registered.path(handle);
            String src = style.path("src").asText();
            assertThat(wordpress.path("src").asText())
                    .as(handle)
                    .isEqualTo(php.path("templateUri").asText() + "/" + src);
            assertThat(wordpress.path("deps"))
                    .as(handle)
                    .isEqualTo(style.has("deps") ? style.path("deps") : JSON.createArrayNode());
            assertThat(wordpress.path("ver").asText())
                    .as(handle)
                    .isEqualTo(
                            style.has("ver")
                                    ? style.path("ver").asText()
                                    : php.path("themeVersion").asText());
            assertThat(wordpress.path("args").asText())
                    .as(handle)
                    .isEqualTo(style.has("media") ? style.path("media").asText() : "all");
            if (style.path("path").asBoolean(false)) {
                assertThat(wordpress.path("extra").path("path").asText())
                        .as(handle)
                        .isEqualTo(php.path("templateDir").asText() + "/" + src);
            } else {
                assertThat(wordpress.path("extra").has("path")).as(handle).isFalse();
            }
        }
        assertThat(handles).isNotEmpty().containsExactlyElementsOf(fieldNames(registered));
        assertThat(texts(php.path("themeStyles").path("queue"))).containsExactlyElementsOf(handles);

        // the block styles: the theme's registrations, less its style partials' variations
        Set<String> variations = new LinkedHashSet<>();
        try (Stream<Path> partials = Files.walk(converted.resolve("styles"))) {
            for (Path partial : partials.filter(Files::isRegularFile).toList()) {
                JsonNode json = JSON.readTree(partial.toFile());
                for (JsonNode block : json.path("blockTypes")) {
                    variations.add(block.asText() + " " + json.path("slug").asText());
                }
            }
        }
        List<String> expectedBlockStyles = new ArrayList<>();
        php.path("blockStyles")
                .properties()
                .forEach(block -> block.getValue().properties().forEach(style -> {
                    String id = block.getKey() + " " + style.getKey();
                    if (!classic.path("blockStyles").path(block.getKey()).has(style.getKey())
                            && !variations.contains(id)) {
                        JsonNode value = style.getValue();
                        expectedBlockStyles.add(id + " " + value.path("name").asText() + " "
                                + value.path("label").asText() + " " + value.path("inline_style"));
                    }
                }));
        List<String> declaredBlockStyles = new ArrayList<>();
        for (JsonNode style : declaration.path("blockStyles")) {
            declaredBlockStyles.add(style.path("block").asText() + " "
                    + style.path("name").asText() + " "
                    + style.path("name").asText() + " " + style.path("label").asText() + " "
                    + style.path("inlineStyle"));
        }
        assertThat(declaredBlockStyles).isNotEmpty().containsExactlyElementsOf(expectedBlockStyles);

        // the pattern categories the theme registers, in registration order
        Set<String> classicCategories = new LinkedHashSet<>();
        classic.path("categories")
                .forEach(category -> classicCategories.add(category.path("name").asText()));
        List<JsonNode> themeCategories = new ArrayList<>();
        php.path("categories").forEach(category -> {
            if (!classicCategories.contains(category.path("name").asText())) {
                themeCategories.add(category);
            }
        });
        assertThat(themeCategories).hasSize(2);
        assertThat(declaration.path("patternCategories")).hasSize(themeCategories.size());
        for (int i = 0; i < themeCategories.size(); i++) {
            JsonNode wordpress = themeCategories.get(i);
            JsonNode declared = declaration.path("patternCategories").get(i);
            assertThat(fieldNames(declared)).containsExactly("name", "label", "description");
            for (String key : List.of("name", "label", "description")) {
                assertThat(declared.path(key)).as(key).isEqualTo(wordpress.path(key));
            }
        }

        // the block bindings source the theme registers
        List<String> sources = new ArrayList<>(fieldNames(php.path("bindingSources")));
        sources.removeAll(fieldNames(classic.path("bindingSources")));
        assertThat(sources).containsExactly("twentytwentyfive/format");
        assertThat(texts(declaration.path("bindingSources"))).containsExactlyElementsOf(sources);
    }

    private static List<String> fieldNames(JsonNode object) {
        List<String> names = new ArrayList<>();
        object.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static List<String> texts(JsonNode list) {
        List<String> texts = new ArrayList<>();
        list.forEach(item -> texts.add(item.asText()));
        return texts;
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
