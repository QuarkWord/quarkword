package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.globalstyles.runtime.UserStylesPosts;

/**
 * The user global styles post of a theme as WordPress's resolver finds it: the newest published post under the
 * stylesheet's {@code wp_theme} term, the lower id among equal dates, never a draft and never the parent's; then, when
 * the theme has none, the post of the theme it declares itself compatible with. Any visitor reads it.
 */
class UserPostLookupDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(UserPostLookupDbTest.class);

    static final String A = "qwgs-db-a";
    static final String B = "qwgs-db-b";
    static final String KID = "qwgs-db-kid";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** A flagged user content with one text colour. */
    private static String content(String color) {
        return "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"" + color
                + "\"}}}";
    }

    private PostId post(SiteId site, String theme, String status, String date, String content) {
        return TestData.stylesPost(dataSource, site, theme, status, date, content);
    }

    /** The lookup as a visitor sees it. */
    private Optional<SiteResolution.UserPost> find(SiteId site, String stylesheet, Optional<String> compatible)
            throws Exception {
        return Identities.onSite(
                site,
                Identities.anonymous(),
                () -> Arc.container().instance(UserStylesPosts.class).get().find(stylesheet, compatible));
    }

    private Optional<PostId> findId(SiteId site, String stylesheet, Optional<String> compatible) throws Exception {
        return find(site, stylesheet, compatible).map(SiteResolution.UserPost::id);
    }

    @Test
    void hc15NewestPostDateWins() throws Exception {
        SiteId site = TestData.site(dataSource);
        // the newer post first, so the later date wins over the higher id
        PostId february = post(site, A, "publish", "2026-02-01T09:00:00Z", content("#bbbbbb"));
        PostId january = post(site, A, "publish", "2026-01-01T09:00:00Z", content("#aaaaaa"));
        assertThat(january.value()).isGreaterThan(february.value());

        Optional<SiteResolution.UserPost> found = find(site, A, Optional.empty());
        assertThat(found).isPresent();
        assertThat(found.get().id()).isEqualTo(february);
        assertThat(found.get().content()).isEqualTo(content("#bbbbbb"));
    }

    @Test
    void hc15EqualDatesTakeTheLowerId() throws Exception {
        SiteId site = TestData.site(dataSource);
        PostId first = post(site, A, "publish", "2026-01-01T09:00:00Z", content("#aaaaaa"));
        PostId second = post(site, A, "publish", "2026-01-01T09:00:00Z", content("#bbbbbb"));
        assertThat(second.value()).isGreaterThan(first.value());

        Optional<SiteResolution.UserPost> found = find(site, A, Optional.empty());
        assertThat(found.map(SiteResolution.UserPost::id)).contains(first);
        assertThat(found.get().content()).isEqualTo(content("#aaaaaa"));
    }

    @Test
    void hc15DraftIsNeverRead() throws Exception {
        SiteId site = TestData.site(dataSource);
        post(site, A, "draft", "2026-02-01T09:00:00Z", content("#aaaaaa"));
        assertThat(find(site, A, Optional.empty())).isEmpty();
        // newer posts of other statuses never hide the published one
        PostId published = post(site, A, "publish", "2026-01-01T09:00:00Z", content("#bbbbbb"));
        post(site, A, "private", "2026-03-01T09:00:00Z", content("#cccccc"));
        post(site, A, "pending", "2026-03-01T09:00:00Z", content("#cccccc"));
        post(site, A, "trash", "2026-03-01T09:00:00Z", content("#cccccc"));
        assertThat(findId(site, A, Optional.empty())).contains(published);
    }

    @Test
    void hc15ChildReadsOnlyItsOwnPost() throws Exception {
        SiteId site = TestData.site(dataSource);
        // the parent's post is not the child's
        PostId parent = post(site, A, "publish", "2026-02-01T09:00:00Z", content("#aaaaaa"));
        assertThat(find(site, KID, Optional.empty())).isEmpty();
        PostId own = post(site, KID, "publish", "2026-01-01T09:00:00Z", content("#bbbbbb"));
        assertThat(findId(site, KID, Optional.empty())).contains(own);
        assertThat(findId(site, A, Optional.empty())).contains(parent);
    }

    @Test
    void compatibleNameIsReadSecond() throws Exception {
        SiteId site = TestData.site(dataSource);
        PostId compatible = post(site, A, "publish", "2026-02-01T09:00:00Z", content("#aaaaaa"));
        // without a post of its own, the theme reads the post of the theme it declares itself compatible with
        Optional<SiteResolution.UserPost> found = find(site, B, Optional.of(A));
        assertThat(found.map(SiteResolution.UserPost::id)).contains(compatible);
        assertThat(found.get().content()).isEqualTo(content("#aaaaaa"));
        // without the declaration, nothing
        assertThat(find(site, B, Optional.empty())).isEmpty();
        // its own post wins, even when older
        PostId own = post(site, B, "publish", "2026-01-01T09:00:00Z", content("#bbbbbb"));
        assertThat(findId(site, B, Optional.of(A))).contains(own);
        // the compatible theme never reads the other way
        assertThat(findId(site, A, Optional.empty())).contains(compatible);
    }

    @Test
    void eachSiteReadsItsOwnPost() throws Exception {
        SiteId site = TestData.site(dataSource);
        SiteId other = TestData.site(dataSource);
        PostId here = post(site, A, "publish", "2026-01-01T09:00:00Z", content("#aaaaaa"));
        post(other, A, "publish", "2026-05-01T09:00:00Z", content("#bbbbbb"));
        assertThat(findId(site, A, Optional.empty())).contains(here);
        SiteId empty = TestData.site(dataSource);
        assertThat(find(empty, A, Optional.empty())).isEmpty();
    }

    @Test
    void oddNamesFindNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        post(site, A, "publish", "2026-01-01T09:00:00Z", content("#aaaaaa"));
        long started = System.nanoTime();
        for (String odd : new String[] {"", "\u0000", A + "\u0000", "QWGS-DB-A", A + " ", A.repeat(100), "\ud800"}) {
            assertThat(find(site, odd, Optional.empty())).as(odd).isEmpty();
            assertThat(find(site, odd, Optional.of(odd))).as(odd).isEmpty();
        }
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }
}
