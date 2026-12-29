package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.quarkword.theme.deployment.Bounded.bounded;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.ThemeHeaderValues;

/** The build-time theme index: what WordPress finds in a theme root, and what it refuses. */
class ThemeIndexerTest {

    static final Path ROOTS = Path.of("src/test/resources/roots").toAbsolutePath();

    @TempDir
    Path temp;

    @Test
    void findsThemesAsWordPress() {
        ThemeIndexer.Result result = ThemeIndexer.index(List.of(root("valid")), Optional.of("qwa-classic"));

        assertThat(result.problems()).isEmpty();
        assertThat(result.warnings()).isEmpty();
        assertThat(result.themes())
                .extracting(IndexedTheme::theme)
                .extracting(
                        RecordedTheme::stylesheet,
                        RecordedTheme::template,
                        theme -> ThemeHeaderValues.of(theme.stylesheet(), theme.rawHeaders())
                                .get()
                                .get("Name"),
                        RecordedTheme::blockTheme)
                .containsExactly(
                        tuple("qwa-block", "qwa-block", "QWA Block", true),
                        tuple("qwa-child2", "qwa-block", "QWA Child Two", true),
                        tuple("qwa-classic", "qwa-classic", "QWA Classic", false),
                        tuple("qwa-five", "qwa-five", "QWA Five", true),
                        tuple("qwa-group/qwa-nested", "qwa-group/qwa-nested", "QWA Nested", false),
                        tuple("qwa-group/qwa-nestedblock", "qwa-group/qwa-nestedblock", "QWA Nested Block", true),
                        tuple("qwa-group/qwa-nestedchild", "qwa-group/qwa-nested", "QWA Nested Child", false),
                        tuple("qwa-headers", "qwa-headers", "QWA <em>Headers</em> alert(1) link", false),
                        tuple("qwa-hybrid", "qwa-hybrid", "QWA Hybrid", true),
                        tuple("qwa-kid", "qwa-five", "QWA Kid", true),
                        tuple("qwa-noname", "qwa-noname", "", false),
                        tuple("qwa-oldblock", "qwa-oldblock", "QWA Old Block", true),
                        tuple("qwa-partsonly", "qwa-partsonly", "QWA Parts Only", false),
                        tuple("qwa-sup", "qwa-sup", "QWA Supports", false),
                        tuple("qwa-\u00e9", "qwa-\u00e9", "QWA Accent", false));
        assertThat(result.defaultStylesheet()).isEqualTo("qwa-classic");

        RecordedTheme block = theme(result, "qwa-block");
        assertThat(block.jar()).isFalse();
        assertThat(block.location()).isEqualTo(ROOTS.resolve("valid/qwa-block").toString());
        assertThat(block.files())
                .containsExactly(
                        "assets/a.css",
                        "parts/header.html",
                        "screenshot.png",
                        "style.css",
                        "templates/index.html",
                        "theme.json");
        assertThat(block.sizes()).containsExactly(7L, 62L, 69L, 88L, 100L, 345L);
        assertThat(block.rawHeaders())
                .containsEntry("Name", "QWA Block")
                .containsEntry("Version", "0.7")
                .containsEntry("Tags", "full-site-editing");
        assertThat(block.themeJson())
                .hasValueSatisfying(text -> assertThat(text)
                        .startsWith("{ \"version\": 3, \"settings\": { \"layout\": { \"contentSize\": \"640px\""));
        assertThat(block.declaration()).isEmpty();
        assertThat(theme(result, "qwa-sup").files()).containsExactly("index.php", "quarkword-theme.json", "style.css");
        assertThat(theme(result, "qwa-sup").declaration())
                .hasValueSatisfying(text -> assertThat(text).startsWith("{\n  \"version\": 1,\n  \"supports\": ["));
    }

    @Test
    void blockThemesAndFolders() throws IOException {
        Path dirIndex = temp.resolve("qwa-dirindex");
        Files.createDirectories(dirIndex.resolve("templates/index.html"));
        Files.writeString(dirIndex.resolve("style.css"), "/*\nTheme Name: QWA Dir Index\n*/\n");
        Files.writeString(dirIndex.resolve("index.php"), "<?php\n");

        ThemeIndexer.Result result = ThemeIndexer.index(
                List.of(root("valid"), new ThemeRoot(temp.toString(), temp, false)), Optional.of("qwa-classic"));

        assertThat(result.problems()).isEmpty();
        assertThat(result.themes())
                .extracting(IndexedTheme::theme)
                .filteredOn(theme -> List.of(
                                "qwa-block",
                                "qwa-oldblock",
                                "qwa-hybrid",
                                "qwa-partsonly",
                                "qwa-dirindex",
                                "qwa-child2",
                                "qwa-classic",
                                "qwa-group/qwa-nestedblock")
                        .contains(theme.stylesheet()))
                .extracting(
                        RecordedTheme::stylesheet,
                        RecordedTheme::blockTheme,
                        RecordedTheme::templatesFolder,
                        RecordedTheme::partsFolder)
                .containsExactly(
                        tuple("qwa-block", true, "templates", "parts"),
                        tuple("qwa-child2", true, "templates", "parts"),
                        tuple("qwa-classic", false, "templates", "parts"),
                        tuple("qwa-dirindex", false, "templates", "parts"),
                        tuple("qwa-group/qwa-nestedblock", true, "templates", "parts"),
                        tuple("qwa-hybrid", true, "templates", "parts"),
                        tuple("qwa-oldblock", true, "block-templates", "block-template-parts"),
                        tuple("qwa-partsonly", false, "templates", "parts"));
        assertThat(theme(result, "qwa-dirindex").files()).containsExactly("index.php", "style.css");
    }

    @Test
    void brokenThemesFailWithWordPressMessages() {
        assertThat(problems("qwa-orphan"))
                .containsExactly(location("qwa-orphan", "qwa-orphan")
                        + ": The parent theme is missing. Please install the \"qwa-missing\" parent theme.");
        assertThat(problems("qwa-self"))
                .containsExactly(location("qwa-self", "qwa-self")
                        + ": The theme defines itself as its parent theme. Please check the Template header.");
        assertThat(problems("qwa-loop"))
                .containsExactly(
                        location("qwa-loop", "qwa-loopa") + ": The \"qwa-loopb\" theme is not a valid parent theme.",
                        location("qwa-loop", "qwa-loopb") + ": The \"qwa-loopa\" theme is not a valid parent theme.");
        assertThat(problems("qwa-noindex"))
                .containsExactly(location("qwa-noindex", "qwa-noindex")
                        + ": Template is missing. Standalone themes need to have a templates/index.html or index.php"
                        + " template file. Child themes need to have a Template header in the style.css stylesheet.");
        assertThat(problems("qwa-grand2"))
                .containsExactly(location("qwa-grand2", "qwa-grand2")
                        + ": The \"qwa-child2\" theme is not a valid parent theme.");
        assertThat(problems("qwa-case2"))
                .containsExactly(location("qwa-case2", "qwa-case2")
                        + ": The parent theme is missing. Please install the \"QWA-Block\" parent theme.");
        assertThat(problems("qwa-nostyle"))
                .containsExactly(location("qwa-nostyle", "qwa-nostyle") + ": Stylesheet is missing.");
        assertThat(problems("qwa-emptygroup"))
                .containsExactly(location("qwa-emptygroup", "qwa-emptygroup") + ": Stylesheet is missing.");
        assertThat(problems("qwa-bgroup"))
                .containsExactly(location("qwa-bgroup", "qwa-bgroup/qwa-bchild")
                        + ": The parent theme is missing. Please install the \"qwa-bparent\" parent theme.");
    }

    @Test
    void childrenOfBrokenParentsHaveNoMessageOfTheirOwn() {
        ThemeIndexer.Result result = ThemeIndexer.index(List.of(root("qwa-brokenparents")), Optional.empty());

        assertThat(result.problems())
                .containsExactly(
                        location("qwa-brokenparents", "qwa-c3")
                                + ": The parent theme is missing. Please install the \"qwa-missing3\" parent theme.",
                        location("qwa-brokenparents", "qwa-c5grp") + ": Stylesheet is missing.",
                        location("qwa-brokenparents", "qwa-selfp")
                                + ": The theme defines itself as its parent theme. Please check the Template header.");
        assertThat(result.themes()).isEmpty();
    }

    @Test
    void groupedThemeNamingItsOwnFolderIsStandalone() {
        ThemeIndexer.Result result = ThemeIndexer.index(List.of(root("qwa-sgroup")), Optional.of("qwa-sgchild"));

        assertThat(result.problems()).isEmpty();
        assertThat(result.themes())
                .extracting(IndexedTheme::theme)
                .extracting(RecordedTheme::stylesheet, RecordedTheme::template, RecordedTheme::blockTheme)
                .containsExactly(
                        tuple("qwa-sgchild", "qwa-sgroup/qwa-sself", false),
                        tuple("qwa-sgroup/qwa-sself", "qwa-sgroup/qwa-sself", false));
    }

    @Test
    void dotAndCvsDirectoriesAreNotThemes() {
        ThemeIndexer.Result result = ThemeIndexer.index(List.of(root("qwa-skipped")), Optional.empty());

        assertThat(result.themes()).isEmpty();
        assertThat(result.problems())
                .containsExactly(
                        location("qwa-skipped", "qwa-cvsgroup") + ": Stylesheet is missing.",
                        location("qwa-skipped", "qwa-hidgroup") + ": Stylesheet is missing.");
    }

    @Test
    void screenshotFromTheThemeOnly() {
        ThemeIndexer.Result result = ThemeIndexer.index(List.of(root("valid")), Optional.of("qwa-classic"));

        assertThat(theme(result, "qwa-block").screenshot()).contains("screenshot.png");
        assertThat(theme(result, "qwa-child2").screenshot()).isEmpty();
    }

    @Test
    void filesSkipDotSegmentsAndOutsideLinks() throws IOException {
        Path root = Files.createDirectories(temp.resolve("root"));
        Path theme = Files.createDirectories(root.resolve("qwa-files"));
        Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QWA Files\n*/\n");
        Files.writeString(theme.resolve("index.php"), "<?php\n");
        Files.createDirectories(theme.resolve(".git"));
        Files.writeString(theme.resolve(".git/config"), "[core]\n");
        Files.createDirectories(theme.resolve("assets"));
        Files.writeString(theme.resolve("assets/.env"), "SECRET=1\n");
        Files.writeString(theme.resolve("assets/a.css"), "a{}\n");
        Files.writeString(temp.resolve("outside.css"), "secret{}\n");
        Files.createSymbolicLink(theme.resolve("assets/out.css"), Path.of("../../../outside.css"));
        Files.createSymbolicLink(theme.resolve("assets/abs.css"), temp.resolve("outside.css"));
        Files.createSymbolicLink(theme.resolve("assets/in.css"), Path.of("a.css"));
        Files.createSymbolicLink(theme.resolve("assets/loop"), Path.of(".."));
        Files.createSymbolicLink(theme.resolve("up"), Path.of(".."));
        Files.createSymbolicLink(theme.resolve("dangling.css"), Path.of("missing.css"));
        Path away = Files.createDirectories(temp.resolve("away"));
        Files.writeString(away.resolve("style.css"), "/*\nTheme Name: QWA Away\n*/\n");
        Files.writeString(away.resolve("index.php"), "<?php\n");
        Files.createSymbolicLink(root.resolve("qwa-away"), away);
        Path inner = Files.createDirectories(root.resolve("qwa-lgroup/qwa-inner"));
        Files.writeString(inner.resolve("style.css"), "/*\nTheme Name: QWA Inner\n*/\n");
        Files.writeString(inner.resolve("index.php"), "<?php\n");
        Files.createSymbolicLink(root.resolve("qwa-lgroup/qwa-away"), away);

        ThemeIndexer.Result result =
                ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of("qwa-files"));

        assertThat(result.problems()).isEmpty();
        assertThat(result.themes())
                .extracting(t -> t.theme().stylesheet())
                .containsExactly("qwa-files", "qwa-lgroup/qwa-inner");
        RecordedTheme files = result.themes().get(0).theme();
        assertThat(files.files()).containsExactly("assets/a.css", "assets/in.css", "index.php", "style.css");
        assertThat(files.sizes()).containsExactly(4L, 4L, 6L, 28L);
        assertThat(result.warnings())
                .containsExactlyInAnyOrder(
                        root + "/qwa-away: left out, a link pointing outside the theme root",
                        root + "/qwa-lgroup/qwa-away: left out, a link pointing outside the theme root",
                        root + "/qwa-files/assets/out.css: left out, a link pointing outside the theme",
                        root + "/qwa-files/assets/abs.css: left out, a link pointing outside the theme",
                        root + "/qwa-files/assets/loop: left out, a link to a directory it is inside",
                        root + "/qwa-files/up: left out, a link pointing outside the theme",
                        root + "/qwa-files/dangling.css: left out, a link whose target does not exist");
    }

    @Test
    void themeJsonAndStyleFilesWithoutAVersionWarn() throws IOException {
        Path root = Files.createDirectories(temp.resolve("versions"));
        Path lost = blockTheme(root, "qwa-lost");
        Files.writeString(lost.resolve("theme.json"), "{\"settings\":{\"color\":{}}}\n");
        Files.createDirectories(lost.resolve("styles/Sub"));
        Files.writeString(lost.resolve("styles/a.json"), "{\"title\":\"A\"}\n");
        Files.writeString(lost.resolve("styles/Sub/b.JSON"), "{\"version\":null,\"title\":\"B\"}\n");
        Files.writeString(lost.resolve("styles/c.json"), "{\"version\":3,\"title\":\"C\"}\n");
        Files.writeString(lost.resolve("styles/notes.txt"), "{\"title\":\"not a style file\"}\n");
        Files.writeString(lost.resolve("styles/bad.json"), "{\"title\":\n");
        Files.writeString(lost.resolve("styles/list.json"), "[1,2]\n");
        Files.writeString(lost.resolve("other.json"), "{\"title\":\"outside styles\"}\n");
        Path kept = blockTheme(root, "qwa-kept");
        Files.writeString(kept.resolve("theme.json"), "{\"version\":3}\n");
        Files.createDirectories(kept.resolve("styles"));
        Files.writeString(kept.resolve("styles/x.json"), "{\"version\":2,\"title\":\"X\"}\n");

        ThemeIndexer.Result result =
                ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of("qwa-kept"));

        assertThat(result.problems()).isEmpty();
        String empty = ": no \"version\"; WordPress reads it as empty, so its settings and styles are not used.";
        assertThat(result.warnings())
                .containsExactly(
                        root + "/qwa-lost/theme.json" + empty,
                        root + "/qwa-lost/styles/Sub/b.JSON" + empty,
                        root + "/qwa-lost/styles/a.json" + empty);
    }

    @Test
    void fontSourceWarningNamesTheFile() throws IOException {
        // the test theme's own theme.json: one source has a query string, so its extension is not one WordPress reads
        Path root = Files.createDirectories(temp.resolve("fonts"));
        copyTree(Path.of(PageSites.JAR_THEMES + "qwvarblock"), root.resolve("qwvarblock"));
        Path other = blockTheme(root, "qwa-fonts");
        Files.writeString(
                other.resolve("theme.json"),
                "{\"version\":3,\"settings\":{\"typography\":{\"fontFamilies\":[{\"fontFamily\":\"A\","
                        + "\"fontFace\":[{\"src\":[\"data:font/woff2;base64,AAAA\",\" data:x\",\"a.woff\","
                        + "\"b.WOFF2\",\"c\",{\"x\":1},\"d/e.otf/\"]},{\"src\":\"f.eot\"},{\"src\":7}]},"
                        + "{\"fontFace\":{\"one\":{\"src\":\"g.svg\"}}}]}}}\n");
        Files.createDirectories(other.resolve("styles/blocks"));
        Files.writeString(
                other.resolve("styles/blocks/part.json"),
                "{\"version\":3,\"blockTypes\":[\"core/group\"],\"settings\":{\"typography\":{\"fontFamilies\":"
                        + "[{\"fontFace\":[{\"src\":\"h.ttf?x\"}]}]}}}\n");
        Files.writeString(other.resolve("styles/broken.json"), "{\"version\":3,\"settings\":\n");

        ThemeIndexer.Result result =
                ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of("qwvarblock"));

        assertThat(result.problems()).isEmpty();
        String reads = "\" has no extension WordPress reads (woff2, woff, ttf, eot, otf); WordPress leaves it out";
        assertThat(result.warnings())
                .containsExactly(
                        root + "/qwa-fonts/theme.json: font face source \"b.WOFF2" + reads,
                        root + "/qwa-fonts/theme.json: font face source \"c" + reads,
                        root + "/qwa-fonts/theme.json: font face source \"g.svg" + reads,
                        root + "/qwa-fonts/styles/blocks/part.json: font face source \"h.ttf?x" + reads,
                        root + "/qwvarblock/theme.json: font face source \"https://cdn.example/qwmono.woff2?v=2"
                                + reads);
    }

    @Test
    void fontSourceWarningEscapesControls() throws IOException {
        // a source holding a line feed and a bell prints them escaped, on one line
        Path root = Files.createDirectories(temp.resolve("controls"));
        Path theme = blockTheme(root, "qwa-controls");
        Files.writeString(
                theme.resolve("theme.json"),
                "{\"version\":3,\"settings\":{\"typography\":{\"fontFamilies\":[{\"fontFace\":[{\"src\":"
                        + "\"x.woff\\nINFO forged\\u0007\\r\\t\\u007f\\u0085\\u2028\\u00e9\"}]}]}}}\n");

        ThemeIndexer.Result result =
                ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of("qwa-controls"));

        assertThat(result.warnings())
                .containsExactly(root + "/qwa-controls/theme.json: font face source \"x.woff\\nINFO forged\\u0007\\r"
                        + "\\t\\u007F\\u0085\\u2028\u00e9\" has no extension WordPress reads (woff2, woff, ttf,"
                        + " eot, otf); WordPress leaves it out");
        assertThat(result.warnings().get(0)).doesNotContain("\n").doesNotContain("\u0007");
    }

    @Test
    void stylesheetsSharingATermSlugWarn() throws IOException {
        Path root = theme(theme(theme(temp.resolve("slugs"), "qwa-slug"), "QWA-Slug"), "qwa-other");

        ThemeIndexer.Result result =
                ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of("qwa-slug"));

        assertThat(result.problems()).isEmpty();
        assertThat(result.themes()).hasSize(3);
        assertThat(result.warnings())
                .containsExactly("The themes QWA-Slug and qwa-slug share the theme term slug \"qwa-slug\": WordPress"
                        + " files the saved templates, template parts and global styles of each under one term, so"
                        + " one of them never finds its own; rename all but one theme's folder.");
    }

    @Test
    void oneStylesheetInTwoRootsFails() throws IOException {
        Path first = theme(temp.resolve("first"), "qwa-twin");
        Path second = theme(temp.resolve("second"), "qwa-twin");

        ThemeIndexer.Result result = ThemeIndexer.index(
                List.of(new ThemeRoot(first.toString(), first, false), new ThemeRoot(second.toString(), second, false)),
                Optional.empty());

        assertThat(result.themes()).isEmpty();
        assertThat(result.problems())
                .containsExactly("The theme qwa-twin is installed more than once: " + first + "/qwa-twin/style.css, "
                        + second + "/qwa-twin/style.css");
    }

    @Test
    void defaultTheme() throws IOException {
        ThemeIndexer.Result unset = ThemeIndexer.index(List.of(root("valid")), Optional.empty());
        assertThat(unset.defaultStylesheet()).isEmpty();
        assertThat(unset.problems())
                .containsExactly("15 themes are installed (qwa-block, qwa-child2, qwa-classic, qwa-five,"
                        + " qwa-group/qwa-nested, qwa-group/qwa-nestedblock, qwa-group/qwa-nestedchild, qwa-headers,"
                        + " qwa-hybrid, qwa-kid, qwa-noname, qwa-oldblock, qwa-partsonly, qwa-sup, qwa-\u00e9): set"
                        + " quarkword.theme.default to the one sites use by default");

        ThemeIndexer.Result unknown = ThemeIndexer.index(List.of(root("valid")), Optional.of("qwa-gone"));
        assertThat(unknown.defaultStylesheet()).isEmpty();
        assertThat(unknown.problems())
                .containsExactly("quarkword.theme.default is \"qwa-gone\", which names no installed theme (installed:"
                        + " qwa-block, qwa-child2, qwa-classic, qwa-five, qwa-group/qwa-nested,"
                        + " qwa-group/qwa-nestedblock, qwa-group/qwa-nestedchild, qwa-headers, qwa-hybrid, qwa-kid,"
                        + " qwa-noname, qwa-oldblock, qwa-partsonly, qwa-sup, qwa-\u00e9)");

        Path single = theme(temp.resolve("single"), "qwa-only");
        ThemeIndexer.Result one =
                ThemeIndexer.index(List.of(new ThemeRoot(single.toString(), single, false)), Optional.empty());
        assertThat(one.problems()).isEmpty();
        assertThat(one.defaultStylesheet()).isEqualTo("qwa-only");

        Path empty = Files.createDirectories(temp.resolve("empty"));
        ThemeIndexer.Result none =
                ThemeIndexer.index(List.of(new ThemeRoot(empty.toString(), empty, false)), Optional.empty());
        assertThat(none.problems())
                .containsExactly("No theme is installed: add one under META-INF/quarkword/themes/ in the application"
                        + " or a dependency, or a directory of themes to quarkword.theme.directories");

        Path missing = temp.resolve("missing");
        ThemeIndexer.Result absent =
                ThemeIndexer.index(List.of(new ThemeRoot(missing.toString(), missing, false)), Optional.empty());
        assertThat(absent.problems()).containsExactly(missing + ": not a directory");
    }

    @Test
    void hostileThemesAreBoundedAndNeverThrow() throws IOException {
        Path root = Files.createDirectories(temp.resolve("hostile"));

        Path big = theme(root, "qwa-big");
        try (RandomAccessFile file =
                new RandomAccessFile(big.resolve("qwa-big/style.css").toFile(), "rw")) {
            file.setLength(0);
            file.write("/*\nTheme Name: Big\n*/\n".getBytes(StandardCharsets.US_ASCII));
            file.setLength(100L * 1024 * 1024);
        }
        Path many = theme(root, "qwa-many");
        Files.createDirectories(many.resolve("qwa-many/files"));
        for (int i = 0; i < 3000; i++) {
            Files.writeString(many.resolve("qwa-many/files/f" + i + ".css"), "");
        }
        Path odd = theme(root, "qwa-odd");
        for (String name : List.of(
                "\u00e9.css",
                "e\u0301.css",
                "\u202eevil.css",
                "zw\u200bj.css",
                "emoji-\ud83d\ude00.css",
                "new\nline.css",
                "back\\slash.css",
                "tab\t.css",
                "colon:.css",
                "q?.css",
                "star*.css",
                "percent%2e.css",
                "space .css",
                "zero.css")) {
            Files.writeString(odd.resolve("qwa-odd").resolve(name), name.equals("zero.css") ? "" : "x");
        }
        Files.createDirectories(odd.resolve("qwa-odd/CVS"));
        Files.writeString(odd.resolve("qwa-odd/CVS/kept.css"), "x");
        Path zero = Files.createDirectories(root.resolve("qwa-zero"));
        Files.writeString(zero.resolve("style.css"), "");
        Files.writeString(zero.resolve("index.php"), "");
        Files.writeString(zero.resolve("theme.json"), "");

        ThemeIndexer.Result result = bounded(
                "hostile themes",
                3000L * 50,
                () -> ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of("qwa-big")));

        assertThat(result.problems()).containsExactly(root + "/qwa-zero/theme.json: not a JSON object");
        assertThat(result.themes())
                .extracting(t -> t.theme().stylesheet())
                .containsExactly("qwa-big", "qwa-many", "qwa-odd");
        RecordedTheme bigTheme = result.themes().get(0).theme();
        assertThat(bigTheme.rawHeaders()).containsEntry("Name", "Big");
        assertThat(bigTheme.sizes()).containsExactly(6L, 104_857_600L);
        assertThat(result.themes().get(1).theme().files()).hasSize(3002);
        assertThat(result.themes().get(2).theme().files())
                .containsExactly(
                        "CVS/kept.css",
                        "back\\slash.css",
                        "colon:.css",
                        "emoji-\ud83d\ude00.css",
                        "e\u0301.css",
                        "index.php",
                        "new\nline.css",
                        "percent%2e.css",
                        "q?.css",
                        "space .css",
                        "star*.css",
                        "style.css",
                        "tab\t.css",
                        "zero.css",
                        "zw\u200bj.css",
                        "\u00e9.css",
                        "\u202eevil.css");
    }

    @Test
    void themesOverTheLimitsAreProblems() throws IOException {
        Path root = Files.createDirectories(temp.resolve("limits"));
        Path deep = theme(root, "qwa-deep");
        Path dir = deep.resolve("qwa-deep");
        for (int i = 0; i < 5; i++) {
            dir = Files.createDirectories(dir.resolve("d" + i));
        }
        Files.writeString(dir.resolve("deep.css"), "x");
        Path wide = theme(root, "qwa-wide");
        for (int i = 0; i < 20; i++) {
            Files.writeString(wide.resolve("qwa-wide/w" + i + ".css"), "x");
        }
        Path json = theme(root, "qwa-json");
        Files.writeString(json.resolve("qwa-json/theme.json"), "{\"version\":3,\"x\":\"" + "y".repeat(100) + "\"}");
        Files.writeString(json.resolve("qwa-json/quarkword-theme.json"), "{\"z\":\"" + "y".repeat(100) + "\"}");

        ThemeIndexer.Result result = ThemeIndexer.index(
                List.of(new ThemeRoot(root.toString(), root, false)),
                Optional.empty(),
                new ThemeIndexer.Limits(10, 4, 64));

        assertThat(ThemeIndexer.Limits.DEFAULT).isEqualTo(new ThemeIndexer.Limits(20_000, 32, 4_194_304L));
        assertThat(result.themes()).isEmpty();
        assertThat(result.problems())
                .containsExactly(
                        root + "/qwa-deep: directories deeper than 4 levels",
                        root + "/qwa-json/theme.json: larger than 64 bytes",
                        root + "/qwa-json/quarkword-theme.json: larger than 64 bytes",
                        root + "/qwa-wide: more than 10 files and directories");
    }

    private static ThemeRoot root(String name) {
        Path base = ROOTS.resolve(name);
        return new ThemeRoot(base.toString(), base, false);
    }

    private static List<String> problems(String root) {
        ThemeIndexer.Result result = ThemeIndexer.index(List.of(root(root)), Optional.empty());
        return result.problems();
    }

    private static String location(String root, String stylesheet) {
        return ROOTS.resolve(root) + "/" + stylesheet + "/style.css";
    }

    private static RecordedTheme theme(ThemeIndexer.Result result, String stylesheet) {
        return result.themes().stream()
                .map(IndexedTheme::theme)
                .filter(theme -> theme.stylesheet().equals(stylesheet))
                .findFirst()
                .orElseThrow();
    }

    /** Copies the folder {@code from} with its files to {@code to}. */
    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Path target = to.resolve(from.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target);
                }
            }
        }
    }

    /** A minimal block theme named stylesheet in root; answers its folder. */
    private static Path blockTheme(Path root, String stylesheet) throws IOException {
        Path dir =
                Files.createDirectories(root.resolve(stylesheet + "/templates")).getParent();
        Files.writeString(dir.resolve("style.css"), "/*\nTheme Name: " + stylesheet + "\n*/\n");
        Files.writeString(dir.resolve("templates/index.html"), "<!-- wp:post-content /-->\n");
        return dir;
    }

    /** A minimal classic theme named stylesheet in root; answers root. */
    private static Path theme(Path root, String stylesheet) throws IOException {
        Path dir = Files.createDirectories(root.resolve(stylesheet));
        Files.writeString(dir.resolve("style.css"), "/*\nTheme Name: " + stylesheet + "\n*/\n");
        Files.writeString(dir.resolve("index.php"), "<?php\n");
        return root;
    }
}
