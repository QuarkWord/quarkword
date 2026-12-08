package org.quarkword.revisions.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.revisions.RevisionQuery;
import org.quarkword.revisions.RevisionSnapshot;
import org.quarkword.revisions.Revisions;

/**
 * Revision dates before the Gregorian calendar's start read back as written on both databases, and later saves of the
 * post leave the earlier revisions' dates alone.
 */
class EarlyRevisionDatesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RevisionsApp.with(EarlyRevisionDatesDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    Revisions revisions;

    @Inject
    TestClock clock;

    @Test
    void revisionsSavedInTheYear1000KeepTheirDates() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId editor = TestData.profile(dataSource, "editor");
        TestData.member(dataSource, TestData.MAIN, editor, "[\"editor\"]");
        Instant first = Instant.parse("1000-01-01T12:01:00Z");
        Instant second = Instant.parse("1000-01-01T12:02:00Z");
        clock.set(Instant.parse("1000-01-01T12:00:00Z"));
        PostSnapshot post = Identities.onSite(
                site,
                Identities.user(editor),
                () -> posts.create(PostChanges.builder()
                        .title("v1")
                        .content("one")
                        .status("publish")
                        .build()));
        clock.set(first);
        Identities.onSite(
                site,
                Identities.user(editor),
                () -> posts.update(post.id(), PostChanges.builder().title("v2").build()));
        clock.set(second);
        Identities.onSite(
                site,
                Identities.user(editor),
                () -> posts.update(post.id(), PostChanges.builder().title("v3").build()));
        List<RevisionSnapshot> saved = Identities.onSite(
                site, Identities.user(editor), () -> revisions.ofPost(post.id(), RevisionQuery.all()));
        assertThat(saved).extracting(RevisionSnapshot::createdAt).containsExactlyInAnyOrder(first, second);
        assertThat(Jdbc.strings(
                        dataSource,
                        "select " + TestDb.utcText("created_at") + " from qw_revision where post_id = ? order by id",
                        post.id().value()))
                .containsExactly("1000-01-01 12:01:00", "1000-01-01 12:02:00");
    }
}
