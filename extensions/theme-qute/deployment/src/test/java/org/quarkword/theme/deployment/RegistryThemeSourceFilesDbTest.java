package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.globalstyles.runtime.UserPostSeed;
import org.quarkword.lib.wpthemejson.VariationFile;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.RegistryThemeSourceFiles;

/**
 * The installed themes as the global styles resolver reads them through the theme module, on both databases: each
 * theme's files, its parent's and the block styles both declare; the active theme, which is always an installed theme;
 * and the user global styles post every site gets for it, once, under the one {@code wp_theme} term of its name.
 */
class RegistryThemeSourceFilesDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SITE_URL = "http://example.org";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    RegistryThemeSourceFilesDbTest::themes, RegistryThemeSourceFilesDbTest.class, Jdbc.class)
            .overrideConfigKey("quarkword.theme.default", "qwsrc");

    /** A block theme and its child with style files and block styles; a classic theme and its child with theme.json. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwsrc", "qwsrckid", "qwsrcown", "qwclassicb")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile)
                        .forEach(
                                file -> jar.addAsResource(file.toFile(), THEMES + theme + "/" + root.relativize(file)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Inject
    ThemeSourceFiles sources;

    @Inject
    ThemeRegistry registry;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Terms terms;

    @Inject
    UserPostSeed seed;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static String text(String path) {
        try {
            return Files.readString(Path.of(JAR_THEMES + path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static VariationFile variation(String theme, String path) {
        return new VariationFile(path, text(theme + "/styles/" + path));
    }

    @Test
    void theResolverReadsTheInstalledThemes() {
        assertThat(Arc.container().instance(ThemeSourceFiles.class).getBean().getBeanClass())
                .isEqualTo(RegistryThemeSourceFiles.class);
        assertThat(sources.installed())
                .containsExactly(
                        entry("qwclassicb", Optional.empty()),
                        entry("qwsrc", Optional.empty()),
                        entry("qwsrckid", Optional.of("qwsrc-old")),
                        entry("qwsrcown", Optional.empty()));
        assertThat(sources.read("qwsrc-old")).isEmpty();
        assertThat(sources.read("QWSRC")).isEmpty();
        assertThat(sources.read("")).isEmpty();
    }

    @Test
    void aChildReadsItsParentsThemeJsonAndBothStyleFolders() {
        ThemeSourceSet kid = sources.read("qwsrckid").orElseThrow();
        assertThat(kid.stylesheet()).isEqualTo("qwsrckid");
        assertThat(kid.template()).isEqualTo("qwsrc");
        assertThat(kid.blockTheme()).isTrue();
        assertThat(kid.hasThemeJson()).isTrue();
        assertThat(kid.compatibleWith()).contains("qwsrc-old");
        assertThat(kid.supports())
                .isSameAs(registry.find("qwsrckid").orElseThrow().supports());
        assertThat(kid.supports().has("align-wide")).isTrue();
        assertThat(kid.themeJson()).contains(text("qwsrc/theme.json"));
        assertThat(kid.themeJsonFromParent()).isTrue();
        assertThat(kid.parentThemeJson()).isEmpty();
        assertThat(kid.styles()).containsExactly(variation("qwsrckid", "dusk.json"), variation("qwsrckid", "kid.json"));
        assertThat(kid.parentStyles())
                .containsExactly(variation("qwsrc", "blocks/note.JSON"), variation("qwsrc", "dusk.json"));
        // the child's declaration first, then the parent's; a name declared again keeps its first place
        assertThat(kid.declaredBlockStyles())
                .containsExactly(
                        entry("core/list", List.of("kid-a", "shared", "par-b")), entry("core/quote", List.of("par-q")));
    }

    @Test
    void aThemeReadsItsOwnFiles() {
        ThemeSourceSet parent = sources.read("qwsrc").orElseThrow();
        assertThat(parent.template()).isEqualTo("qwsrc");
        assertThat(parent.compatibleWith()).isEmpty();
        assertThat(parent.themeJson()).contains(text("qwsrc/theme.json"));
        assertThat(parent.themeJsonFromParent()).isFalse();
        assertThat(parent.parentThemeJson()).isEmpty();
        assertThat(parent.styles())
                .containsExactly(variation("qwsrc", "blocks/note.JSON"), variation("qwsrc", "dusk.json"));
        assertThat(parent.parentStyles()).isEmpty();
        assertThat(parent.declaredBlockStyles())
                .containsExactly(entry("core/list", List.of("shared", "par-b")), entry("core/quote", List.of("par-q")));

        // a child's own theme.json over a parent without one
        ThemeSourceSet own = sources.read("qwsrcown").orElseThrow();
        assertThat(own.template()).isEqualTo("qwclassicb");
        assertThat(own.blockTheme()).isFalse();
        assertThat(own.hasThemeJson()).isTrue();
        assertThat(own.themeJson()).contains(text("qwsrcown/theme.json"));
        assertThat(own.themeJsonFromParent()).isFalse();
        assertThat(own.parentThemeJson()).isEmpty();
        assertThat(own.styles()).isEmpty();
        assertThat(own.parentStyles()).isEmpty();
        assertThat(own.declaredBlockStyles()).isEmpty();

        ThemeSourceSet classic = sources.read("qwclassicb").orElseThrow();
        assertThat(classic.hasThemeJson()).isFalse();
        assertThat(classic.themeJson()).isEmpty();
        assertThat(classic.themeJsonFromParent()).isFalse();
    }

    @Test
    void themeFileUrisAreTheThemesOrItsParents() {
        assertThat(sources.themeFileUri("qwsrckid", SITE_URL, "styles/kid.json"))
                .isEqualTo("http://example.org/wp-content/themes/qwsrckid/styles/kid.json");
        assertThat(sources.themeFileUri("qwsrckid", SITE_URL, "/theme.json"))
                .isEqualTo("http://example.org/wp-content/themes/qwsrc/theme.json");
        assertThat(sources.themeFileUri("qwsrc", SITE_URL, "assets/missing.png"))
                .isEqualTo("http://example.org/wp-content/themes/qwsrc/assets/missing.png");
        assertThat(sources.themeFileUri("qwsrc-old", SITE_URL, "a b.png"))
                .isEqualTo("http://example.org/wp-content/themes/qwsrc-old/a b.png");
    }

    @Test
    void theActiveThemeIsAlwaysInstalled() throws Exception {
        // without a site: the default theme
        assertThat(sources.activeStylesheet()).isEqualTo("qwsrc");
        SiteId site = newSite();
        List<JsonNode> stored = List.of(
                TextNode.valueOf("qwsrc-old"),
                TextNode.valueOf("QWSRCKID"),
                TextNode.valueOf(" qwsrckid"),
                TextNode.valueOf(""),
                IntNode.valueOf(5),
                JsonNodeFactory.instance.objectNode().put("qwsrckid", "qwsrckid"),
                JsonNodeFactory.instance.arrayNode().add("qwsrckid"));
        for (JsonNode value : stored) {
            scope.run(site, () -> options.set(site, "stylesheet", value, true));
            assertThat(activeOn(site)).as(value.toString()).isEqualTo("qwsrc");
        }
        scope.run(site, () -> options.delete(site, "stylesheet"));
        assertThat(activeOn(site)).isEqualTo("qwsrc");
        scope.run(site, () -> options.set(site, "stylesheet", TextNode.valueOf("qwsrckid"), true));
        assertThat(activeOn(site)).isEqualTo("qwsrckid");
    }

    @Test
    void everySiteGetsOneSeededPostUnderTheThemesOneTerm() throws Exception {
        // the start-up seeding gave every site its active theme's post; seeding again (another start) adds nothing
        List<SiteId> all = allSites();
        Map<SiteId, String> active = new LinkedHashMap<>();
        for (SiteId site : all) {
            active.put(site, activeOn(site));
        }
        seed.seedSites(all);
        for (SiteId site : all) {
            String stylesheet = active.get(site);
            assertThat(seededPosts(site, stylesheet))
                    .as("site %d", site.value())
                    .hasSize(1);
            assertThat(themeTerms(site, stylesheet)).as("site %d", site.value()).hasSize(1);
        }

        // a site whose wp_theme term for a theme already exists (a saved template part made it): switching to the
        // theme seeds its post under that term, never a second term of the name
        SiteId site = newSite();
        TermSnapshot made = scope.call(
                site,
                () -> system.call(() -> terms.create(
                        "wp_theme",
                        TermChanges.builder().name("qwsrckid").slug("qwsrckid").build())));
        scope.run(site, () -> options.set(site, "stylesheet", TextNode.valueOf("qwsrckid"), true));
        List<Long> posts = eventually(() -> seededPosts(site, "qwsrckid"), found -> found.size() == 1);
        assertThat(posts).hasSize(1);
        assertThat(themeTerms(site, "qwsrckid")).containsExactly(made.id().value());
        assertThat(termOf(posts.get(0))).isEqualTo(made.id().value());

        // switching back and seeding again leave one post per theme
        scope.run(site, () -> options.set(site, "stylesheet", TextNode.valueOf("qwsrc"), true));
        seed.seedSites(List.of(site));
        assertThat(seededPosts(site, "qwsrc")).hasSize(1);
        assertThat(seededPosts(site, "qwsrckid")).isEqualTo(posts);
        assertThat(themeTerms(site, "qwsrc")).hasSize(1);
        assertThat(themeTerms(site, "qwsrckid")).containsExactly(made.id().value());
    }

    private String activeOn(SiteId site) throws Exception {
        String stylesheet = scope.call(site, () -> sources.activeStylesheet());
        assertThat(sources.installed()).containsKey(stylesheet);
        return stylesheet;
    }

    private SiteId newSite() throws Exception {
        String domain = "sources-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        return system.call(
                () -> sites.create(NewSite.of(domain, "/", "Sources")).id());
    }

    private List<SiteId> allSites() {
        List<SiteId> all = new ArrayList<>();
        for (List<Object> row : Jdbc.rows(dataSource, "select id from qw_site order by id")) {
            all.add(SiteId.of(((Number) row.get(0)).longValue()));
        }
        return all;
    }

    /** The site's published global styles posts whose wp_theme term is named exactly {@code stylesheet}, by id. */
    private List<Long> seededPosts(SiteId site, String stylesheet) {
        List<Long> ids = new ArrayList<>();
        for (List<Object> row : Jdbc.rows(
                dataSource,
                "select p.id, t.name from qw_post p, qw_term_assignment a, qw_term t where p.site_id = ?"
                        + " and a.post_id = p.id and t.id = a.term_id and t.taxonomy = 'wp_theme'"
                        + " and p.type = 'wp_global_styles' and p.status = 'publish' order by p.id",
                site.value())) {
            if (stylesheet.equals(row.get(1))) {
                ids.add(((Number) row.get(0)).longValue());
            }
        }
        return ids;
    }

    /** The ids of the site's wp_theme terms named exactly {@code stylesheet}. */
    private List<Long> themeTerms(SiteId site, String stylesheet) {
        List<Long> ids = new ArrayList<>();
        for (List<Object> row : Jdbc.rows(
                dataSource,
                "select id, name from qw_term where site_id = ? and taxonomy = 'wp_theme' order by id",
                site.value())) {
            if (stylesheet.equals(row.get(1))) {
                ids.add(((Number) row.get(0)).longValue());
            }
        }
        return ids;
    }

    private long termOf(long post) {
        List<List<Object>> rows = Jdbc.rows(
                dataSource,
                "select t.id from qw_term t, qw_term_assignment a where a.post_id = ? and t.id = a.term_id"
                        + " and t.taxonomy = 'wp_theme'",
                post);
        assertThat(rows).hasSize(1);
        return ((Number) rows.get(0).get(0)).longValue();
    }

    /** Polls {@code read} until {@code done} holds (the seeding runs on its own thread after the commit). */
    private static <T> T eventually(Supplier<T> read, Predicate<T> done) throws InterruptedException {
        long end = System.nanoTime() + 20_000_000_000L;
        T value = read.get();
        while (!done.test(value) && System.nanoTime() < end) {
            Thread.sleep(50);
            value = read.get();
        }
        return value;
    }
}
