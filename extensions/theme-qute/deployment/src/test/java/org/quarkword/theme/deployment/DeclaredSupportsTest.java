package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeDeclaration.SupportCall;
import org.quarkword.theme.runtime.DeclarationException;
import org.quarkword.theme.runtime.DeclarationReader;
import org.quarkword.theme.runtime.DeclaredSupports;
import org.quarkword.theme.runtime.RecordedTheme;

/**
 * Each theme's supports from its {@code quarkword-theme.json} and its parent's, compared with what WordPress holds
 * after loading the same calls from {@code functions.php}: the stored value of every feature, in WordPress's order.
 */
class DeclaredSupportsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String BLOCK_DEFAULTS = "{\"core-block-patterns\":true,\"post-thumbnails\":true,"
            + "\"responsive-embeds\":true,\"editor-styles\":true,\"html5\":[[\"comment-form\",\"comment-list\","
            + "\"search-form\",\"gallery\",\"caption\",\"style\",\"script\"]],\"automatic-feed-links\":true,"
            + "\"widgets-block-editor\":true,\"block-templates\":true}";

    @TempDir
    Path temp;

    @Test
    void classicWithoutDeclaration() {
        assertThat(stored(valid(), "qwa-classic"))
                .isEqualTo("{\"core-block-patterns\":true,\"widgets-block-editor\":true}");
    }

    @Test
    void blockWithoutDeclaration() {
        assertThat(stored(valid(), "qwa-block")).isEqualTo(BLOCK_DEFAULTS);
    }

    @Test
    void childOfBlockWithoutDeclaration() {
        assertThat(stored(valid(), "qwa-child2")).isEqualTo(BLOCK_DEFAULTS);
    }

    @Test
    void declaredCallsMatchWordPress() {
        assertThat(stored(valid(), "qwa-sup"))
                .isEqualTo("{\"core-block-patterns\":true,\"widgets-block-editor\":true,\"post-thumbnails\":[[\"post\","
                        + "\"page\"]],\"html5\":[[\"search-form\",\"gallery\",\"gallery\",\"caption\"]],\"post-formats\":"
                        + "[{\"0\":\"aside\",\"3\":\"video\"}],\"custom-logo\":[{\"width\":null,\"height\":100,"
                        + "\"flex-width\":false,\"flex-height\":false,\"header-text\":[\"site-title\",\"bad class!\"],"
                        + "\"unlink-homepage-logo\":true}],\"title-tag\":true,\"align-wide\":true,"
                        + "\"editor-color-palette\":[[{\"name\":\"Red\",\"slug\":\"red\",\"color\":\"#f00\"}]],"
                        + "\"editor-font-sizes\":[[{\"name\":\"Big\",\"slug\":\"big\",\"size\":40}]],"
                        + "\"custom-background\":[{\"default-image\":\"\",\"default-preset\":\"default\","
                        + "\"default-position-x\":\"left\",\"default-position-y\":\"top\",\"default-size\":\"auto\","
                        + "\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\",\"default-color\":\"ffffff\","
                        + "\"wp-head-callback\":\"_custom_background_cb\",\"admin-head-callback\":\"\","
                        + "\"admin-preview-callback\":\"\"}],\"custom-header\":[{\"default-image\":\"\","
                        + "\"random-default\":false,\"width\":1200,\"height\":300,\"flex-height\":false,"
                        + "\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,\"uploads\":true,"
                        + "\"wp-head-callback\":\"\",\"admin-head-callback\":\"\",\"admin-preview-callback\":\"\","
                        + "\"video\":false,\"video-active-callback\":\"is_front_page\"}],\"responsive-embeds\":true,"
                        + "\"disable-custom-colors\":true,\"starter-content\":[{\"posts\":[]}],"
                        + "\"qwa-custom-feature\":[\"a\",\"b\"]}");
    }

    @Test
    void twentyFiveShapedTheme() {
        assertThat(stored(valid(), "qwa-five"))
                .isEqualTo("{\"core-block-patterns\":true,\"post-thumbnails\":true,\"responsive-embeds\":true,"
                        + "\"editor-styles\":true,\"html5\":[[\"comment-form\",\"comment-list\",\"search-form\","
                        + "\"gallery\",\"caption\",\"style\",\"script\"]],\"automatic-feed-links\":true,"
                        + "\"widgets-block-editor\":true,\"block-templates\":true,\"post-formats\":[[\"aside\",\"audio\","
                        + "\"chat\",\"gallery\",\"image\",\"link\",\"quote\",\"status\",\"video\"]],"
                        + "\"editor-style\":true}");
    }

    @Test
    void childDeclarationFirst() throws IOException {
        Path root = withFive(
                "qwa-kid2", "{\"version\": 1, \"supports\": [[\"post-formats\", [\"link\"]], [\"align-wide\"]]}");
        assertThat(stored(index(root, "qwa-five"), "qwa-kid2"))
                .isEqualTo("{\"core-block-patterns\":true,\"post-thumbnails\":true,\"responsive-embeds\":true,"
                        + "\"editor-styles\":true,\"html5\":[[\"comment-form\",\"comment-list\",\"search-form\","
                        + "\"gallery\",\"caption\",\"style\",\"script\"]],\"automatic-feed-links\":true,"
                        + "\"widgets-block-editor\":true,\"block-templates\":true,\"post-formats\":[[\"aside\",\"audio\","
                        + "\"chat\",\"gallery\",\"image\",\"link\",\"quote\",\"status\",\"video\"]],"
                        + "\"align-wide\":true,\"editor-style\":true}");

        assertThat(stored(valid(), "qwa-kid"))
                .isEqualTo("{\"core-block-patterns\":true,\"post-thumbnails\":true,\"responsive-embeds\":true,"
                        + "\"editor-styles\":true,\"html5\":[[\"comment-form\",\"comment-list\",\"search-form\","
                        + "\"gallery\",\"caption\",\"style\",\"script\",\"gallery\"]],\"automatic-feed-links\":true,"
                        + "\"widgets-block-editor\":true,\"block-templates\":true,\"post-formats\":[[\"aside\",\"audio\","
                        + "\"chat\",\"gallery\",\"image\",\"link\",\"quote\",\"status\",\"video\"]],"
                        + "\"editor-style\":true}");
    }

    @Test
    void themeJsonAloneAddsBlockTemplates() throws IOException {
        Path root = Files.createDirectories(temp.resolve("root"));
        Path hybrid = Files.createDirectories(root.resolve("qwa-hybrid/templates"));
        Path valid = ThemeIndexerTest.ROOTS.resolve("valid/qwa-hybrid");
        for (String file : List.of("index.php", "style.css", "templates/index.html")) {
            Files.copy(valid.resolve(file), hybrid.getParent().resolve(file));
        }
        Files.writeString(hybrid.getParent().resolve("theme.json"), "{\"version\":3}\n");
        Path classic = Files.createDirectories(root.resolve("qwa-cjson"));
        Files.writeString(classic.resolve("style.css"), "/*\nTheme Name: QWA Classic Json\n*/\n");
        Files.writeString(classic.resolve("index.php"), "<?php\n");
        Files.writeString(classic.resolve("theme.json"), "{\"version\":3}\n");

        ThemeIndexer.Result result = index(root, "qwa-hybrid");

        assertThat(stored(result, "qwa-hybrid")).isEqualTo(BLOCK_DEFAULTS);
        assertThat(stored(result, "qwa-cjson"))
                .isEqualTo("{\"core-block-patterns\":true,\"widgets-block-editor\":true,\"block-templates\":true}");
    }

    @Test
    void removalsComeAfterEveryCall() throws IOException {
        Path root = Files.createDirectories(temp.resolve("root"));
        Path theme = Files.createDirectories(root.resolve("qwa-rm/templates"));
        Files.writeString(theme.resolve("index.html"), "<p>QWA Remove</p>\n");
        Files.writeString(theme.getParent().resolve("style.css"), "/*\nTheme Name: QWA Remove\n*/\n");
        Files.writeString(
                theme.getParent().resolve(DeclarationReader.FILE),
                "{\"version\": 1, \"removeSupports\": [\"core-block-patterns\", \"block-templates\", \"html5\","
                        + " \"editor-style\", \"qwa-nothing\"]}");

        ThemeIndexer.Result result = index(root, "qwa-rm");

        assertThat(stored(result, "qwa-rm"))
                .isEqualTo("{\"post-thumbnails\":true,\"responsive-embeds\":true,\"editor-styles\":true,"
                        + "\"automatic-feed-links\":true,\"widgets-block-editor\":true}");
        assertThat(outcome(result, "qwa-rm").notices())
                .extracting(DeclaredSupports.Notice::stylesheet, DeclaredSupports.Notice::pointer)
                .containsExactly(tuple("qwa-rm", "/removeSupports/3"), tuple("qwa-rm", "/removeSupports/4"));

        // A child's removals come after its parent's calls, as a later after_setup_theme priority in WordPress.
        Path withKid =
                withFive("qwa-kid3", "{\"version\": 1, \"removeSupports\": [\"post-formats\", \"editor-style\"]}");
        DeclaredSupports.Outcome kid = outcome(index(withKid, "qwa-five"), "qwa-kid3");
        assertThat(json(kid.supports()))
                .isEqualTo("{\"core-block-patterns\":true,\"post-thumbnails\":true,\"responsive-embeds\":true,"
                        + "\"editor-styles\":true,\"html5\":[[\"comment-form\",\"comment-list\",\"search-form\","
                        + "\"gallery\",\"caption\",\"style\",\"script\"]],\"automatic-feed-links\":true,"
                        + "\"widgets-block-editor\":true,\"block-templates\":true,\"editor-style\":true}");
        assertThat(kid.notices())
                .extracting(DeclaredSupports.Notice::stylesheet, DeclaredSupports.Notice::pointer)
                .containsExactly(tuple("qwa-kid3", "/removeSupports/1"));
    }

    /** A root holding a copy of the own block theme qwa-five and a child of it with the given declaration. */
    private Path withFive(String child, String declaration) throws IOException {
        Path root = Files.createDirectories(temp.resolve("with-" + child));
        Path five = ThemeIndexerTest.ROOTS.resolve("valid/qwa-five");
        for (String file : List.of(
                "assets/css/editor-style.css",
                "quarkword-theme.json",
                "style.css",
                "templates/index.html",
                "theme.json")) {
            Path target = root.resolve("qwa-five").resolve(file);
            Files.createDirectories(target.getParent());
            Files.copy(five.resolve(file), target);
        }
        Path kid = Files.createDirectories(root.resolve(child));
        Files.writeString(kid.resolve("style.css"), "/*\nTheme Name: " + child + "\nTemplate: qwa-five\n*/\n");
        Files.writeString(kid.resolve(DeclarationReader.FILE), declaration);
        return root;
    }

    @Test
    void warnsWhereWordPressNotices() throws IOException {
        Path root = Files.createDirectories(temp.resolve("root"));
        Path theme = Files.createDirectories(root.resolve("qwa-warn"));
        Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QWA Warn\n*/\n");
        Files.writeString(theme.resolve("index.php"), "<?php\n");
        Files.writeString(
                theme.resolve(DeclarationReader.FILE),
                "{\"version\": 1, \"supports\": [[\"html5\", \"comment-form\"], [\"post-formats\", \"aside\"],"
                        + " [\"html5\"], [\"html5\", []], [\"post-formats\", [\"link\"]]],"
                        + " \"removeSupports\": [\"editor-style\", \"qwa-nothing\"]}");

        ThemeIndexer.Result result = index(root, "qwa-warn");

        assertThat(stored(result, "qwa-warn"))
                .isEqualTo("{\"core-block-patterns\":true,\"widgets-block-editor\":true,\"html5\":[[\"comment-list\","
                        + "\"comment-form\",\"search-form\",\"comment-list\",\"comment-form\",\"search-form\"]],"
                        + "\"post-formats\":[[\"link\"]]}");
        assertThat(ThemeQuteProcessor.declarations(result.themes()).warnings())
                .containsExactly(
                        root + "/qwa-warn/quarkword-theme.json: /supports/0: add_theme_support( 'html5' ): You need"
                                + " to pass an array of types.",
                        root + "/qwa-warn/quarkword-theme.json: /supports/1: add_theme_support( 'post-formats' ):"
                                + " You need to pass an array of post formats.",
                        root + "/qwa-warn/quarkword-theme.json: /supports/2: add_theme_support( 'html5' ): You need"
                                + " to pass an array of types.",
                        root + "/qwa-warn/quarkword-theme.json: /supports/3: add_theme_support( 'html5' ): You need"
                                + " to pass an array of types.",
                        root + "/qwa-warn/quarkword-theme.json: /removeSupports/0: remove_theme_support("
                                + " 'editor-style' ) does nothing: WordPress never removes editor-style, widgets or"
                                + " menus",
                        root + "/qwa-warn/quarkword-theme.json: /removeSupports/1: remove_theme_support("
                                + " 'qwa-nothing' ) does nothing: the theme does not support it");
        assertThat(ThemeQuteProcessor.declarations(valid().themes()).warnings()).isEmpty();
    }

    @Test
    void callsWordPressFailsOnAreLeftOutWithANotice() {
        RecordedTheme classic = theme(valid(), "qwa-classic");
        ThemeDeclaration declaration = new ThemeDeclaration(
                1,
                Optional.empty(),
                OptionalInt.empty(),
                List.of(
                        new SupportCall("post-thumbnails", List.of(TextNode.valueOf("post"))),
                        new SupportCall("align-wide", List.of())),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());

        DeclaredSupports.Outcome outcome =
                DeclaredSupports.apply(classic, Optional.empty(), declaration, declaration, false);

        assertThat(json(outcome.supports()))
                .isEqualTo("{\"core-block-patterns\":true,\"widgets-block-editor\":true,\"align-wide\":true}");
        assertThat(outcome.notices())
                .extracting(DeclaredSupports.Notice::pointer, DeclaredSupports.Notice::message)
                .containsExactly(tuple(
                        "/supports/0",
                        "left out: post-thumbnails takes a list of post types; WordPress fails on STRING"));
    }

    @Test
    void manyCallsAreBounded() throws DeclarationException {
        StringBuilder text = new StringBuilder("{\"version\": 1, \"supports\": [");
        for (int i = 0; i < 1_000; i++) {
            text.append(i == 0 ? "" : ",")
                    .append(i % 2 == 0 ? "[\"html5\", [\"t" + i + "\"]]" : "[\"post-thumbnails\", [\"p" + i + "\"]]");
        }
        ThemeDeclaration declaration = DeclarationReader.read(text.append("]}").toString(), Set.of());
        RecordedTheme classic = theme(valid(), "qwa-classic");

        // Each html5 and post-thumbnails call merges with the list so far, as in WordPress: the work grows with the
        // square of the calls, which the 1,000-entry limit of a declaration list keeps small.
        ThemeSupportSet supports = assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () -> DeclaredSupports.of(classic, Optional.empty(), declaration, ThemeDeclaration.NONE, false));

        assertThat(supports.get("html5").orElseThrow().get(0)).hasSize(500);
        assertThat(supports.get("post-thumbnails").orElseThrow().get(0)).hasSize(500);
    }

    // --- helpers ---

    private static ThemeIndexer.Result valid() {
        return ThemeIndexer.index(
                List.of(new ThemeRoot("valid", ThemeIndexerTest.ROOTS.resolve("valid"), false)),
                Optional.of("qwa-classic"));
    }

    private static ThemeIndexer.Result index(Path root, String defaultTheme) {
        ThemeIndexer.Result result =
                ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of(defaultTheme));
        assertThat(result.problems()).isEmpty();
        return result;
    }

    private static RecordedTheme theme(ThemeIndexer.Result result, String stylesheet) {
        return result.themes().stream()
                .map(IndexedTheme::theme)
                .filter(theme -> theme.stylesheet().equals(stylesheet))
                .findFirst()
                .orElseThrow();
    }

    /** The supports as the running application makes them: both declarations read with their theme's own files. */
    private static DeclaredSupports.Outcome outcome(ThemeIndexer.Result result, String stylesheet) {
        RecordedTheme theme = theme(result, stylesheet);
        Optional<RecordedTheme> parent = theme.template().equals(theme.stylesheet())
                ? Optional.empty()
                : Optional.of(theme(result, theme.template()));
        boolean hasThemeJson = theme.themeJson().isPresent()
                || parent.flatMap(RecordedTheme::themeJson).isPresent();
        return DeclaredSupports.apply(
                theme,
                parent,
                declaration(theme),
                parent.map(DeclaredSupportsTest::declaration).orElse(ThemeDeclaration.NONE),
                hasThemeJson);
    }

    private static ThemeDeclaration declaration(RecordedTheme theme) {
        if (theme.declaration().isEmpty()) {
            return ThemeDeclaration.NONE;
        }
        try {
            return DeclarationReader.read(theme.declaration().get(), Set.copyOf(theme.files()), theme.stylesheet());
        } catch (DeclarationException e) {
            throw new AssertionError(e);
        }
    }

    private static String stored(ThemeIndexer.Result result, String stylesheet) {
        return json(outcome(result, stylesheet).supports());
    }

    /** The stored value of each feature, in the set's order, as WordPress's JSON prints {@code $_wp_theme_features}. */
    private static String json(ThemeSupportSet supports) {
        ObjectNode stored = JSON.createObjectNode();
        for (String feature : supports.features()) {
            stored.set(feature, supports.get(feature).orElseThrow());
        }
        return stored.toString();
    }
}
