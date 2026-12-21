package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.RecordedThemes;

/**
 * The files of the installed themes as the running application reads them: a child's file before its parent's, only
 * indexed files, folders listed at any depth, file URLs chosen as WordPress chooses them, and files of a theme
 * directory read from disk each time, refused once they leave their theme. Expected values are WordPress 7.1.3's for
 * the same themes, with the child theme qwa-child2 of qwa-block active.
 */
class ThemeFilesTest {

    static final String SITE = "http://example.org";

    @TempDir
    Path temp;

    /** The registry over the given theme roots, the default theme qwa-classic, read without the application. */
    static ThemeRegistry registry(StubSite site, Path... roots) {
        List<ThemeRoot> themeRoots = new ArrayList<>();
        themeRoots.add(valid());
        for (Path root : roots) {
            themeRoots.add(new ThemeRoot(root.toString(), root, false));
        }
        ThemeIndexer.Result result = ThemeIndexer.index(themeRoots, Optional.of("qwa-classic"));
        assertThat(result.problems()).isEmpty();
        return new ThemeRegistry(
                new RecordedThemes(
                        result.themes().stream().map(IndexedTheme::theme).toList(), result.defaultStylesheet()),
                site);
    }

    static ThemeRoot valid() {
        Path root = Path.of(ThemeApp.root("valid"));
        return new ThemeRoot(root.toString(), root, false);
    }

    /** The view of qwa-child2 active on site 1. */
    static ActiveThemeView child2(StubSite site, Path... roots) {
        ThemeRegistry registry = registry(site.on(1), roots);
        site.option("stylesheet", TextNode.valueOf("qwa-child2")).option("template", TextNode.valueOf("qwa-block"));
        ActiveThemeView view = registry.active();
        assertThat(view.theme().stylesheet()).isEqualTo("qwa-child2");
        return view;
    }

    @Test
    void aChildsFileComesBeforeItsParentsAndOnlyIndexedFilesAreFound() {
        ActiveThemeView view = child2(StubSite.none());

        assertThat(view.file("parts/header.html").map(ThemeFile::text))
                .contains("<!-- wp:paragraph --><p>Child header part</p><!-- /wp:paragraph -->\n");
        assertThat(view.file("//parts/header.html").map(ThemeFile::text))
                .contains("<!-- wp:paragraph --><p>Child header part</p><!-- /wp:paragraph -->\n");
        assertThat(view.parent().orElseThrow().file("parts/header.html").map(ThemeFile::text))
                .contains("<!-- wp:paragraph --><p>Header part</p><!-- /wp:paragraph -->\n");
        assertThat(view.file("assets/a.css").map(ThemeFile::text)).contains("body{}\n");
        assertThat(view.file("assets/a.css").map(ThemeFile::size)).contains(7L);
        assertThat(view.theme().file("assets/a.css")).isEmpty();
        assertThat(view.file("style2.css").map(ThemeFile::path)).contains("style2.css");
        for (String name : new String[] {
            "missing.css",
            "../style.css",
            "parts/../style.css",
            "./style2.css",
            "parts",
            "parts/",
            "",
            "0",
            "assets/../assets/a.css",
            "PARTS/header.html",
            "parts/header.html\u0000",
            "qwa-block/assets/a.css"
        }) {
            assertThat(view.file(name)).as(name).isEmpty();
        }
        assertThat(view.file(null)).isEmpty();
        assertThat(view.chain()).extracting(InstalledTheme::stylesheet).containsExactly("qwa-child2", "qwa-block");
    }

    @Test
    void fileUrisFollowWordPress() {
        ActiveThemeView view = child2(StubSite.none());
        Map<String, String[]> expected = new LinkedHashMap<>();
        // name -> get_theme_file_uri, get_parent_theme_file_uri
        expected.put("style2.css", new String[] {"qwa-child2/style2.css", "qwa-block/style2.css"});
        expected.put("assets/a.css", new String[] {"qwa-block/assets/a.css", "qwa-block/assets/a.css"});
        expected.put("parts/header.html", new String[] {"qwa-child2/parts/header.html", "qwa-block/parts/header.html"});
        expected.put("missing.css", new String[] {"qwa-block/missing.css", "qwa-block/missing.css"});
        expected.put("../style.css", new String[] {"qwa-block/../style.css", "qwa-block/../style.css"});
        expected.put(
                "parts/../style.css", new String[] {"qwa-child2/parts/../style.css", "qwa-block/parts/../style.css"});
        expected.put(
                "//parts/header.html", new String[] {"qwa-child2/parts/header.html", "qwa-block/parts/header.html"});
        expected.put("/style2.css", new String[] {"qwa-child2/style2.css", "qwa-block/style2.css"});
        expected.put("./style2.css", new String[] {"qwa-child2/./style2.css", "qwa-block/./style2.css"});
        expected.put("parts", new String[] {"qwa-child2/parts", "qwa-block/parts"});
        expected.put("parts/", new String[] {"qwa-child2/parts/", "qwa-block/parts/"});
        expected.put("style2.css/", new String[] {"qwa-block/style2.css/", "qwa-block/style2.css/"});
        expected.put(
                "nope/../style2.css", new String[] {"qwa-block/nope/../style2.css", "qwa-block/nope/../style2.css"});
        expected.put(
                "style2.css/../style.css",
                new String[] {"qwa-block/style2.css/../style.css", "qwa-block/style2.css/../style.css"});
        expected.put("", new String[] {"qwa-child2", "qwa-block"});
        expected.put("/", new String[] {"qwa-child2", "qwa-block"});
        expected.put("0", new String[] {"qwa-child2", "qwa-block"});
        expected.put("/0", new String[] {"qwa-child2", "qwa-block"});
        expected.put("00", new String[] {"qwa-block/00", "qwa-block/00"});
        expected.put(
                "templates/index.html",
                new String[] {"qwa-block/templates/index.html", "qwa-block/templates/index.html"});
        expected.put("theme.json", new String[] {"qwa-child2/theme.json", "qwa-block/theme.json"});
        expected.forEach((name, uris) -> {
            assertThat(view.fileUri(SITE, name))
                    .as("get_theme_file_uri(%s)", name)
                    .isEqualTo("http://example.org/wp-content/themes/" + uris[0]);
            assertThat(view.parentFileUri(SITE, name))
                    .as("get_parent_theme_file_uri(%s)", name)
                    .isEqualTo("http://example.org/wp-content/themes/" + uris[1]);
        });
        assertThat(view.fileUri("https://example.org", "assets/a.css"))
                .isEqualTo("https://example.org/wp-content/themes/qwa-block/assets/a.css");
        assertThat(view.fileUri(SITE, null)).isEqualTo("http://example.org/wp-content/themes/qwa-child2");
        assertThat(view.fileUri(SITE, "x/".repeat(3000) + "y"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-block/" + "x/".repeat(3000) + "y");
    }

    @Test
    void aThemeWithoutParentAnswersItsOwnUris() {
        StubSite site = StubSite.none();
        ThemeRegistry registry = registry(site.on(1));
        site.option("stylesheet", TextNode.valueOf("qwa-classic")).option("template", TextNode.valueOf("qwa-classic"));
        ActiveThemeView view = registry.active();

        assertThat(view.parent()).isEmpty();
        assertThat(view.chain()).extracting(InstalledTheme::stylesheet).containsExactly("qwa-classic");
        assertThat(view.active().stylesheetDirectoryUri(SITE))
                .isEqualTo("http://example.org/wp-content/themes/qwa-classic");
        assertThat(view.active().templateDirectoryUri(SITE))
                .isEqualTo("http://example.org/wp-content/themes/qwa-classic");
        assertThat(view.fileUri(SITE, "missing.css"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-classic/missing.css");
        assertThat(view.fileUri(SITE, "index.php"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-classic/index.php");
        assertThat(view.parentFileUri(SITE, "0")).isEqualTo("http://example.org/wp-content/themes/qwa-classic");
        assertThat(view.parentFileUri(SITE, "x.css"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-classic/x.css");
    }

    @Test
    void foldersAreListedAtAnyDepthInIndexOrder() throws IOException {
        Path root = temp.resolve("root");
        Path theme = root.resolve("qwa-files");
        for (String file : new String[] {
            "templates/single.html",
            "templates/sub/page.html",
            "templates/index.html",
            "templatesx/no.html",
            "parts/header.html"
        }) {
            Files.createDirectories(theme.resolve(file).getParent());
            Files.writeString(theme.resolve(file), "<p>" + file + "</p>\n");
        }
        Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QWA Files\n*/\n");
        ThemeRegistry registry = registry(StubSite.none(), root);
        InstalledTheme files = registry.find("qwa-files").orElseThrow();

        assertThat(files.files("templates"))
                .extracting(ThemeFile::path)
                .containsExactly("templates/index.html", "templates/single.html", "templates/sub/page.html");
        assertThat(files.files("/templates/"))
                .extracting(ThemeFile::path)
                .containsExactly("templates/index.html", "templates/single.html", "templates/sub/page.html");
        assertThat(files.files("templates/sub")).extracting(ThemeFile::path).containsExactly("templates/sub/page.html");
        assertThat(files.files("parts")).extracting(ThemeFile::path).containsExactly("parts/header.html");
        assertThat(files.files("nope")).isEmpty();
        assertThat(files.files("templates/index.html")).isEmpty();
        assertThat(files.files(""))
                .extracting(ThemeFile::path)
                .containsExactly(
                        "parts/header.html",
                        "style.css",
                        "templates/index.html",
                        "templates/single.html",
                        "templates/sub/page.html",
                        "templatesx/no.html");
        assertThat(files.file("templates/sub/page.html").map(ThemeFile::text))
                .contains("<p>templates/sub/page.html</p>\n");

        assertThat(files.templatesFolder()).isEqualTo("templates");
        assertThat(files.partsFolder()).isEqualTo("parts");
        InstalledTheme old = registry.find("qwa-oldblock").orElseThrow();
        assertThat(old.templatesFolder()).isEqualTo("block-templates");
        assertThat(old.partsFolder()).isEqualTo("block-template-parts");
        assertThat(old.files(old.templatesFolder()))
                .extracting(ThemeFile::path)
                .containsExactly("block-templates/index.html");
    }

    @Test
    void directoryFilesAreReadEachTimeAndRefusedOnceTheyLeaveTheirTheme() throws Exception {
        Path root = temp.resolve("root");
        Path theme = root.resolve("qwa-disk");
        Path outside = temp.resolve("secret.txt");
        Files.writeString(outside, "secret\n");
        Files.createDirectories(theme.resolve("assets"));
        Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QWA Disk\n*/\n");
        Files.writeString(theme.resolve("index.php"), "<?php\n");
        for (String name : new String[] {"a.css", "b.css", "c.css", "d.css", "e.css"}) {
            Files.writeString(theme.resolve("assets/" + name), name + "\n");
        }
        Files.createSymbolicLink(theme.resolve("assets/inside.css"), Path.of("a.css"));
        InstalledTheme disk = registry(StubSite.none(), root).find("qwa-disk").orElseThrow();
        assertThat(disk.file("assets/inside.css")).isPresent();

        Files.writeString(theme.resolve("assets/a.css"), "changed\n");
        Files.delete(theme.resolve("assets/b.css"));
        Files.createSymbolicLink(theme.resolve("assets/b.css"), outside);
        Files.delete(theme.resolve("assets/c.css"));
        Files.delete(theme.resolve("assets/d.css"));
        Files.createDirectory(theme.resolve("assets/d.css"));
        Files.delete(theme.resolve("assets/e.css"));
        Process fifo =
                new ProcessBuilder("mkfifo", theme.resolve("assets/e.css").toString()).start();
        assertThat(fifo.waitFor()).isZero();

        assertThat(disk.file("assets/a.css").orElseThrow().text()).isEqualTo("changed\n");
        assertThat(disk.file("assets/a.css").orElseThrow().size()).isEqualTo(6L);
        assertThat(disk.file("assets/inside.css").orElseThrow().read())
                .hasValueSatisfying(bytes ->
                        assertThat(new String(bytes, StandardCharsets.UTF_8)).isEqualTo("changed\n"));
        for (String gone : new String[] {"assets/b.css", "assets/c.css", "assets/d.css", "assets/e.css"}) {
            ThemeFile file = disk.file(gone).orElseThrow();
            assertThat(Bounded.bounded(gone, 1, file::read)).as(gone).isEmpty();
            assertThat(file.bytes()).as(gone).isEmpty();
            assertThat(file.text()).as(gone).isEmpty();
        }
    }

    @Test
    void theContentWidthIsTheThemesElseItsParents() throws IOException {
        Path root = temp.resolve("root");
        Map<String, String> themes = new LinkedHashMap<>();
        themes.put("qwa-wparent", "/*\nTheme Name: QWA Width Parent\n*/\n");
        themes.put("qwa-wchild", "/*\nTheme Name: QWA Width Child\nTemplate: qwa-wparent\n*/\n");
        themes.put("qwa-wown", "/*\nTheme Name: QWA Width Own\nTemplate: qwa-wparent\n*/\n");
        for (Map.Entry<String, String> theme : themes.entrySet()) {
            Files.createDirectories(root.resolve(theme.getKey()));
            Files.writeString(root.resolve(theme.getKey() + "/style.css"), theme.getValue());
        }
        Files.writeString(root.resolve("qwa-wparent/index.php"), "<?php\n");
        Files.writeString(
                root.resolve("qwa-wparent/quarkword-theme.json"), "{\"version\": 1, \"contentWidth\": 640}\n");
        Files.writeString(root.resolve("qwa-wown/quarkword-theme.json"), "{\"version\": 1, \"contentWidth\": 500}\n");
        StubSite site = StubSite.none();
        ThemeRegistry registry = registry(site.on(1), root);

        assertThat(registry.find("qwa-wparent").orElseThrow().contentWidth()).hasValue(640);
        assertThat(registry.find("qwa-wchild").orElseThrow().contentWidth()).hasValue(640);
        assertThat(registry.find("qwa-wown").orElseThrow().contentWidth()).hasValue(500);
        assertThat(registry.find("qwa-classic").orElseThrow().contentWidth()).isEmpty();
        site.option("stylesheet", TextNode.valueOf("qwa-wchild")).option("template", TextNode.valueOf("qwa-wparent"));
        assertThat(registry.active().active().contentWidth()).hasValue(640);
        site.option("stylesheet", TextNode.valueOf("qwa-wown"));
        assertThat(registry.active().active().contentWidth()).hasValue(500);
    }

    @Test
    void filesOpenForStreamingAndReadWithinALimit() throws IOException {
        Path root = temp.resolve("root");
        Path theme = root.resolve("qwa-sizes");
        Files.createDirectories(theme.resolve("assets"));
        Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QWA Sizes\n*/\n");
        Files.writeString(theme.resolve("index.php"), "<?php\n");
        Files.write(theme.resolve("assets/latin1.txt"), new byte[] {'a', (byte) 0xFF, 'b', (byte) 0xC3});
        try (RandomAccessFile huge =
                new RandomAccessFile(theme.resolve("assets/huge.bin").toFile(), "rw")) {
            huge.setLength(67_108_865L);
        }
        InstalledTheme sizes = registry(StubSite.none(), root).find("qwa-sizes").orElseThrow();

        assertThat(sizes.file("assets/latin1.txt").orElseThrow().text()).isEqualTo("a\uFFFDb\uFFFD");

        ThemeFile huge = sizes.file("assets/huge.bin").orElseThrow();
        assertThat(huge.size()).isEqualTo(67_108_865L);
        assertThat(Bounded.bounded("a file over the read limit", 1, huge::read)).isEmpty();
        assertThat(huge.bytes()).isEmpty();
        try (ThemeFile.Opened opened = huge.open().orElseThrow()) {
            assertThat(opened.size()).isEqualTo(67_108_865L);
            ByteBuffer first = ByteBuffer.allocate(16);
            assertThat(opened.channel().read(first)).isEqualTo(16);
        }

        Files.writeString(theme.resolve("assets/latin1.txt"), "longer than before\n");
        try (ThemeFile.Opened opened =
                sizes.file("assets/latin1.txt").orElseThrow().open().orElseThrow()) {
            assertThat(opened.size()).isEqualTo(19L);
        }
    }

    @Test
    void packagedFilesComeFromTheClassPath() throws IOException {
        RecordedTheme jarred = new RecordedTheme(
                "qwa-jarred",
                "qwa-jarred",
                Map.of("Name", "QWA Jarred"),
                true,
                "jar-themes/qwa-jarred",
                List.of("assets/gone.css", "assets/jarred.css", "style.css"),
                List.of(1L, 17L, 66L),
                "templates",
                "parts",
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
        ThemeRegistry registry = new ThemeRegistry(new RecordedThemes(List.of(jarred), "qwa-jarred"), StubSite.none());
        InstalledTheme theme = registry.defaultTheme();

        assertThat(theme.file("assets/jarred.css").orElseThrow().text()).isEqualTo("body{color:#123}\n");
        try (ThemeFile.Opened opened =
                theme.file("assets/jarred.css").orElseThrow().open().orElseThrow()) {
            assertThat(opened.size()).isEqualTo(17L);
        }
        assertThat(theme.file("assets/gone.css").orElseThrow().open()).isEmpty();
        assertThat(theme.file("assets/gone.css").orElseThrow().read()).isEmpty();
        assertThat(registry.active().theme()).isSameAs(theme);
    }
}
