package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * WordPress's {@code post_exists(title, '', date, type)}: each non-empty argument is compared for equality, over every
 * status. The expected answers are those of WordPress 7.1.3 for the same posts, except that of several matches the
 * lowest id wins here, where WordPress names whichever row its database reads first.
 */
class PostExistsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(PostExistsDbTest.class);

    static final LocalDateTime DUP_DATE = LocalDateTime.parse("2015-05-05T10:00:00");
    static final Optional<LocalDateTime> NO_DATE = Optional.empty();

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    PostLookups lookups;

    SiteId site;

    @BeforeEach
    void setUp() {
        site = TestData.siteIn(dataSource, "Europe/Paris");
    }

    private <T> T onSite(Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.system(), work);
    }

    private PostSnapshot post(String type, String status, String title, String date) throws Exception {
        return onSite(() -> posts.create(PostChanges.builder()
                .type(type)
                .title(title)
                .content("x")
                .status(status)
                .date(LocalDateTime.parse(date.replace(' ', 'T')))
                .build()));
    }

    private Optional<PostId> exists(String title, Optional<LocalDateTime> date, String type) throws Exception {
        return onSite(() -> lookups.exists(site, title, date, type));
    }

    private Optional<PostId> exists(String title, String date, String type) throws Exception {
        return exists(title, Optional.of(LocalDateTime.parse(date.replace(' ', 'T'))), type);
    }

    @Test
    void equalityOnEachGivenArgumentOverEveryStatus() throws Exception {
        PostSnapshot dup = post("post", "publish", "Dup", "2015-05-05 10:00:00");
        PostSnapshot gone = post("post", "trash", "Gone", "2016-01-01 00:00:00");

        assertThat(exists("Dup", "2015-05-05 10:00:00", "post")).contains(dup.id());
        assertThat(exists("Dup", "2015-05-05 10:00:00", "page")).isEmpty();
        assertThat(exists("Dup", "2015-05-05 10:00:00", "attachment")).isEmpty();
        assertThat(exists("Dup", "2015-05-05 10:00:01", "post")).isEmpty();
        // a trashed post counts
        assertThat(exists("Gone", "2016-01-01 00:00:00", "post")).contains(gone.id());

        // an empty title compares only the date and the type: any post of that type and date is found
        assertThat(exists("", "2015-05-05 10:00:00", "post")).contains(dup.id());
        // an empty date compares only the title and the type
        assertThat(exists("Dup", NO_DATE, "post")).contains(dup.id());
        // an empty type compares only the title and the date
        assertThat(exists("Dup", "2015-05-05 10:00:00", "")).contains(dup.id());
        // the type alone finds the lowest id of the type
        assertThat(exists("", NO_DATE, "post")).contains(dup.id());
        // nothing given finds nothing
        assertThat(exists("", NO_DATE, "")).isEmpty();
        // "0" counts as not given, as PHP's empty() says
        assertThat(exists("0", "2015-05-05 10:00:00", "post")).contains(dup.id());
        assertThat(exists("Dup", "2015-05-05 10:00:00", "0")).contains(dup.id());
        // a blank title is given: it is compared trimmed, with the empty title no post has
        assertThat(exists("   ", "2015-05-05 10:00:00", "post")).isEmpty();
    }

    @Test
    void theLowestIdOfSeveralMatchesWins() throws Exception {
        PostSnapshot dup = post("post", "publish", "Dup", "2015-05-05 10:00:00");
        PostSnapshot page = post("page", "draft", "Dup", "2015-05-05 10:00:00");
        post("post", "draft", "Other", "2015-05-05 10:00:00");

        assertThat(exists("Dup", "2015-05-05 10:00:00", "page")).contains(page.id());
        assertThat(exists("Dup", "2015-05-05 10:00:00", "")).contains(dup.id());
        assertThat(exists("", "2015-05-05 10:00:00", "post")).contains(dup.id());
    }

    @Test
    void theTitleIsComparedAsASaveStoresIt() throws Exception {
        // a save trims the title, and so does the comparison; case is ignored as WordPress's database collation does
        PostSnapshot spaced = post("post", "publish", "  Spaced  ", "2018-01-01 00:00:00");
        PostSnapshot upper = post("post", "publish", "Case", "2018-02-01 00:00:00");
        assertThat(spaced.title()).isEqualTo("Spaced");

        assertThat(exists("  Spaced  ", "2018-01-01 00:00:00", "post")).contains(spaced.id());
        assertThat(exists("Spaced", "2018-01-01 00:00:00", "post")).contains(spaced.id());
        assertThat(exists("case", "2018-02-01 00:00:00", "post")).contains(upper.id());
        // accents are not ignored; WordPress's default collation ignores them too
        assertThat(exists("Cäse", "2018-02-01 00:00:00", "post")).isEmpty();
    }

    @Test
    void aTitleWithABackslashIsFound() throws Exception {
        // titles are stored as given, so the same title finds the post; WordPress removes the backslash from the
        // title it compares and finds nothing
        PostSnapshot slashed = post("post", "publish", "Back\\slash title", "2017-01-01 00:00:00");
        assertThat(slashed.title()).isEqualTo("Back\\slash title");

        assertThat(exists("Back\\slash title", "2017-01-01 00:00:00", "post")).contains(slashed.id());
        assertThat(exists("Backslash title", "2017-01-01 00:00:00", "post")).isEmpty();
    }

    @Test
    void theDateIsTheLocalDateInTheSitesZone() throws Exception {
        // 2015-10-25 02:30 happens twice in Paris: once in summer time, once in winter time
        PostSnapshot summer = onSite(() -> posts.create(PostChanges.builder()
                .title("Twice")
                .content("x")
                .status("publish")
                .dateGmt(Instant.parse("2015-10-25T00:30:00Z"))
                .build()));
        PostSnapshot winter = onSite(() -> posts.create(PostChanges.builder()
                .title("Twice")
                .content("x")
                .status("publish")
                .dateGmt(Instant.parse("2015-10-25T01:30:00Z"))
                .build()));
        assertThat(exists("Twice", "2015-10-25 02:30:00", "post")).contains(summer.id());
        Jdbc.update(dataSource, "delete from qw_post where id = ?", summer.id().value());
        assertThat(exists("Twice", "2015-10-25 02:30:00", "post")).contains(winter.id());
        assertThat(exists("Twice", "2015-10-25 01:30:00", "post")).isEmpty();

        // a draft whose date floats is dated by the local date it was saved with
        PostSnapshot draft = post("post", "draft", "Floating", "2019-03-03 03:03:03");
        assertThat(draft.publishedAt()).isEmpty();
        assertThat(exists("Floating", "2019-03-03 03:03:03", "post")).contains(draft.id());
    }

    @Test
    void onlyTheGivenSitesPosts() throws Exception {
        SiteId other = TestData.site(dataSource);
        Identities.onSite(
                other,
                Identities.system(),
                () -> posts.create(PostChanges.builder()
                        .title("Dup")
                        .content("x")
                        .status("publish")
                        .date(DUP_DATE)
                        .build()));
        assertThat(exists("Dup", Optional.of(DUP_DATE), "post")).isEmpty();
        assertThatThrownBy(() -> onSite(() -> lookups.exists(other, "Dup", Optional.of(DUP_DATE), "post")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
