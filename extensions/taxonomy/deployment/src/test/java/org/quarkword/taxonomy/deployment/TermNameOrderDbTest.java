package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.taxonomy.TermQuery;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Name order ignores case on both databases, as WordPress's MySQL collation does, in term queries and in a post's
 * terms; an accented first letter is where the accent difference of the README puts it. The expected orders are
 * WordPress 7.1.3's on MariaDB ({@code utf8mb4_unicode_520_ci}), with the names inserted in the order given here.
 */
class TermNameOrderDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.with(TermNameOrderDbTest.class);

    /** The README row for names whose accents WordPress's collation ignores. */
    static final String ACCENT_DIFFERENCE = "D3";

    static final String ECLAIR = "Éclair";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Terms terms;

    private SiteId site;

    @BeforeEach
    void newSite() {
        site = TestData.site(dataSource);
    }

    private TermId tag(String name, String slug) {
        TermId id = TestData.term(dataSource, site, "post_tag", name, slug, null);
        Jdbc.update(dataSource, "update qw_term set count = 1 where id = ?", id.value());
        return id;
    }

    private List<String> names(TermQuery.Builder query) throws Exception {
        return Identities.onSite(site, Identities.system(), () -> terms.query(query.build())).stream()
                .map(TermSnapshot::name)
                .toList();
    }

    private List<String> postTerms(PostId post) throws Exception {
        return Identities.onSite(site, Identities.system(), () -> terms.postTerms(post, "post_tag")).stream()
                .map(TermSnapshot::name)
                .toList();
    }

    @Test
    void namesOrderIgnoringCase() throws Exception {
        tag("beta", "beta");
        tag("Alpha", "alpha");
        tag("alpha x", "alpha-x");
        tag("Zeta", "zeta");
        assertThat(names(TermQuery.builder().taxonomies("post_tag")))
                .containsExactly("Alpha", "alpha x", "beta", "Zeta");
        assertThat(names(TermQuery.builder().taxonomies("post_tag").order("DESC")))
                .containsExactly("Zeta", "beta", "alpha x", "Alpha");
    }

    @Test
    void aPostsTermsOrderByNameIgnoringCase() throws Exception {
        PostId post = TestData.post(dataSource, site, "post", "publish", "p", "P");
        for (TermId term : List.of(
                tag("beta", "beta"),
                tag("Alpha", "alpha"),
                tag("alpha x", "alpha-x"),
                tag("Zeta", "zeta"),
                tag(ECLAIR, "eclair"))) {
            TestData.assign(dataSource, site, post, term);
        }
        // WordPress: Alpha, alpha x, beta, Éclair, Zeta (its collation ignores the accent)
        assertThat(postTerms(post)).containsExactly("Alpha", "alpha x", "beta", "Zeta", ECLAIR);
        assertThat(names(TermQuery.builder().taxonomies("post_tag")))
                .containsExactly("Alpha", "alpha x", "beta", "Zeta", ECLAIR);
        assertThat(accentDifference()).contains("do not ignore accents");
    }

    /** The README row that names the accent difference. */
    private static String accentDifference() throws IOException {
        return Files.readAllLines(Path.of("..", "README.md")).stream()
                .filter(line -> line.startsWith("| " + ACCENT_DIFFERENCE + " |"))
                .findFirst()
                .orElseThrow();
    }
}
