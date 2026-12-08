package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * A post dated before the Gregorian calendar's start keeps its date through every save, on both databases: the date
 * it reads back is the one it was given, and saves that do not touch the date leave the stored value alone.
 */
class EarlyPostDatesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(EarlyPostDatesDbTest.class);

    private static final Instant FIRST_OF_1000 = Instant.parse("1000-01-01T00:00:00Z");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Test
    void aPostDatedInTheYear1000KeepsItsDateThroughTwoUpdates() throws Exception {
        SiteId site = TestData.siteIn(dataSource, "UTC");
        PostSnapshot created = Identities.onSite(
                site,
                Identities.system(),
                () -> posts.create(PostChanges.builder()
                        .title("Old")
                        .content("x")
                        .status("publish")
                        .date(LocalDateTime.parse("1000-01-01T00:00:00"))
                        .build()));
        assertThat(created.publishedAt()).contains(FIRST_OF_1000);
        for (int round = 1; round <= 2; round++) {
            String title = "Old " + round;
            PostSnapshot updated = Identities.onSite(
                    site,
                    Identities.system(),
                    () -> posts.update(
                            created.id(), PostChanges.builder().title(title).build()));
            assertThat(updated.publishedAt()).as("after update %d", round).contains(FIRST_OF_1000);
            assertThat(stored(created)).as("stored after update %d", round).isEqualTo("1000-01-01 00:00:00");
        }
        Optional<PostSnapshot> read = Identities.onSite(site, Identities.system(), () -> posts.find(created.id()));
        assertThat(read.flatMap(PostSnapshot::publishedAt)).contains(FIRST_OF_1000);
    }

    /** The stored post date as UTC text, read past Hibernate. */
    private String stored(PostSnapshot post) {
        String sql = TestDb.kind().equals("postgresql")
                ? "select to_char(published_at at time zone 'UTC', 'YYYY-MM-DD HH24:MI:SS') from qw_post where id = ?"
                : "select date_format(published_at, '%Y-%m-%d %H:%i:%s') from qw_post where id = ?";
        return Jdbc.strings(dataSource, sql, post.id().value()).getFirst();
    }
}
