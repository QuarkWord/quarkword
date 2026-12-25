package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternRegistry;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.testing.wprenderparity.RenderCase;

/**
 * Block renders and whole pages compared with WordPress 7.1.3 running its default theme, on the {@code pages} fixtures:
 * a site in {@code UTC} with dated permalinks, eleven filler posts, posts of the link and quote formats, a post with a
 * featured image, terms and an author, a protected post, a post whose title, author and category hold markup, a page
 * tree, a page with a custom template and a navigation menu. It is {@link RenderParityDbTest}'s comparison (see
 * {@link RenderParityRun}) over the case files of {@code render-cases-pages/} plus one generated case per pattern file
 * of the converted default theme ({@link DefaultThemePatternCases}), in an application run of its own: its profile
 * gives the run its own database, makes the default theme the site's theme, prints every file style as a link (the
 * style budget 0, as WordPress's side of a page case) and selects {@link RecordedGlobalSettings}, so the blocks read
 * the settings WordPress resolved from the theme's {@code theme.json} (QuarkWord does not resolve them yet). Every case
 * id starts with {@value #CASE_PREFIX}. Outputs of both sides go to {@code target/render-parity-pages/}.
 */
@QuarkusTest
@SiteScopedNativeSql
@TestProfile(PageParityDbTest.Profile.class)
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class PageParityDbTest {

    /**
     * The green count less 1. The full run was green with 1070 comparisons: the cases times the aspects of their mode
     * (10 for a case that renders markup, 4 for a page case), less the comparisons the known differences cover, for
     * {@code g5-bindings.json} (3 cases, 30), {@code g5-pages.json} (24 page cases, 94: 2 covered),
     * {@code g5-parts.json} (2, 18: 2 covered), {@code g5-patterns-probe.json} (1, 10) and the generated cases, one per
     * pattern file of the default theme (98, 918: 62 covered).
     */
    static final int MIN_COMPARISONS = 1069;

    /** The start of every case id of the run. */
    static final String CASE_PREFIX = "pages-";

    static final String THEME = DefaultThemePatternCases.THEME;

    static final Path CASES = RenderParityRun.PAGES_FOLDER;

    static final Path OUT = Path.of("target", "render-parity-pages");

    /** The run: the pages fixtures on the default theme, with the theme's pattern cases. */
    static final RenderParityRun RUN =
            new RenderParityRun(CASES, "pages", THEME, MIN_COMPARISONS, OUT, DefaultThemePatternCases::cases);

    /** A database of the run's own, the default theme, the style budget 0 and WordPress's recorded settings. */
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.datasource.\"quarkword\".devservices.db-name",
                    "pages",
                    "quarkword.theme.default",
                    THEME,
                    "quarkword.theme.inline-styles-limit",
                    "0",
                    "quarkus.arc.selected-alternatives",
                    RecordedGlobalSettings.class.getName(),
                    ItParityPatterns.FIXTURES_KEY,
                    "pages");
        }
    }

    @TestHTTPResource("/")
    URL root;

    @Inject
    QuarkWordRenderSide quarkword;

    @Inject
    BlockPatternRegistry patterns;

    @Inject
    SiteScope siteScope;

    @Test
    void defaultThemeRendersAsWordPress() throws Exception {
        List<String> ids =
                RenderParityRun.allCases(CASES).stream().map(RenderCase::id).toList();
        assertThat(ids).as("case ids of %s", CASES).allMatch(id -> id.startsWith(CASE_PREFIX));
        RUN.run(root, quarkword);
    }

    /** WordPress's recorded settings stand in for the theme's resolved settings in this run only. */
    @Test
    void theSettingsStandInServesThisRunOnly() {
        assertThat(Arc.container().instance(GlobalSettings.class).getBean().getBeanClass())
                .isEqualTo(RecordedGlobalSettings.class);
    }

    /**
     * Before the run, the site lists what WordPress's site of the run lists: the 11 core patterns, then the default
     * theme's 98, and no pattern of another fixture set.
     */
    @Test
    void theRunRegistersOnlyItsFixturesPatterns() throws Exception {
        List<String> names = siteScope.call(
                SiteId.of(1),
                () -> patterns.all().stream().map(BlockPattern::name).toList());
        assertThat(names).hasSize(109);
        assertThat(names.subList(0, 11)).allMatch(name -> name.startsWith("core/"));
        assertThat(names.subList(11, 109)).allMatch(name -> name.startsWith(THEME + "/"));
        assertThat(names.subList(11, 16))
                .containsExactly(
                        "twentytwentyfive/banner-about-book",
                        "twentytwentyfive/banner-cover-big-heading",
                        "twentytwentyfive/banner-intro-image",
                        "twentytwentyfive/banner-intro",
                        "twentytwentyfive/banner-poster");
        assertThat(names).doesNotHaveDuplicates();
    }
}
