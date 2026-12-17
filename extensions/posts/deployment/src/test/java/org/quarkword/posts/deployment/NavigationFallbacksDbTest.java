package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.NavigationFallbacks;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.runtime.PostLocks;

/**
 * The navigation menu WordPress falls back to: the newest published menu of the site, read as anyone may, and the
 * "Navigation" menu created once for a writer when there is none, also when several callers ask at the same moment.
 */
class NavigationFallbacksDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(NavigationFallbacksDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    NavigationFallbacks fallbacks;

    @Inject
    Posts posts;

    @Inject
    PostLocks locks;

    private PostId menu(SiteId site, UserId admin, String title, String status, String date) throws Exception {
        return Identities.onSite(
                        site,
                        Identities.user(admin),
                        () -> posts.create(PostChanges.builder()
                                .type("wp_navigation")
                                .title(title)
                                .status(status)
                                .content("<!-- wp:navigation-link {\"label\":\"" + title + "\"} /-->")
                                .dateGmt(Instant.parse(date))
                                .build()))
                .id();
    }

    private long menus(SiteId site) {
        return Jdbc.count(
                dataSource, "select count(*) from qw_post where site_id = ? and type = 'wp_navigation'", site.value());
    }

    @Test
    void newestPublishedWins() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
        assertThat(Identities.onSite(site, Identities.anonymous(), () -> fallbacks.mostRecentPublished()))
                .isEmpty();
        menu(site, admin, "Old", "publish", "2026-01-10T09:00:00Z");
        PostId newer = menu(site, admin, "New", "publish", "2026-02-10T09:00:00Z");
        // a newer draft and a newer private menu are never the fallback, even for their author
        menu(site, admin, "Draft", "draft", "2026-03-10T09:00:00Z");
        menu(site, admin, "Private", "private", "2026-03-11T09:00:00Z");
        // another site's newer menu is not this site's
        SiteId other = TestData.site(dataSource);
        TestData.member(dataSource, other, admin, "[\"administrator\"]");
        menu(other, admin, "Elsewhere", "publish", "2026-04-10T09:00:00Z");
        for (var identity : List.of(Identities.anonymous(), Identities.user(admin))) {
            Optional<PostSnapshot> found = Identities.onSite(site, identity, () -> fallbacks.mostRecentPublished());
            assertThat(found).map(PostSnapshot::id).contains(newer);
            assertThat(found).map(PostSnapshot::title).contains("New");
        }
        // two menus of one date: the higher id
        PostId tieLater = menu(site, admin, "Tie B", "publish", "2026-05-10T09:00:00Z");
        PostId tieEarlier = menu(site, admin, "Tie A", "publish", "2026-05-10T09:00:00Z");
        PostId higher = tieLater.value() > tieEarlier.value() ? tieLater : tieEarlier;
        assertThat(Identities.onSite(site, Identities.anonymous(), () -> fallbacks.mostRecentPublished()))
                .map(PostSnapshot::id)
                .contains(higher);
    }

    @Test
    void ensureCreatesOnce() throws Exception {
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        for (int round = 0; round < 3; round++) {
            SiteId site = TestData.site(dataSource);
            TestData.member(dataSource, site, admin, "[\"administrator\"]");
            List<Callable<Object>> callers = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                callers.add(() ->
                        Identities.onSite(site, Identities.user(admin), () -> fallbacks.ensure(Optional.of(admin))));
            }
            List<Object> results = Races.run(callers);
            assertThat(results).allSatisfy(result -> assertThat(result).isInstanceOf(PostSnapshot.class));
            assertThat(results)
                    .extracting(result -> ((PostSnapshot) result).id())
                    .containsOnly(((PostSnapshot) results.get(0)).id());
            assertThat(menus(site)).isEqualTo(1);
            PostSnapshot created = (PostSnapshot) results.get(0);
            assertThat(created.type()).isEqualTo("wp_navigation");
            assertThat(created.status()).isEqualTo("publish");
            assertThat(created.title()).isEqualTo("Navigation");
            assertThat(created.slug()).isEqualTo("navigation");
            assertThat(created.content()).isEqualTo("<!-- wp:page-list /-->");
            assertThat(created.author()).contains(admin);
        }
    }

    @Test
    void ensureKeepsAnExisting() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
        PostId existing = menu(site, admin, "Main", "publish", "2026-01-10T09:00:00Z");
        PostSnapshot answered =
                Identities.onSite(site, Identities.user(admin), () -> fallbacks.ensure(Optional.of(admin)));
        assertThat(answered.id()).isEqualTo(existing);
        assertThat(menus(site)).isEqualTo(1);
    }

    @Test
    void ensureMakesTheSlugUniquePastADraftAndHasNoAuthorWhenNoneIsGiven() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
        Identities.onSite(
                site,
                Identities.user(admin),
                () -> posts.create(PostChanges.builder()
                        .type("wp_navigation")
                        .title("Draft")
                        .status("draft")
                        .slug("navigation")
                        .build()));
        PostSnapshot created = Identities.onSite(site, Identities.system(), () -> fallbacks.ensure(Optional.empty()));
        assertThat(created.slug()).isEqualTo("navigation-2");
        assertThat(created.author()).isEmpty();
        assertThat(menus(site)).isEqualTo(2);
    }

    @Test
    void ensureRefusesWhoMayNotCreateMenusAndWritesNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId editor = TestData.memberOfMain(dataSource, "editor");
        TestData.member(dataSource, site, editor, "[\"editor\"]");
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
        // an editor may publish posts but not menus (edit_theme_options)
        assertThatThrownBy(() ->
                        Identities.onSite(site, Identities.user(editor), () -> fallbacks.ensure(Optional.of(editor))))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(
                        () -> Identities.onSite(site, Identities.anonymous(), () -> fallbacks.ensure(Optional.empty())))
                .isInstanceOf(UnauthorizedException.class);
        // an administrator giving the menu to the editor needs edit_others_posts of menus, which it holds
        PostSnapshot given =
                Identities.onSite(site, Identities.user(admin), () -> fallbacks.ensure(Optional.of(editor)));
        assertThat(given.author()).contains(editor);
        assertThat(menus(site)).isEqualTo(1);
    }

    @Test
    void aRefusedCallerNeverWaitsForTheSitesPostLock() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId editor = TestData.memberOfMain(dataSource, "editor");
        TestData.member(dataSource, site, editor, "[\"editor\"]");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            // another transaction holds the site's post lock, as a long post write does
            Future<Object> holder = pool.submit(() -> Identities.onSite(site, Identities.system(), () -> {
                locks.lock(site);
                held.countDown();
                return release.await(60, TimeUnit.SECONDS);
            }));
            assertThat(held.await(30, TimeUnit.SECONDS)).isTrue();
            // the editor may not create menus: refused before the lock, so at once
            Future<PostSnapshot> call = pool.submit(() ->
                    Identities.onSite(site, Identities.user(editor), () -> fallbacks.ensure(Optional.of(editor))));
            assertThatThrownBy(() -> call.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(ForbiddenException.class);
            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
        assertThat(menus(site)).isZero();
    }
}
