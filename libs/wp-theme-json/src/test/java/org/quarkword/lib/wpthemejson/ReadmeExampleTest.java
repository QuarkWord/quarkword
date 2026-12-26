package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * The README's usage example, verbatim, so that it keeps compiling and running: the code between the markers of
 * {@link #resolverChain} is the README's first Java block without its imports, which {@link #readmeShowsThisCode}
 * checks. It runs on QuarkWord's own input without the default origin; the expected values were checked with php
 * against WordPress 7.1.3 on a theme holding the same {@code theme.json} and user styles (WordPress's sheet also holds
 * its core data, so the stylesheet is checked rule by rule).
 */
class ReadmeExampleTest {

    static final Path README = Path.of("README.md");

    static final Path SOURCE = Path.of("src/test/java/org/quarkword/lib/wpthemejson/ReadmeExampleTest.java");

    static final String BEGIN = "// README begin";

    static final String END = "// README end";

    /** What the caller supplies: WordPress's functions and what it read, here without the default origin. */
    private final UnaryOperator<String> sanitizeTitle = PhpSanitizeTitle.ascii();

    private final Optional<String> coreThemeJson = Optional.empty();

    private final UnaryOperator<String> themeFileUri =
            file -> "http://example.org/wp-content/themes/qwtj-readme/" + file;

    private final String customizerCss = "";

    private final Set<String> queued = Set.of();

    @Test
    void resolverChain() throws Exception {
        // README begin
        ObjectMapper json = new ObjectMapper();

        // Once per set of registered block types; sanitizeTitle is WordPress's sanitize_title.
        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(
                List.of(new BlockTypeData("qw/card", json.readTree("{\"root\": \".qw-card\"}"), null, List.of())),
                sanitizeTitle);

        // What the caller read: the theme's theme.json and the user's styles as a user saved them.
        String themeJson = """
                {"version": 3,
                 "settings": {
                   "color": {"palette": [{"slug": "ink", "color": "#1a1a2e", "name": "Ink"}]},
                   "typography": {"fontFamilies": [{"slug": "body", "name": "Body",
                     "fontFamily": "Qw Sans, sans-serif",
                     "fontFace": [{"fontFamily": "Qw Sans", "src": ["file:./assets/fonts/qw-sans.woff2"]}]}]}},
                 "styles": {"blocks": {"qw/card": {"color": {"text": "var:preset|color|ink"}}}}}""";
        String saved = """
                {"version": 3, "isGlobalStylesUserThemeJSON": true,
                 "styles": {"color": {"background": "#fffdf5"}}}""";

        // On a save or import by a user without unfiltered_html: WordPress's content filter (empty where it fails).
        String postContent =
                GlobalStylesFilter.filter(environment, saved, false).orElse("");

        // The origins (coreThemeJson: the text of wp-includes/theme.json), merged in WordPress's order.
        ThemeJson core = ThemeJsonOrigins.core(environment, coreThemeJson);
        ThemeJson blocks = ThemeJsonOrigins.blocks(environment);
        ThemeJson supports = ThemeSupportsData.toThemeJson(environment, Map.of(), true);
        ThemeJson theme = ThemeJsonOrigins.theme(
                environment, ThemeSources.of(Optional.of(themeJson), Optional.empty(), Optional.of(supports)));
        Optional<String> overCap = PhpArrays.decode(postContent).value().flatMap(environment.limits()::check);
        ThemeJson user = overCap.isPresent()
                ? environment.create(json.readTree("{\"version\": 3}"), Origin.CUSTOM) // rejected: log overCap
                : UserOriginGuard.apply(
                        UserContent.read(environment, postContent).data());
        ThemeJson merged =
                ThemeFileUris.resolve(ThemeJsonOrigins.merged(core, blocks, theme, user, Origin.CUSTOM), themeFileUri);

        // A page: the items of the global-styles element, then the font faces element.
        CallerFacts facts = new CallerFacts(true, true, false); // a block theme with a theme.json
        List<String> items = GlobalStylesheet.frontParts(merged, facts, customizerCss, true, queued::contains)
                .parts();
        String fonts = FontFaces.element(FontFamilies.fromSettings(merged.settings(), themeFileUri));

        // wp_get_global_stylesheet(): the variables, the styles and the preset classes.
        String stylesheet = GlobalStylesheet.of(merged, Set.of(), facts).css();
        // README end

        // checked with php against WordPress 7.1.3
        assertThat(postContent)
                .isEqualTo("{\"version\":3,\"styles\":{\"color\":{\"background\":\"#fffdf5\"}},"
                        + "\"isGlobalStylesUserThemeJSON\":true}");
        assertThat(overCap).isEmpty();
        assertThat(items).hasSize(2);
        assertThat(items.get(1)).isEqualTo(":root :where(.qw-card){color: var(--wp--preset--color--ink);}");
        assertThat(fonts)
                .isEqualTo("<style class=\"wp-fonts-local\">\n@font-face{font-family:\"Qw Sans\";font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url('http://example.org/wp-content/themes/"
                        + "qwtj-readme/assets/fonts/qw-sans.woff2') format('woff2');}\n</style>\n");
        assertThat(stylesheet)
                .contains("--wp--preset--color--ink: #1a1a2e;")
                .contains("--wp--preset--font-family--body: Qw Sans, sans-serif;")
                .contains("body{background-color: #fffdf5;")
                .contains(":root :where(.qw-card){color: var(--wp--preset--color--ink);}")
                .contains(".has-ink-color{color: var(--wp--preset--color--ink) !important;}")
                .contains(".has-body-font-family{font-family: var(--wp--preset--font-family--body) !important;}");
        assertThat(items.get(0)).contains("body{background-color: #fffdf5;").doesNotContain(".qw-card");
    }

    /**
     * The README's security note: WordPress's filter keeps a value whose first part is safe and prints it, so it
     * adds a page-wide rule; the guard removes it from the user's styles.
     */
    @Test
    void theGuardDropsWhatTheFilterKeeps() throws Exception {
        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(List.of(), sanitizeTitle);
        String saved = "{\"version\": 3, \"isGlobalStylesUserThemeJSON\": true,"
                + " \"styles\": {\"color\": {\"text\": \"red;}body{display:none\"}}}";
        String stored = GlobalStylesFilter.filter(environment, saved, false).orElse("");
        // checked with php against WordPress 7.1.3: kept, and printed as a rule of its own
        assertThat(stored)
                .isEqualTo("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red;}body{display:none\"}},"
                        + "\"isGlobalStylesUserThemeJSON\":true}");
        CallerFacts facts = new CallerFacts(true, true, false);
        ThemeJson user = UserContent.read(environment, stored).data();
        ThemeJson empty = environment.empty();

        String asWordPress = GlobalStylesheet.of(
                        ThemeJsonOrigins.merged(empty, empty, empty, user, Origin.CUSTOM), Set.of(), facts)
                .css();
        String guarded = GlobalStylesheet.of(
                        ThemeJsonOrigins.merged(empty, empty, empty, UserOriginGuard.apply(user), Origin.CUSTOM),
                        Set.of(),
                        facts)
                .css();

        assertThat(asWordPress).contains("body{color: red;}body{display:none;");
        assertThat(guarded).doesNotContain("display:none").doesNotContain("color: red");
    }

    /** The README's first Java block, imports left out, is the code between the markers above. */
    @Test
    void readmeShowsThisCode() throws IOException {
        List<String> readme = Files.readAllLines(README, StandardCharsets.UTF_8);
        List<String> block = new ArrayList<>();
        boolean usage = false;
        boolean inBlock = false;
        for (String line : readme) {
            if (line.startsWith("## ")) {
                usage = line.strip().equals("## Usage");
            } else if (usage && !inBlock && line.equals("```java")) {
                inBlock = true;
            } else if (inBlock && line.equals("```")) {
                break;
            } else if (inBlock) {
                block.add(line);
            }
        }
        while (!block.isEmpty()
                && (block.get(0).startsWith("import ") || block.get(0).isEmpty())) {
            block.remove(0);
        }

        List<String> source = Files.readAllLines(SOURCE, StandardCharsets.UTF_8);
        int begin = source.indexOf("        " + BEGIN);
        int end = source.indexOf("        " + END);
        assertThat(begin).as("markers in %s", SOURCE).isNotNegative().isLessThan(end);
        List<String> code = new ArrayList<>();
        for (String line : source.subList(begin + 1, end)) {
            code.add(line.isEmpty() ? line : line.substring(8));
        }

        assertThat(block).as("the first Java block under Usage in %s", README).isEqualTo(code);
    }
}
