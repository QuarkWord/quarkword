package org.quarkword.it.coreblocks;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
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
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class RenderParityDbTest {

    /** The aspects compared for every case. */
    static final List<String> ASPECTS = RenderParityRun.ASPECTS;

    /**
     * The green count less 1. The full run was green with 1,154 comparisons before the query families: every aspect of
     * every case, less the comparisons the known differences cover (they do not count), that is the 27 cases of
     * {@code f1-groundwork.json}, the 4 of {@code f2-text.json}, the 10 of {@code f2-media.json}, the 7 of
     * {@code f2-image.json}, the 7 of
     * {@code f2-gallery.json}, the 12 of {@code f2-cover.json}, the 13 of {@code f2-media-text.json}, the 11 of
     * {@code f2-footnotes.json}, the 11 of {@code f2-playlist.json} and the 19 of {@code f2-mixed.json} times the 10
     * aspects, less 56 covered. Each family's file raises it by its own cases times the aspects, less those covered:
     * the 65 cases of {@code f4-post-template.json} add 648 (2 covered), the 45 of
     * {@code f4-query.json} 450, the 84 of {@code f4-pagination.json} 840, the 86 of {@code f4-numbers.json} 858
     * (2 covered), the 110 of {@code f4-no-results-total.json} 1,097 (3 covered), the 168 of
     * {@code f4-query-title.json} 1,669 (11 covered), the 61 of {@code f4-terms.json} 607 (3 covered), the 41 of
     * {@code f4-latest-posts.json} 398 (12 covered), the 77 of {@code f4-archives.json} 769 (1 covered), the 38 of
     * {@code f4-categories.json} 378 (2 covered), the 20 of {@code f4-tag-cloud.json} 199 (1 covered), the 125 of
     * {@code f4-calendar.json} 1,246 (4 covered), the 4 of {@code f4-page.json} 40, the 24 of
     * {@code f5-site-text.json} 238 (2 covered), the 15 of {@code f5-site-logo.json} 149 (1 covered), the 6 of
     * {@code f5-loginout.json} 58 (2 covered), the 12 of {@code f5-patterns.json} 117 (3 covered), the 9 of
     * {@code f5-template-part.json} 82 (8 covered), the 9 of {@code f5-navigation-link.json} 90, the 19 of
     * {@code f5-submenu.json} 189 (1 covered), the 15 of {@code f5-page-list.json} 150, the 71 of
     * {@code f5-navigation.json} 687 (23 covered), the 13 of {@code f5-search.json} 130, the 8 of
     * {@code f5-social-link.json} 80, the 12 of {@code f5-playlist.json} 119 (1 covered), and the 31 of
     * {@code f5-comments.json} 306 (4 covered).
     */
    static final int MIN_COMPARISONS = 12955;

    static final Path CASES = RenderParityRun.CASE_FOLDERS.get(0);

    static final Path KNOWN = RenderParityRun.KNOWN;

    static final Path OUT = Path.of("target", "render-parity");

    /** The run: the base fixtures on the harness's classic theme. */
    static final RenderParityRun RUN = new RenderParityRun(CASES, "base", MIN_COMPARISONS, OUT);

    @TestHTTPResource("/")
    URL root;

    @Inject
    QuarkWordRenderSide quarkword;

    @Test
    void rendersMatchWordPress() throws Exception {
        RUN.run(root, quarkword);
    }
}
