package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostCreated;
import org.quarkword.posts.PostSaved;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostStatusChanged;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SeededPosts;

/**
 * Posts QuarkWord seeds itself: stored with no save filter (the content kept byte for byte whoever the caller is), no
 * capability check and no author unless one is given, announced by the save events; nothing is inserted when the
 * caller's check, asked under the site's post lock, finds the post, so concurrent seeders leave one post; and the post
 * goes with the caller's transaction when that rolls back.
 */
class SeededPostsDbTest {

    @ApplicationScoped
    static class Recorder {
        final List<String> seen = new CopyOnWriteArrayList<>();

        /** Read through methods: the injected client proxy does not share the bean's fields. */
        List<String> seen() {
            return seen;
        }

        void status(@Observes PostStatusChanged event) {
            seen.add("status " + event.from() + ">" + event.to() + " "
                    + event.post().type());
        }

        void saved(@Observes PostSaved event) {
            seen.add("saved " + event.post().type());
        }

        void created(@Observes PostCreated event) {
            seen.add("created " + event.post().type());
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(SeededPostsDbTest.class, Recorder.class);

    /** A content kses would change: a script element, and JSON with spaces the global styles filter would drop. */
    static final String CONTENT = "<script>alert(1)</script>{\"a\": 1 }";

    static final String TYPE = "wp_global_styles";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    SeededPosts seeded;

    @Inject
    Posts posts;

    @Inject
    Recorder recorder;

    UserId contributor;
    UserId admin;

    @BeforeEach
    void setUp() {
        contributor = TestData.memberOfMain(dataSource, "contributor");
        admin = TestData.memberOfMain(dataSource, "administrator");
    }

    private static PostChanges.Builder changes(String slug) {
        return PostChanges.builder()
                .type(TYPE)
                .status("publish")
                .title("Custom Styles")
                .slug(slug)
                .content(CONTENT)
                .commentStatus("closed")
                .pingStatus("closed");
    }

    private <T> T on(SiteId site, SecurityIdentity identity, Callable<T> work) throws Exception {
        return Identities.onSite(site, identity, work);
    }

    private long count(SiteId site, String slug) {
        return Jdbc.count(
                dataSource,
                "select count(*) from qw_post where site_id = ? and type = ? and slug = ?",
                site.value(),
                TYPE,
                slug);
    }

    private PostSnapshot stored(SiteId site, PostId post) throws Exception {
        return on(site, Identities.system(), () -> posts.find(post).orElseThrow());
    }

    @Test
    void storesTheContentAsGivenWithoutAuthorOrCapability() throws Exception {
        // a contributor may neither save unfiltered HTML nor create global styles: the seeding does both
        Optional<PostSnapshot> made = on(
                TestData.MAIN,
                Identities.user(contributor),
                () -> seeded.insertUnless(
                        () -> false, changes("seeded-contributor").build()));
        assertThat(made).isPresent();
        PostSnapshot post = stored(TestData.MAIN, made.get().id());
        assertThat(post.content()).isEqualTo(CONTENT);
        assertThat(post.title()).isEqualTo("Custom Styles");
        assertThat(post.type()).isEqualTo(TYPE);
        assertThat(post.status()).isEqualTo("publish");
        assertThat(post.slug()).isEqualTo("seeded-contributor");
        assertThat(post.commentStatus()).isEqualTo("closed");
        assertThat(post.pingStatus()).isEqualTo("closed");
        assertThat(post.author()).isEmpty();
        assertThat(post.modifiedAt()).isEqualTo(post.publishedAt().orElseThrow());
        assertThat(made.get()).isEqualTo(post);

        // a visitor's seeding is the same
        PostId anonymous = on(
                        TestData.MAIN,
                        Identities.anonymous(),
                        () -> seeded.insertUnless(
                                () -> false, changes("seeded-visitor").build()))
                .orElseThrow()
                .id();
        assertThat(stored(TestData.MAIN, anonymous).content()).isEqualTo(CONTENT);
        assertThat(stored(TestData.MAIN, anonymous).author()).isEmpty();
    }

    @Test
    void aGivenAuthorIsKept() throws Exception {
        PostId post = on(
                        TestData.MAIN,
                        Identities.anonymous(),
                        () -> seeded.insertUnless(
                                () -> false,
                                changes("seeded-authored").author(admin).build()))
                .orElseThrow()
                .id();
        assertThat(stored(TestData.MAIN, post).author()).contains(admin);
    }

    @Test
    void anExistingPostInsertsNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        recorder.seen().clear();
        Optional<PostSnapshot> made = on(
                site,
                Identities.system(),
                () -> seeded.insertUnless(() -> true, changes("seeded-exists").build()));
        assertThat(made).isEmpty();
        assertThat(count(site, "seeded-exists")).isZero();
        assertThat(recorder.seen()).isEmpty();
    }

    @Test
    void theSaveEventsFire() throws Exception {
        SiteId site = TestData.site(dataSource);
        recorder.seen().clear();
        on(
                site,
                Identities.system(),
                () -> seeded.insertUnless(() -> false, changes("seeded-events").build()));
        assertThat(recorder.seen()).containsExactly("status new>publish " + TYPE, "saved " + TYPE, "created " + TYPE);
    }

    @Test
    void theCheckIsAskedUnderTheLock() throws Exception {
        SiteId site = TestData.site(dataSource);
        AtomicInteger asked = new AtomicInteger();
        // each seeder asks whether the post exists, waits a little, then inserts: without the lock both would insert
        Callable<Object> seeder = () -> on(
                site,
                Identities.system(),
                () -> seeded.insertUnless(
                        () -> {
                            asked.incrementAndGet();
                            boolean exists = count(site, "seeded-race") > 0;
                            sleep(300);
                            return exists;
                        },
                        changes("seeded-race").build()));
        List<Object> results = Races.run(List.of(seeder, seeder, seeder));
        assertThat(results).allSatisfy(result -> assertThat(result).isInstanceOf(Optional.class));
        assertThat(results.stream().filter(result -> ((Optional<?>) result).isPresent()))
                .hasSize(1);
        assertThat(asked.get()).isEqualTo(3);
        assertThat(count(site, "seeded-race")).isEqualTo(1);
    }

    @Test
    void theInsertGoesWithTheCallersTransaction() throws Exception {
        SiteId site = TestData.site(dataSource);
        assertThatThrownBy(() -> on(site, Identities.system(), () -> {
                    seeded.insertUnless(
                            () -> false, changes("seeded-rolled-back").build());
                    throw new IllegalStateException("the caller fails after the insert");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(count(site, "seeded-rolled-back")).isZero();
    }

    @Test
    void nullArgumentsAreRefused() throws Exception {
        assertThatThrownBy(() -> on(
                        TestData.MAIN,
                        Identities.system(),
                        () -> seeded.insertUnless(null, changes("x").build())))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> on(TestData.MAIN, Identities.system(), () -> seeded.insertUnless(() -> false, null)))
                .isInstanceOf(NullPointerException.class);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
