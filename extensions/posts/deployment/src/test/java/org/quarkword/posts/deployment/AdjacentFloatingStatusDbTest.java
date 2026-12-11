package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.builder.BuildContext;
import io.quarkus.builder.BuildStep;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.PostStatusDefinition;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.core.deployment.spi.PostStatusBuildItem;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.AdjacentPosts;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * Adjacent posts when a private status of the site floats its date: a post of that status without a GMT date is
 * placed by its modification date, as the date order of the post queries places it, so the comparison falls back from
 * the stored date to that order's expression. The posts are written with plain JDBC, each row naming its site.
 */
@SiteScopedNativeSql
class AdjacentFloatingStatusDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(AdjacentFloatingStatusDbTest.class)
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            context.produce(new PostStatusBuildItem(PostStatusDefinition.builder("parked")
                                    .privateStatus(true)
                                    .dateFloating(true)
                                    .build()));
                        }
                    })
                    .produces(PostStatusBuildItem.class)
                    .build());

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    AdjacentPosts adjacent;

    @Test
    void aFloatingPrivatePostIsPlacedByItsModificationDate() throws Exception {
        SiteId site = TestData.siteIn(dataSource, "UTC");
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
        PostId first = insert(site, admin, "publish", "2026-01-01T10:00:00Z", "2026-01-01T10:00:00Z");
        PostId parked = insert(site, admin, "parked", null, "2026-01-02T10:00:00Z");
        PostId last = insert(site, admin, "publish", "2026-01-03T10:00:00Z", "2026-01-03T10:00:00Z");
        Identities.onSite(site, Identities.user(admin), () -> {
            PostSnapshot before = posts.find(first).orElseThrow();
            PostSnapshot after = posts.find(last).orElseThrow();
            assertThat(id(adjacent.adjacent(before, false, false, List.of(), "category")))
                    .isEqualTo(parked.value());
            assertThat(id(adjacent.adjacent(after, true, false, List.of(), "category")))
                    .isEqualTo(parked.value());
            return null;
        });
    }

    private static long id(Optional<PostSnapshot> post) {
        return post.map(found -> found.id().value()).orElse(0L);
    }

    /** A post row of {@code status}, with no GMT date when {@code published} is null. */
    private PostId insert(SiteId site, UserId author, String status, String published, String modified) {
        String slug = status + "-" + modified.substring(0, 10);
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, published_at,"
                        + " created_at, modified_at, comment_status, ping_status, guid) values (?, 'post', ?, ?, ?,"
                        + " '', '', ?, " + (published == null ? "null" : TestDb.instant()) + ", "
                        + TestDb.instant() + ", " + TestDb.instant() + ", 'open', 'open', ?)",
                published == null
                        ? new Object[] {
                            site.value(),
                            status,
                            slug,
                            slug,
                            author.value(),
                            TestDb.instantText(modified),
                            TestDb.instantText(modified),
                            "guid-" + slug + "-" + site.value()
                        }
                        : new Object[] {
                            site.value(),
                            status,
                            slug,
                            slug,
                            author.value(),
                            TestDb.instantText(published),
                            TestDb.instantText(modified),
                            TestDb.instantText(modified),
                            "guid-" + slug + "-" + site.value()
                        });
        return PostId.of(
                Jdbc.count(dataSource, "select id from qw_post where guid = ?", "guid-" + slug + "-" + site.value()));
    }
}
