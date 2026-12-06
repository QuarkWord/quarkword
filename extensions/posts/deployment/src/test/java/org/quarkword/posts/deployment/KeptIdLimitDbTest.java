package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/** {@code quarkword.posts.max-kept-id} bounds the ids a new post keeps. */
class KeptIdLimitDbTest {

    static final long LIMIT = 900_000;

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(KeptIdLimitDbTest.class)
            .overrideConfigKey("quarkword.posts.max-kept-id", Long.toString(LIMIT));

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    private PostSnapshot create(SiteId site, PostChanges changes) throws Exception {
        return Identities.onSite(site, Identities.system(), () -> posts.create(changes));
    }

    private static PostChanges kept(long id) {
        return PostChanges.builder()
                .title("Kept")
                .status("publish")
                .importId(id)
                .build();
    }

    @Test
    void theLimitItselfIsKeptAndTheNextIdIsNot() throws Exception {
        SiteId site = TestData.site(dataSource);
        SiteId other = TestData.site(dataSource);
        assertThat(create(site, kept(LIMIT + 1)).id().value()).isLessThan(LIMIT);
        assertThat(create(site, kept(LIMIT)).id()).isEqualTo(PostId.of(LIMIT));
        assertThat(create(other, PostChanges.builder().title("Next").build()).id())
                .isEqualTo(PostId.of(LIMIT + 1));
    }
}
