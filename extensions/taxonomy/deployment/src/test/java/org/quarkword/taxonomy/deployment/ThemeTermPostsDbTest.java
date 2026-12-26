package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.taxonomy.ThemeTermPosts;

/**
 * The newest published post of a type whose theme term names a stylesheet exactly, on the current site, whoever asks:
 * drafts, other types, other sites and names that differ by case, accent or a space never count, and odd names find
 * nothing without failing.
 */
class ThemeTermPostsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(ThemeTermPostsDbTest.class);

    private static final String STYLES = "wp_global_styles";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    ThemeTermPosts themePosts;

    @Test
    void newestPublishedOnly() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId block = TestData.term(dataSource, site, "wp_theme", "qwa-block", "qwa-block", null);
        PostId january = post(site, STYLES, "publish", "2026-01-01T10:00:00Z", block);
        PostId march = post(site, STYLES, "publish", "2026-03-01T10:00:00Z", block);
        post(site, STYLES, "publish", "2026-02-01T10:00:00Z", block);
        // newer, but a draft, a private post and another type
        post(site, STYLES, "draft", "2026-06-01T10:00:00Z", block);
        post(site, STYLES, "private", "2026-06-01T10:00:00Z", block);
        post(site, "wp_template", "publish", "2026-06-01T10:00:00Z", block);
        assertThat(newest(site, Identities.system(), STYLES, "qwa-block")).contains(march);
        assertThat(newest(site, Identities.system(), "wp_template", "qwa-block"))
                .isPresent();
        assertThat(newest(site, Identities.system(), "wp_template_part", "qwa-block"))
                .isEmpty();
        assertThat(january).isNotEqualTo(march);
    }

    @Test
    void hc15EqualDatesTakeTheLowerId() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId block = TestData.term(dataSource, site, "wp_theme", "qwa-block", "qwa-block", null);
        post(site, STYLES, "publish", "2026-03-01T10:00:00Z", block);
        PostId tieOne = post(site, STYLES, "publish", "2026-04-01T10:00:00Z", block);
        PostId tieTwo = post(site, STYLES, "publish", "2026-04-01T10:00:00Z", block);
        assertThat(tieTwo.value()).isGreaterThan(tieOne.value());
        // the same date: the lower id, as WordPress's query answered on MariaDB
        assertThat(newest(site, Identities.system(), STYLES, "qwa-block")).contains(tieOne);
        // a later date still wins over both
        PostId later = post(site, STYLES, "publish", "2026-04-01T10:00:01Z", block);
        assertThat(newest(site, Identities.system(), STYLES, "qwa-block")).contains(later);
    }

    @Test
    void theNameIsComparedExactly() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId block = TestData.term(dataSource, site, "wp_theme", "qwa-block", "qwa-block", null);
        TermId upper = TestData.term(dataSource, site, "wp_theme", "QWA-Block", "qwa-block-2", null);
        TermId accent = TestData.term(dataSource, site, "wp_theme", "qwa-block\u00e9", "qwa-blocke", null);
        PostId own = post(site, STYLES, "publish", "2026-01-01T10:00:00Z", block);
        // the others are newer: a case- or accent-folding match would pick them
        PostId upperPost = post(site, STYLES, "publish", "2026-05-01T10:00:00Z", upper);
        PostId accentPost = post(site, STYLES, "publish", "2026-05-02T10:00:00Z", accent);
        assertThat(newest(site, Identities.system(), STYLES, "qwa-block")).contains(own);
        assertThat(newest(site, Identities.system(), STYLES, "QWA-Block")).contains(upperPost);
        assertThat(newest(site, Identities.system(), STYLES, "qwa-block\u00e9")).contains(accentPost);
        for (String other : new String[] {"Qwa-Block", "qwa-blocke", "qwa-block ", " qwa-block", "qwa-bloc"}) {
            assertThat(newest(site, Identities.system(), STYLES, other))
                    .as(other)
                    .isEmpty();
        }
    }

    @Test
    void eachSiteSeesItsOwnPosts() throws Exception {
        SiteId site = TestData.site(dataSource);
        SiteId other = TestData.site(dataSource);
        TermId here = TestData.term(dataSource, site, "wp_theme", "qwa-block", "qwa-block", null);
        TermId there = TestData.term(dataSource, other, "wp_theme", "qwa-block", "qwa-block", null);
        PostId own = post(site, STYLES, "publish", "2026-01-01T10:00:00Z", here);
        PostId foreign = post(other, STYLES, "publish", "2026-09-01T10:00:00Z", there);
        assertThat(newest(site, Identities.system(), STYLES, "qwa-block")).contains(own);
        assertThat(newest(other, Identities.system(), STYLES, "qwa-block")).contains(foreign);
        // a third site without the term has nothing
        SiteId empty = TestData.site(dataSource);
        assertThat(newest(empty, Identities.system(), STYLES, "qwa-block")).isEmpty();
    }

    @Test
    void whoeverAsks() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId block = TestData.term(dataSource, site, "wp_theme", "qwa-block", "qwa-block", null);
        PostId own = post(site, STYLES, "publish", "2026-01-01T10:00:00Z", block);
        // an anonymous caller may not read the post type, and still learns the id
        assertThat(newest(site, Identities.anonymous(), STYLES, "qwa-block")).contains(own);
    }

    @Test
    void oddNamesFindNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId block = TestData.term(dataSource, site, "wp_theme", "qwa-block", "qwa-block", null);
        post(site, STYLES, "publish", "2026-01-01T10:00:00Z", block);
        long started = System.nanoTime();
        for (String odd : new String[] {
            null, "", "\u0000", "qwa-block\u0000", "qwa-block".repeat(1_200), "../qwa-block", "qwa-block%00"
        }) {
            assertThat(newest(site, Identities.system(), STYLES, odd)).isEmpty();
        }
        assertThat(newest(site, Identities.system(), null, "qwa-block")).isEmpty();
        assertThat(newest(site, Identities.system(), "wp_global_styles\u0000", "qwa-block"))
                .isEmpty();
        // without a site bound, nothing
        assertThat(themePosts.newestPublished(STYLES, "qwa-block")).isEmpty();
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }

    private Optional<PostId> newest(SiteId site, SecurityIdentity identity, String type, String name) throws Exception {
        return Identities.onSite(site, identity, () -> themePosts.newestPublished(type, name));
    }

    /** A post of {@code type} and {@code status} published at {@code date}, in the theme term {@code term}. */
    private PostId post(SiteId site, String type, String status, String date, TermId term) {
        PostId post = TestData.post(dataSource, site, type, status, "p-" + System.nanoTime(), "Custom Styles");
        Jdbc.update(
                dataSource,
                "update qw_post set published_at = ? where id = ?",
                Timestamp.from(Instant.parse(date)),
                post.value());
        TestData.assign(dataSource, site, post, term);
        return post;
    }
}
