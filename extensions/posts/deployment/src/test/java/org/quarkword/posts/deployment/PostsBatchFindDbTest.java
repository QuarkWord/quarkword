package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * {@code Posts.find} of many ids, as WordPress primes its post cache for a list: what {@code find} of each id would give
 * the caller, each once in the order first named, read a thousand at a time.
 */
class PostsBatchFindDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(PostsBatchFindDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @Inject
    Posts posts;

    @Test
    void manyIdsGiveWhatFindGivesEach() throws Exception {
        SiteId site = TestData.siteIn(dataSource, "UTC");
        SiteId other = TestData.siteIn(dataSource, "UTC");
        PostSnapshot first = post(site, "publish", "First");
        PostSnapshot draft = post(site, "draft", "Draft");
        PostSnapshot hidden = post(site, "private", "Hidden");
        PostSnapshot second = post(site, "publish", "Second");
        PostSnapshot elsewhere = post(other, "publish", "Elsewhere");
        List<PostId> asked = List.of(
                second.id(), draft.id(), first.id(), PostId.of(999_999_999L), elsewhere.id(), first.id(), hidden.id());

        // a visitor: the published posts of the site, in the order first named, each once
        assertThat(titles(Identities.onSite(site, Identities.anonymous(), () -> posts.find(asked))))
                .containsExactly("Second", "First");
        // the system reads every post of the site, and still nothing of another site
        assertThat(titles(Identities.onSite(site, Identities.system(), () -> posts.find(asked))))
                .containsExactly("Second", "Draft", "First", "Hidden");
        // a null element is left out, as the batch term read leaves it out
        List<PostId> withNull = new ArrayList<>();
        withNull.add(null);
        withNull.add(first.id());
        assertThat(titles(Identities.onSite(site, Identities.anonymous(), () -> posts.find(withNull))))
                .containsExactly("First");
        // each agrees with find of one id, whose refusal is an absent post here
        for (PostId id : asked) {
            boolean one;
            try {
                one = Identities.onSite(
                        site, Identities.anonymous(), () -> posts.find(id).isPresent());
            } catch (UnauthorizedException | ForbiddenException refused) {
                one = false;
            }
            boolean many = !Identities.onSite(site, Identities.anonymous(), () -> posts.find(List.of(id)))
                    .isEmpty();
            assertThat(many).as("%s", id).isEqualTo(one);
        }

        // 2,500 ids cost three statements for a visitor: one per thousand
        List<PostId> many = new ArrayList<>();
        many.add(first.id());
        for (long id = 1; many.size() < 2_500; id++) {
            many.add(PostId.of(900_000_000L + id));
        }
        long statements = Identities.onSite(site, Identities.anonymous(), () -> statements(() -> posts.find(many)));
        assertThat(statements).isEqualTo(3);
    }

    private PostSnapshot post(SiteId site, String status, String title) throws Exception {
        return Identities.onSite(
                site,
                Identities.system(),
                () -> posts.create(PostChanges.builder()
                        .type("post")
                        .title(title)
                        .status(status)
                        .build()));
    }

    private static List<String> titles(List<PostSnapshot> found) {
        return found.stream().map(PostSnapshot::title).toList();
    }

    private long statements(Callable<?> work) throws Exception {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            work.call();
            return statistics.getPrepareStatementCount() - start;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }
}
