package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;

/**
 * The link to a content page of a post, as WordPress's page links write it: the permalink for page 1; the {@code page}
 * query argument on a plain link (an empty structure, a draft or a pending post); the pagination base on the static
 * front page; otherwise the page number after the permalink, with the structure's trailing slash. The values are
 * WordPress 7.1.3's for the same posts and options, recorded with PHP for an anonymous visitor.
 */
class PostPageLinkDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = FrontApp.with(PostPageLinkDbTest.class);

    private static final String HOME = "http://wp.test";

    static SiteId site;
    static PostId paged;
    static PostId draft;
    static PostId pending;
    static PostId future;
    static PostId about;
    static PostId front;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    LinkBuilder links;

    @Inject
    PostRepository repository;

    @BeforeEach
    void cast() {
        if (site == null) {
            site = TestData.site(dataSource);
            paged = post("post", "publish", "paged", "2026-02-17T10:00:00Z");
            draft = post("post", "draft", "drafted", "2026-02-17T10:00:00Z");
            pending = post("post", "pending", "waiting", "2026-02-17T10:00:00Z");
            future = post("post", "future", "later", "2030-01-01T00:00:00Z");
            about = post("page", "publish", "about", "2026-02-17T10:00:00Z");
            front = post("page", "publish", "home", "2026-02-17T10:00:00Z");
        }
        TestData.textOption(dataSource, site, "home", HOME);
        TestData.textOption(dataSource, site, "siteurl", HOME);
        TestData.textOption(dataSource, site, "permalink_structure", "/%year%/%monthnum%/%postname%/");
        TestData.textOption(dataSource, site, "show_on_front", "page");
        TestData.textOption(dataSource, site, "page_on_front", Long.toString(front.value()));
    }

    private PostId post(String type, String status, String slug, String date) {
        return TestData.post(dataSource, site, type, status, slug, null, null, date, false);
    }

    private String page(PostId post, int page) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), () -> {
            PostSnapshot snapshot =
                    repository.findPost(site, post).map(PostEntity::toSnapshot).orElseThrow();
            return links.postPage(snapshot, page);
        });
    }

    @Test
    void prettyLinksAddThePageNumber() throws Exception {
        assertThat(page(paged, 1)).isEqualTo(HOME + "/2026/02/paged/");
        assertThat(page(paged, 2)).isEqualTo(HOME + "/2026/02/paged/2/");
        assertThat(page(about, 3)).isEqualTo(HOME + "/about/3/");
        // a scheduled post's plain permalink still gets the page number as a path
        assertThat(page(future, 2)).isEqualTo(HOME + "/?p=" + future.value() + "/2/");
    }

    @Test
    void draftsAndPendingPostsUseTheQueryArgument() throws Exception {
        assertThat(page(draft, 2)).isEqualTo(HOME + "/?p=" + draft.value() + "&page=2");
        assertThat(page(pending, 2)).isEqualTo(HOME + "/?p=" + pending.value() + "&page=2");
    }

    @Test
    void theStaticFrontPageUsesThePaginationBase() throws Exception {
        assertThat(page(front, 1)).isEqualTo(HOME + "/");
        assertThat(page(front, 2)).isEqualTo(HOME + "/page/2/");
    }

    @Test
    void aStructureWithoutTrailingSlashWritesNone() throws Exception {
        TestData.textOption(dataSource, site, "permalink_structure", "/%year%/%postname%");
        assertThat(page(paged, 2)).isEqualTo(HOME + "/2026/paged/2");
        assertThat(page(front, 2)).isEqualTo(HOME + "/page/2");
    }

    @Test
    void plainLinksUseTheQueryArgument() throws Exception {
        TestData.textOption(dataSource, site, "permalink_structure", "");
        assertThat(page(paged, 2)).isEqualTo(HOME + "/?p=" + paged.value() + "&page=2");
        assertThat(page(about, 2)).isEqualTo(HOME + "/?page_id=" + about.value() + "&page=2");
        assertThat(page(front, 2)).isEqualTo(HOME + "/?page=2");
    }
}
