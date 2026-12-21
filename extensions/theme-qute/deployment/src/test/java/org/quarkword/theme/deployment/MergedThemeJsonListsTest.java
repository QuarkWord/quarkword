package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.theme.ThemeJsonLists;
import org.quarkword.theme.ThemeJsonLists.CustomTemplateEntry;
import org.quarkword.theme.ThemeJsonLists.TemplatePartEntry;
import org.quarkword.theme.ThemeRegistry;

/**
 * Each installed theme's {@code theme.json} lists, merged over its parent's once when the registry is made and handed
 * out with the active theme. The themes are the packaged test themes, installed from a directory; expected values are
 * WordPress 7.1.3's for the same files.
 */
class MergedThemeJsonListsTest {

    static final Path JAR_THEMES = Path.of("src/test/resources/jar-themes");

    @TempDir
    Path root;

    @Test
    void theActiveThemeCarriesItsListsMergedOverItsParents() {
        install("qwclassicb", "qwclassicjson", "qwhybrid", "qwhybridkid");
        copy(JAR_THEMES.resolve("qwhybridkid-json/template-parts"), root.resolve("qwhybridkid"));
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site.on(1), root);

        site.option("stylesheet", TextNode.valueOf("qwhybridkid")).option("template", TextNode.valueOf("qwhybrid"));
        ThemeJsonLists kid = registry.active().themeJsonLists();
        assertThat(kid.present()).isTrue();
        assertThat(kid.templateParts())
                .containsExactly(
                        part("header", "Kid Header", "footer"),
                        part("kidpart", "No Area", "header"),
                        part("side", "Side", "sidebar"),
                        part("bogus", "Bogus", "bogus-area"),
                        part("overlay", "Overlay", "navigation-overlay"));
        assertThat(kid.customTemplates())
                .containsExactly(
                        custom("tpl-posts", "For Posts", "post"),
                        custom("tpl-default", "Default Types", "page"),
                        custom("single", "Renamed Single", "page"));

        site.option("stylesheet", TextNode.valueOf("qwhybrid")).option("template", TextNode.valueOf("qwhybrid"));
        assertThat(registry.active().themeJsonLists().templateParts())
                .containsExactly(
                        part("header", "Hybrid Header", "header"),
                        part("noarea", "No Area", ""),
                        part("side", "Side", "sidebar"),
                        part("bogus", "Bogus", "bogus-area"),
                        part("overlay", "Overlay", "navigation-overlay"));

        site.option("stylesheet", TextNode.valueOf("qwclassicjson"))
                .option("template", TextNode.valueOf("qwclassicjson"));
        ThemeJsonLists versionOnly = registry.active().themeJsonLists();
        assertThat(versionOnly.present()).isTrue();
        assertThat(versionOnly.templateParts()).isEmpty();
        assertThat(versionOnly.customTemplates()).isEmpty();

        site.option("stylesheet", TextNode.valueOf("qwclassicb")).option("template", TextNode.valueOf("qwclassicb"));
        assertThat(registry.active().themeJsonLists()).isSameAs(ThemeJsonLists.NONE);

        // the default theme, without a site
        assertThat(ThemeFilesTest.registry(StubSite.none(), root).active().themeJsonLists())
                .isSameAs(ThemeJsonLists.NONE);
    }

    @Test
    void aChildWithoutThemeJsonHasItsParentsLists() {
        install("qwhybrid", "qwhybridkid");
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site.on(1), root);
        site.option("stylesheet", TextNode.valueOf("qwhybridkid")).option("template", TextNode.valueOf("qwhybrid"));
        ThemeJsonLists kid = registry.active().themeJsonLists();
        assertThat(kid.templateParts())
                .containsExactly(
                        part("header", "Hybrid Header", "header"),
                        part("noarea", "No Area", ""),
                        part("side", "Side", "sidebar"),
                        part("bogus", "Bogus", "bogus-area"),
                        part("overlay", "Overlay", "navigation-overlay"));
        assertThat(kid.customTemplates().keySet()).containsExactly("tpl-posts", "tpl-default", "single");
    }

    @Test
    void aChildsCustomTemplatesMergeOverItsParentsByIndex() {
        install("qwhybrid", "qwhybridkid");
        copy(JAR_THEMES.resolve("qwhybridkid-json/custom-templates"), root.resolve("qwhybridkid"));
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site.on(1), root);
        site.option("stylesheet", TextNode.valueOf("qwhybridkid")).option("template", TextNode.valueOf("qwhybrid"));
        assertThat(registry.active().themeJsonLists().customTemplates())
                .containsExactly(
                        custom("kidtpl", "Kid Tpl", "post"),
                        custom("tpl-default", "Default Types", "page"),
                        custom("single", "Renamed Single", "page"));
    }

    private void install(String... themes) {
        for (String theme : themes) {
            copy(JAR_THEMES.resolve(theme), root.resolve(theme));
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

    private static Map.Entry<String, TemplatePartEntry> part(String name, String title, String area) {
        return entry(name, new TemplatePartEntry(name, title, area));
    }

    private static Map.Entry<String, CustomTemplateEntry> custom(String name, String title, String... postTypes) {
        return entry(name, new CustomTemplateEntry(name, title, List.of(postTypes)));
    }
}
