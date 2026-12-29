package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.testing.wprenderparity.RenderCase;
import org.quarkword.testing.wprenderparity.WordPressRenderSite;

/**
 * Whole pages of a classic theme compared with WordPress 7.1.3, head and footer included, on the {@code base}
 * fixtures. WordPress's side runs the harness's classic theme {@value WordPressRenderSite#CLASSIC_HEAD_THEME}, whose
 * {@code index.php} prints the document around {@code wp_head()}, one fixed block markup and {@code wp_footer()};
 * this application runs its own copy of that theme, the same {@code theme.json}, style partial and font file with a
 * Qute classic shell printing the same document around the same markup. A classic page prints its styles where
 * WordPress prints them on a classic theme: the blocks' stylesheets hoisted into the head (no block library extra
 * element: this theme declares no block styles), the {@code global-styles} element written with the queue as it
 * stands when the footer starts, the font faces, and the variation instances' styles ({@code is-style-qwch-note}
 * from the theme's partial, core's {@code outline}) and the blocks' custom CSS at the end of the head; each is
 * compared byte for byte as part of the head aspect. It is {@link RenderParityDbTest}'s comparison (see
 * {@link RenderParityRun}) over the case files of {@code render-cases-classic/}, in an application run of its own: its
 * profile gives the run its own database, makes the classic theme the site's theme and prints every file style as a
 * link (the style budget 0, as WordPress's side of a page case). Every case id starts with {@value #CASE_PREFIX}.
 * Outputs of both sides go to {@code target/render-parity-classic/}.
 */
@QuarkusTest
@SiteScopedNativeSql
@TestProfile(ClassicPageParityDbTest.Profile.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ClassicPageParityDbTest {

    /**
     * The green count less 1. The full run was green with 12 comparisons: the 3 page cases of {@code classic-head.json}
     * times the 4 page aspects. A new page case raises it by 4, less the comparisons its known differences cover.
     */
    static final int MIN_COMPARISONS = 11;

    /** The start of every case id of the run. */
    static final String CASE_PREFIX = "classic-";

    static final String THEME = WordPressRenderSite.CLASSIC_HEAD_THEME;

    static final Path CASES = RenderParityRun.CLASSIC_FOLDER;

    static final Path OUT = Path.of("target", "render-parity-classic");

    /** The run: the base fixtures on the classic theme that prints its head and footer. */
    static final RenderParityRun RUN = new RenderParityRun(CASES, "base", THEME, MIN_COMPARISONS, OUT, List::of);

    /** A database of the run's own, the classic theme and the style budget 0. */
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.datasource.\"quarkword\".devservices.db-name",
                    "classicpages",
                    "quarkword.theme.default",
                    THEME,
                    "quarkword.theme.inline-styles-limit",
                    "0");
        }
    }

    @TestHTTPResource("/")
    URL root;

    @Inject
    QuarkWordRenderSide quarkword;

    @Test
    @Order(1)
    void classicThemePagesRenderAsWordPress() throws Exception {
        List<String> ids =
                RenderParityRun.allCases(CASES).stream().map(RenderCase::id).toList();
        assertThat(ids).as("case ids of %s", CASES).isNotEmpty().allMatch(id -> id.startsWith(CASE_PREFIX));
        RUN.run(root, quarkword);
    }

    /**
     * The settings, styles and theme.json flag resolved for the classic theme are what WordPress resolved for it in the
     * run's warm-up request.
     */
    @Test
    @Order(2)
    void resolverMatchesWordPressSettings() throws Exception {
        quarkword.compareSettings(RUN.wordpressSettings());
    }
}
