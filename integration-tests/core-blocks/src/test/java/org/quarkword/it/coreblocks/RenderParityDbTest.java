package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.globalstyles.runtime.ResolvedGlobalSettings;
import org.quarkword.testing.wprenderparity.RenderNormalizer;
import org.quarkword.testing.wprenderparity.WordPressRenderSite;

/**
 * Block renders compared with WordPress 7.1.3 on a real database, on the {@code base} fixtures. Every case file of
 * {@code render-cases/} (one per family of cases; new families add a file) names its fixtures and theme; WordPress's
 * side ({@link WordPressRenderSite}, the php CLI over its own MySQL container) and this application
 * ({@link QuarkWordRenderSide}, on the test database) each build the fixtures' site through their own APIs and render
 * every case as one fresh front-end request. Each side's output is normalised by its own
 * {@link RenderNormalizer.Session} (the html first, then the interactivity state and config), and these aspects are
 * compared: the html, the queued style handles, the queued script handles, the queued script modules, the
 * interactivity state, the interactivity config, the {@code block-supports} styles the render stored, the footer markup
 * it added, the main query ({@code found_posts max_num_pages paged}) and the mailto counts (links, and {@code @} signs
 * written as references in their hrefs). The interactivity state and config are compared without the namespaces whose
 * store is empty, which WordPress never prints. A notice WordPress raised in a case (a PHP warning or a
 * {@code _doing_it_wrong}) fails the run. The run itself is {@link RenderParityRun}; the {@code singular} fixtures have
 * a run of their own, {@link SingularRenderParityDbTest}.
 *
 * <p>Deliberate differences are listed in {@code render-parity-known-differences.txt}
 * ({@code <case-glob> <aspect> <label> <reason>}, the labels being rows of the core-blocks README's "Differences from
 * WordPress"); this run asserts the entries whose case-glob matches one of its cases. An entry that covers a comparison
 * where both sides agree fails the run, and so does an entry that covers nothing, any other difference, and fewer
 * comparisons than {@link #MIN_COMPARISONS}. {@code -Drender.parity.families=<glob>[,...]} runs only the case files
 * whose name (with or without {@code .json}) matches one of the globs: it asserts only the entries whose case-glob
 * matches a case it runs, and skips the minimum. The QuarkWord side makes image sizes exactly when the WordPress side
 * can (php with GD); {@code -Dwp.media.require-editor=true} makes a php without GD fail the run, as CI runs it. Runs
 * with {@code -Pwp-parity} only, and then fails without a container runtime or php instead of skipping. Outputs of
 * both sides go to {@code target/render-parity/}.
 */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class RenderParityDbTest {

    /** The aspects compared for every case. */
    static final List<String> ASPECTS = RenderParityRun.ASPECTS;

    /**
     * The green count less 1. The full run was green with 13,714 comparisons: every aspect of every case, less the
     * comparisons the known differences cover (they do not count). By case file, its cases times the 10 aspects less
     * those covered: {@code f1-groundwork.json} 27 cases, 269 (1 covered); {@code f2-cover.json} 12, 118 (2);
     * {@code f2-footnotes.json} 11, 108 (2); {@code f2-gallery.json} 7, 69 (1); {@code f2-image.json} 7, 68 (2);
     * {@code f2-media-text.json} 13, 128 (2); {@code f2-media.json} 10, 98 (2); {@code f2-mixed.json} 19, 163 (27);
     * {@code f2-playlist.json} 11, 95 (15); {@code f2-text.json} 4, 38 (2); {@code f4-archives.json} 77, 769 (1);
     * {@code f4-calendar.json} 125, 1,246 (4); {@code f4-categories.json} 38, 378 (2); {@code f4-latest-posts.json}
     * 41, 398 (12); {@code f4-no-results-total.json} 110, 1,097 (3); {@code f4-numbers.json} 86, 858 (2);
     * {@code f4-page.json} 4, 40; {@code f4-pagination.json} 84, 840; {@code f4-post-template.json} 65, 648 (2);
     * {@code f4-query-title.json} 168, 1,669 (11); {@code f4-query.json} 45, 450; {@code f4-tag-cloud.json} 20, 199
     * (1); {@code f4-terms.json} 61, 607 (3); {@code f5-comments.json} 31, 306 (4); {@code f5-loginout.json} 6, 58
     * (2); {@code f5-navigation-link.json} 9, 90; {@code f5-navigation.json} 92, 895 (25); {@code f5-page-list.json}
     * 15, 150; {@code f5-page.json} 3, 28 (2); {@code f5-patterns.json} 12, 117 (3); {@code f5-playlist.json} 12, 119
     * (1); {@code f5-search.json} 13, 130; {@code f5-site-logo.json} 15, 149 (1); {@code f5-site-text.json} 24, 238
     * (2); {@code f5-social-link.json} 8, 80; {@code f5-submenu.json} 19, 189 (1); {@code f5-template-part.json} 9, 82
     * (8); {@code f6-bindings.json} 73, 730; and {@code g5-page-classic.json}, 2 page cases times the 4 page aspects,
     * 8. A new case file raises it by its own cases times the aspects of their mode, less those covered.
     */
    static final int MIN_COMPARISONS = 13721;

    static final Path CASES = RenderParityRun.CASE_FOLDERS.get(0);

    static final Path KNOWN = RenderParityRun.KNOWN;

    static final Path OUT = Path.of("target", "render-parity");

    /** The run: the base fixtures on the harness's classic theme. */
    static final RenderParityRun RUN =
            new RenderParityRun(CASES, "base", RenderParityRun.THEME, MIN_COMPARISONS, OUT, List::of);

    @TestHTTPResource("/")
    URL root;

    @Inject
    QuarkWordRenderSide quarkword;

    @Test
    @Order(1)
    void rendersMatchWordPress() throws Exception {
        RUN.run(root, quarkword);
    }

    /** Every run's blocks read the settings the global styles module resolves for the site's theme. */
    @Test
    @Order(2)
    void theResolverServesEveryRun() {
        assertThat(Arc.container().instance(GlobalSettings.class).getBean().getBeanClass())
                .isEqualTo(ResolvedGlobalSettings.class);
    }

    /**
     * The settings, styles and theme.json flag resolved for the harness's classic theme are what WordPress resolved for
     * it in the run's warm-up request ({@code wp_get_global_settings()}, {@code wp_get_global_styles()},
     * {@code wp_theme_has_theme_json()}).
     */
    @Test
    @Order(3)
    void resolverMatchesWordPressSettings() throws Exception {
        quarkword.compareSettings(RUN.wordpressSettings());
    }
}
