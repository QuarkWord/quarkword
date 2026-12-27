package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.testing.wprenderparity.RenderCase;

/**
 * Block renders compared with WordPress 7.1.3 on the {@code singular} fixtures: a site in {@code Europe/Paris} with
 * dated permalinks, posts around one main post, a custom post type with a hierarchical taxonomy of its own, and a
 * page tree, built for the post blocks. It is {@link RenderParityDbTest}'s comparison (the same aspects, the same
 * known differences file, the same family filter, see {@link RenderParityRun}) over the case files of
 * {@code render-cases-singular/}, in an application run of its own: its profile gives the run its own database, as this
 * side builds one fixture set per database. Every case id starts with {@value #CASE_PREFIX}, so no entry of the known
 * differences can match the cases of both runs. Outputs of both sides go to {@code target/render-parity-singular/}.
 */
@QuarkusTest
@SiteScopedNativeSql
@TestProfile(SingularRenderParityDbTest.Profile.class)
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class SingularRenderParityDbTest {

    /**
     * The green count less 1: the cases times the 10 aspects, for {@code f3-probe.json} (5), {@code f3-title.json}
     * (15), {@code f3-content.json} (16, less its 15 known style differences), {@code f3-excerpt.json} (24, less its
     * 4), {@code f3-date.json} (25), {@code f3-avatar.json} (19, less its 1), {@code f3-author.json} (18, less its 3),
     * {@code f3-featured.json} (21, less its 5), {@code f3-terms.json} (14, less its 1), {@code f3-navigation.json}
     * (30, less its 1), {@code f3-time-to-read.json} (32, less its 2), {@code f3-breadcrumbs.json} (56, less its 3) and
     * {@code f3-page.json} (2, less its 1). Each family's file raises it by its own cases times the aspects, less its
     * known differences.
     */
    static final int MIN_COMPARISONS = 2733;

    /** The start of every case id of the run. */
    static final String CASE_PREFIX = "singular-";

    /** The application's one site (multisite is off): the main site the persistence migrations make. */
    static final long MAIN_SITE = 1;

    static final Path CASES = RenderParityRun.CASE_FOLDERS.get(1);

    static final Path OUT = Path.of("target", "render-parity-singular");

    /** The run: the singular fixtures on the harness's classic theme. */
    static final RenderParityRun RUN =
            new RenderParityRun(CASES, "singular", RenderParityRun.THEME, MIN_COMPARISONS, OUT, List::of);

    /** A database of the run's own: a Dev Services database is started for each distinct configuration. */
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.datasource.\"quarkword\".devservices.db-name", "singular");
        }
    }

    @TestHTTPResource("/")
    URL root;

    @Inject
    QuarkWordRenderSide quarkword;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void rendersMatchWordPress() throws Exception {
        assertThat(caseIds()).as("case ids of %s", CASES).allMatch(id -> id.startsWith(CASE_PREFIX));
        assertThat(posts())
                .as("posts of the run's database before the fixtures are built, its seeded global styles aside")
                .isZero();
        RUN.run(root, quarkword);
    }

    /** Every case id of the run's case files. */
    static List<String> caseIds() throws Exception {
        return RUN.caseFiles(Optional.empty()).stream()
                .flatMap(f -> f.cases().stream())
                .map(RenderCase::id)
                .toList();
    }

    /**
     * The posts of the application's one site, the main site, other than its user global styles post, which the global
     * styles module seeds for the active theme when the application starts.
     */
    private long posts() throws Exception {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement count = connection.prepareStatement(
                        "select count(*) from qw_post where site_id = ? and type <> 'wp_global_styles'")) {
            count.setLong(1, MAIN_SITE);
            try (ResultSet rows = count.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }
}
