package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.globalstyles.runtime.SeededPostReplacement;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.globalstyles.runtime.UserStylesPosts;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * An arriving global styles post (an import: a published post given a theme's {@code wp_theme} term) deletes the
 * theme's pristine seeded post, so the arriving styles apply; for a theme whose compatible name it arrives under too.
 * A seeded post that was edited stays, as does every seeded post when the arriving post is itself pristine (a seeding).
 * The seeding and the replacement run on their own threads, so a theme change made by a signed-in user bound to the
 * site still seeds.
 */
class SeededPostReplacementDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(SeededPostReplacementDbTest.class);

    static final String A = "qwgs-db-a";
    static final String B = "qwgs-db-b";
    static final String CLASSIC = "qwgs-db-classic";

    /** What an import brings: a flagged user content with a palette. */
    static final String IMPORTED = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":{\"custom\":[{\"slug\":\"qwdb-imported\",\"color\":\"#123456\",\"name\":\"Imported\"}]}}}}";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static <T> T bean(Class<T> type) {
        return Arc.container().instance(type).get();
    }

    private PostId seed(SiteId site, String stylesheet, Optional<String> compatible) throws Exception {
        return Identities.onSite(
                        site,
                        Identities.system(),
                        () -> bean(UserStylesPosts.class).seed(stylesheet, compatible))
                .orElseThrow();
    }

    /** A published post of an import, older than any seeded post, without a theme term yet. */
    private PostId arriving(SiteId site, String content, String status) {
        String guid = "guid-" + UUID.randomUUID();
        Timestamp at = Timestamp.from(Instant.parse("2026-03-01T09:00:00Z"));
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, published_at,"
                        + " modified_at, comment_status, ping_status, guid) values (?, 'wp_global_styles', ?,"
                        + " 'wp-global-styles-imported', 'Custom Styles', ?, '', ?, ?, ?, 'closed', 'closed', ?)",
                site.value(),
                status,
                content,
                at,
                at,
                at,
                guid);
        return PostId.of(Jdbc.count(dataSource, "select id from qw_post where guid = ?", guid));
    }

    /** The import gives the post its theme term through the terms service, which announces the assignment. */
    private void giveTerm(SiteId site, PostId post, String theme) throws Exception {
        Identities.onSite(
                site,
                Identities.system(),
                () -> bean(Terms.class).setPostTerms(post, "wp_theme", List.of(TermRef.name(theme)), false));
    }

    private boolean exists(PostId post) {
        return Jdbc.count(dataSource, "select count(*) from qw_post where id = ?", post.value()) == 1;
    }

    private Optional<SiteResolution.UserPost> find(SiteId site, String stylesheet, Optional<String> compatible)
            throws Exception {
        return Identities.onSite(
                site, Identities.anonymous(), () -> bean(UserStylesPosts.class).find(stylesheet, compatible));
    }

    @Test
    void importedPostReplacesThePristineSeededPost() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        PostId seeded = seed(site, A, Optional.empty());
        PostId imported = arriving(site, IMPORTED, "publish");
        giveTerm(site, imported, A);

        assertThat(Eventually.holds(() -> !exists(seeded))).isTrue();
        assertThat(TestData.stylesPosts(dataSource, site)).containsExactly(imported.value());
        Optional<SiteResolution.UserPost> found = find(site, A, Optional.empty());
        assertThat(found.map(SiteResolution.UserPost::id)).contains(imported);
        assertThat(found.get().content()).isEqualTo(IMPORTED);
    }

    @Test
    void compatibleImportReplacesToo() throws Exception {
        SiteId site = TestData.site(dataSource, B);
        PostId seededB = seed(site, B, Optional.of(A));
        // a post under the compatible name arrives: the active theme's seeded post goes, and the lookup reads it
        PostId imported = arriving(site, IMPORTED, "publish");
        giveTerm(site, imported, A);

        assertThat(Eventually.holds(() -> !exists(seededB))).isTrue();
        assertThat(TestData.stylesPosts(dataSource, site)).containsExactly(imported.value());
        assertThat(find(site, B, Optional.of(A)).map(SiteResolution.UserPost::id))
                .contains(imported);

        // where both themes have their seeded post, both go
        SiteId both = TestData.site(dataSource, B);
        PostId bothB = seed(both, B, Optional.empty());
        PostId bothA = seed(both, A, Optional.empty());
        PostId arrived = arriving(both, IMPORTED, "publish");
        giveTerm(both, arrived, A);
        assertThat(Eventually.holds(() -> !exists(bothA) && !exists(bothB))).isTrue();
        assertThat(TestData.stylesPosts(dataSource, both)).containsExactly(arrived.value());
    }

    @Test
    void touchedSeededPostStays() throws Exception {
        List<String> touches = List.of(
                "update qw_post set content = '{\"version\": 3, \"isGlobalStylesUserThemeJSON\": true}' where id = ?",
                "update qw_post set title = 'Custom styles' where id = ?",
                "update qw_post set modified_at = ? where id = ?");
        for (String touch : touches) {
            SiteId site = TestData.site(dataSource, A);
            PostId seeded = seed(site, A, Optional.empty());
            if (touch.contains("modified_at = ?")) {
                Jdbc.update(dataSource, touch, Timestamp.from(Instant.parse("2030-01-01T00:00:00Z")), seeded.value());
            } else {
                Jdbc.update(dataSource, touch, seeded.value());
            }
            PostId imported = arriving(site, IMPORTED, "publish");
            TermId term = TestData.themeTerm(dataSource, site, A);
            // checked at once, then through the assignment's announcement
            assertThat(bean(SeededPostReplacement.class).replace(site, imported, List.of(term)))
                    .as(touch)
                    .isEmpty();
            giveTerm(site, imported, A);
            assertThat(Eventually.stays(() -> exists(seeded))).as(touch).isTrue();
        }

        // a theme with another published post besides the seeded one keeps both
        SiteId crowded = TestData.site(dataSource, A);
        PostId seeded = seed(crowded, A, Optional.empty());
        PostId other = TestData.stylesPost(dataSource, crowded, A, "publish", "2026-01-01T09:00:00Z", IMPORTED);
        PostId imported = arriving(crowded, IMPORTED, "publish");
        giveTerm(crowded, imported, A);
        assertThat(Eventually.stays(() -> exists(seeded) && exists(other))).isTrue();

        // a draft arriving replaces nothing
        SiteId drafted = TestData.site(dataSource, A);
        PostId kept = seed(drafted, A, Optional.empty());
        PostId draft = arriving(drafted, IMPORTED, "draft");
        assertThat(bean(SeededPostReplacement.class)
                        .replace(drafted, draft, List.of(TestData.themeTerm(dataSource, drafted, A))))
                .isEmpty();
        assertThat(exists(kept)).isTrue();
    }

    @Test
    void pristineArrivalReplacesNothing() throws Exception {
        SiteId site = TestData.site(dataSource, B);
        PostId seededB = seed(site, B, Optional.of(A));
        // seeding the compatible theme gives a pristine post the compatible name: the active theme's post stays
        PostId seededA = seed(site, A, Optional.empty());
        assertThat(bean(SeededPostReplacement.class)
                        .replace(site, seededA, List.of(TestData.themeTerm(dataSource, site, A))))
                .isEmpty();
        assertThat(Eventually.stays(() -> exists(seededA) && exists(seededB))).isTrue();
        assertThat(TestData.stylesPosts(dataSource, site)).containsExactly(seededB.value(), seededA.value());
    }

    @Test
    void seedingFromABoundObserverRuns() throws Exception {
        SiteId site = TestData.site(dataSource, CLASSIC);
        UserId admin = TestData.profile(dataSource, "administrator");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
        // the theme changes in a signed-in user's scope bound to the site: the seeding still runs, as the system
        Identities.onSite(
                site,
                Identities.user(admin),
                () -> bean(OptionWrites.class).set(site, "stylesheet", TextNode.valueOf(B), null));
        assertThat(Eventually.holds(() -> TestData.stylesPosts(dataSource, site).size() == 1))
                .isTrue();
        assertThat(find(site, B, Optional.of(A))).isPresent();
        assertThat(find(site, B, Optional.empty())).isPresent();
    }
}
