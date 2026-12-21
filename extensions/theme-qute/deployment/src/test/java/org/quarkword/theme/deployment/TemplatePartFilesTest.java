package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.blocksrender.TemplatePartFiles.FilePart;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.ThemeTemplateParts;
import org.quarkword.theme.ThemeTemplateParts.PartFile;
import org.quarkword.theme.runtime.ThemeTemplatePartFiles;

/**
 * Template part files of themes installed from a directory, read without the application: the areas and titles a
 * theme's merged {@code theme.json} gives them, and dot-named files, which are never parts. Expected values are
 * WordPress 7.1.3's for the same files.
 */
class TemplatePartFilesTest {

    static final Path JAR_THEMES = Path.of("src/test/resources/jar-themes");

    static final String HYBRID_HEADER = para("qwhybrid part header") + "\n";
    static final String HYBRID_DEEP = para("qwhybrid part sub/deep") + "\n";
    static final String HYBRID_OVERLAY = para("qwhybrid part overlay") + "\n";

    @TempDir
    Path root;

    @Test
    void mergedAreasApply() {
        install("qwhybrid", "qwhybridkid");
        copy(JAR_THEMES.resolve("qwhybridkid-json/template-parts"), root.resolve("qwhybridkid"));
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site.on(1), root);
        site.option("stylesheet", TextNode.valueOf("qwhybridkid")).option("template", TextNode.valueOf("qwhybrid"));

        Map<String, Seen> expected = new LinkedHashMap<>();
        // the child's entry over the parent's first: its area and title
        expected.put("header", part("header", "Kid Header", "footer", HYBRID_HEADER, "qwhybrid"));
        // the child's second entry has no title: the parent's second entry gives it
        expected.put("kidpart", part("kidpart", "No Area", "header", para("kidpart"), "qwhybridkid"));
        // the parent's noarea entry is replaced, so noarea has none
        expected.put(
                "noarea", part("noarea", "noarea", "uncategorized", para("qwhybrid part noarea") + "\n", "qwhybrid"));
        expected.put("side", part("side", "Side", "uncategorized", para("qwhybrid part side") + "\n", "qwhybrid"));
        expected.put("bogus", part("bogus", "Bogus", "uncategorized", para("qwhybrid part bogus") + "\n", "qwhybrid"));
        expected.put("overlay", part("overlay", "Overlay", "navigation-overlay", HYBRID_OVERLAY, "qwhybrid"));
        expected.put(
                "unlisted",
                part("unlisted", "unlisted", "uncategorized", para("qwhybrid part unlisted") + "\n", "qwhybrid"));
        assertThat(found(registry, expected.keySet())).isEqualTo(expected);

        ThemeTemplatePartFiles files = new ThemeTemplatePartFiles(registry);
        assertThat(files.find("qwhybridkid", "header")).contains(new FilePart(HYBRID_HEADER, "footer"));
        assertThat(files.find("qwhybridkid", "kidpart")).contains(new FilePart(para("kidpart"), "header"));
        assertThat(files.find("qwhybrid", "header")).isEmpty();
    }

    @Test
    void titlesAndAreasAsWordPress() {
        String json = "{\"version\":3,\"templateParts\":[{\"name\":\"notitle\",\"area\":\"footer\"},"
                + "{\"name\":\"num\",\"area\":7,\"title\":5},{\"name\":\"upper\",\"area\":\"HEADER\",\"title\":\"Upper\"},"
                + "{\"name\":\"sp\",\"area\":\" header\",\"title\":\"Sp\"},"
                + "{\"name\":\"unc\",\"area\":\"uncategorized\",\"title\":\"Unc\"},"
                + "{\"name\":\"dup\",\"area\":\"header\",\"title\":\"First\"},"
                + "{\"name\":\"dup\",\"area\":\"footer\",\"title\":\"Second\"},"
                + "{\"name\":\"blank\",\"area\":\"header\",\"title\":\"\"},"
                + "{\"name\":\"nullarea\",\"area\":null,\"title\":\"Null Area\"}]}";
        List<String> names = List.of("notitle", "num", "upper", "sp", "unc", "dup", "blank", "nullarea");
        ThemeRegistry registry = solo(json, names);

        Map<String, Seen> expected = new LinkedHashMap<>();
        expected.put("notitle", solo("notitle", "notitle", "footer"));
        expected.put("num", solo("num", "5", "uncategorized"));
        expected.put("upper", solo("upper", "Upper", "uncategorized"));
        expected.put("sp", solo("sp", "Sp", "uncategorized"));
        expected.put("unc", solo("unc", "Unc", "uncategorized"));
        expected.put("dup", solo("dup", "Second", "footer"));
        expected.put("blank", solo("blank", "blank", "header"));
        expected.put("nullarea", solo("nullarea", "Null Area", "uncategorized"));
        assertThat(found(registry, names)).isEqualTo(expected);
    }

    @Test
    void falsyTitlesGiveTheSlug() {
        String json = "{\"version\":3,\"templateParts\":[{\"name\":\"zero\",\"title\":\"0\"},"
                + "{\"name\":\"space\",\"title\":\" \"},{\"name\":\"falsy\",\"title\":false},"
                + "{\"name\":\"zeronum\",\"title\":0},{\"name\":\"truthy\",\"title\":true},"
                + "{\"name\":\"tnull\",\"title\":null},"
                + "{\"name\":\"fzero\",\"area\":\"footer\",\"title\":0.0},"
                + "{\"name\":\"negzero\",\"area\":\"footer\",\"title\":-0.0},"
                + "{\"name\":\"szerof\",\"area\":\"footer\",\"title\":\"0.0\"},"
                + "{\"name\":\"fhalf\",\"area\":\"footer\",\"title\":0.5}]}";
        List<String> names =
                List.of("zero", "space", "falsy", "zeronum", "truthy", "tnull", "fzero", "negzero", "szerof", "fhalf");
        ThemeRegistry registry = solo(json, names);

        Map<String, Seen> expected = new LinkedHashMap<>();
        expected.put("zero", solo("zero", "zero", "uncategorized"));
        expected.put("space", solo("space", " ", "uncategorized"));
        expected.put("falsy", solo("falsy", "falsy", "uncategorized"));
        expected.put("zeronum", solo("zeronum", "zeronum", "uncategorized"));
        expected.put("truthy", solo("truthy", "1", "uncategorized"));
        expected.put("tnull", solo("tnull", "tnull", "uncategorized"));
        // a float zero of either sign is false too; a text "0.0" and 0.5 are not
        expected.put("fzero", solo("fzero", "fzero", "footer"));
        expected.put("negzero", solo("negzero", "negzero", "footer"));
        expected.put("szerof", solo("szerof", "0.0", "footer"));
        expected.put("fhalf", solo("fhalf", "0.5", "footer"));
        assertThat(found(registry, names)).isEqualTo(expected);
    }

    @Test
    void dotNamedFilesOfADirectoryThemeAreNoParts() {
        install("qwhybrid");
        write("qwhybrid/parts/.hidden.html", para("hidden part"));
        write("qwhybrid/parts/.git/x.html", para("git x"));
        write("qwhybrid/x.html", para("theme root x"));
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site.on(1), root);
        site.option("stylesheet", TextNode.valueOf("qwhybrid")).option("template", TextNode.valueOf("qwhybrid"));
        ThemeTemplatePartFiles files = new ThemeTemplatePartFiles(registry);
        for (String slug : List.of(".hidden", ".git/x", "sub/../../x", "sub/../.hidden")) {
            assertThat(ThemeTemplateParts.file(registry.active(), slug))
                    .as(slug)
                    .isEmpty();
            assertThat(files.find("qwhybrid", slug)).as(slug).isEmpty();
        }
        assertThat(files.find("qwhybrid", "sub/../header")).contains(new FilePart(HYBRID_HEADER, "uncategorized"));
    }

    @Test
    void aChildsPartRemovedAfterStartIsTheParents() throws IOException {
        install("qwhybrid", "qwhybridkid");
        write("qwhybridkid/parts/header.html", para("kid header"));
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site.on(1), root);
        site.option("stylesheet", TextNode.valueOf("qwhybridkid")).option("template", TextNode.valueOf("qwhybrid"));
        assertThat(ThemeTemplateParts.file(registry.active(), "header").map(Seen::of))
                .contains(part("header", "Hybrid Header", "header", para("kid header"), "qwhybridkid"));
        Files.delete(root.resolve("qwhybridkid/parts/header.html"));
        assertThat(ThemeTemplateParts.file(registry.active(), "header").map(Seen::of))
                .contains(part("header", "Hybrid Header", "header", HYBRID_HEADER, "qwhybrid"));
    }

    // ---- helpers

    /** The block theme qwsolo (no parent) with {@code json} as its theme.json and a part file per name, active. */
    private ThemeRegistry solo(String json, List<String> names) {
        write("qwsolo/style.css", "/*\nTheme Name: QW Solo\n*/\n");
        write("qwsolo/templates/index.html", "x\n");
        write("qwsolo/theme.json", json);
        for (String name : names) {
            write("qwsolo/parts/" + name + ".html", para("solo " + name));
        }
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site.on(1), root);
        site.option("stylesheet", TextNode.valueOf("qwsolo")).option("template", TextNode.valueOf("qwsolo"));
        return registry;
    }

    private static Seen solo(String slug, String title, String area) {
        return new Seen(slug, "qwsolo", title, area, para("solo " + slug), "qwsolo");
    }

    private static Seen part(String slug, String title, String area, String content, String from) {
        return new Seen(slug, "qwhybridkid", title, area, content, from);
    }

    /** The paragraph of the recorded part files: one paragraph block holding {@code text}, without a line feed. */
    static String para(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    /** A part file as a test compares it: its values, and the stylesheet of the theme it was read from. */
    record Seen(String slug, String theme, String title, String area, String content, String from) {

        static Seen of(PartFile part) {
            return new Seen(
                    part.slug(),
                    part.theme(),
                    part.title(),
                    part.area(),
                    part.content(),
                    part.from().stylesheet());
        }
    }

    private static Map<String, Seen> found(ThemeRegistry registry, Iterable<String> slugs) {
        Map<String, Seen> out = new LinkedHashMap<>();
        for (String slug : slugs) {
            out.put(
                    slug,
                    ThemeTemplateParts.file(registry.active(), slug)
                            .map(Seen::of)
                            .orElse(null));
        }
        return out;
    }

    private void install(String... themes) {
        for (String theme : themes) {
            copy(JAR_THEMES.resolve(theme), root.resolve(theme));
        }
    }

    private void write(String path, String text) {
        try {
            Path file = root.resolve(path);
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void copy(Path from, Path to) {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path target = to.resolve(from.relativize(file).toString());
                Files.createDirectories(target.getParent());
                Files.copy(file, target);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
