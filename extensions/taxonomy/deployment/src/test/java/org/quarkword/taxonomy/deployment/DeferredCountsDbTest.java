package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.TermCounting;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * Term counting deferred for the work of one thread, as WordPress's {@code wp_defer_term_counting} defers it during an
 * import, and the recount that follows.
 */
class DeferredCountsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(DeferredCountsDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    TermCounting counting;

    @Inject
    Terms terms;

    @Inject
    Posts posts;

    private SiteId site;
    private SecurityIdentity admin;

    @BeforeEach
    void newSite() {
        site = TestData.site(dataSource);
        var user = TestData.profile(dataSource, "admin");
        TestData.member(dataSource, site, user, "[\"administrator\"]");
        admin = Identities.user(user);
    }

    private <T> T asAdmin(Callable<T> work) throws Exception {
        return Identities.onSite(site, admin, work);
    }

    private long count(TermId term) {
        return Jdbc.count(dataSource, "select count from qw_term where id = ?", term.value());
    }

    private void tag(PostId post, TermId... tags) throws Exception {
        asAdmin(() -> terms.setPostTerms(
                post, "post_tag", List.of(tags).stream().map(TermRef::id).toList(), true));
    }

    private void recount(TermId... ids) throws Exception {
        asAdmin(() -> {
            counting.recount(site, List.of(ids));
            return null;
        });
    }

    @Test
    void assignmentsInsideDeferredDoNotRecount() throws Exception {
        PostId post = TestData.post(dataSource, site, "post", "publish", "p", "P");
        TermId t = TestData.term(dataSource, site, "post_tag", "t", "t", null);
        asAdmin(() -> counting.deferred(() -> terms.setPostTerms(post, "post_tag", List.of(TermRef.id(t)), false)));
        assertThat(count(t)).isZero();
        recount(t);
        assertThat(count(t)).isEqualTo(1);
    }

    @Test
    void outsideDeferredCountsAsBefore() throws Exception {
        PostId post = TestData.post(dataSource, site, "post", "publish", "p", "P");
        TermId t = TestData.term(dataSource, site, "post_tag", "t", "t", null);
        asAdmin(() -> terms.setPostTerms(post, "post_tag", List.of(TermRef.id(t)), false));
        assertThat(count(t)).isEqualTo(1);
        // on the thread the deferral ran on, a later removal counts again
        asAdmin(() -> {
            counting.deferred(() -> "nothing");
            return terms.removePostTerms(post, "post_tag", List.of(TermRef.id(t)));
        });
        assertThat(count(t)).isZero();
    }

    @Test
    void removalsStatusChangesDefaultTermsAndDeletesInsideDeferredDoNotRecount() throws Exception {
        TermId removed = TestData.term(dataSource, site, "post_tag", "removed", "removed", null);
        TermId published = TestData.term(dataSource, site, "post_tag", "published", "published", null);
        TermId deleted = TestData.term(dataSource, site, "post_tag", "deleted", "deleted", null);
        TermId uncategorized = TestData.defaultCategory(dataSource, site);
        PostId first = TestData.post(dataSource, site, "post", "publish", "first", "First");
        PostId draft = TestData.post(dataSource, site, "post", "draft", "draft", "Draft");
        PostId gone = TestData.post(dataSource, site, "post", "publish", "gone", "Gone");
        tag(first, removed);
        tag(draft, published);
        tag(gone, deleted);
        assertThat(List.of(count(removed), count(published), count(deleted))).containsExactly(1L, 0L, 1L);
        long defaultCount = count(uncategorized);
        asAdmin(() -> counting.deferred(() -> {
            terms.removePostTerms(first, "post_tag", List.of(TermRef.id(removed)));
            // publishing gives the draft the default category and moves it into a counted status
            posts.update(draft, PostChanges.builder().status("publish").build());
            posts.delete(gone, true);
            return null;
        }));
        assertThat(List.of(count(removed), count(published), count(deleted))).containsExactly(1L, 0L, 1L);
        assertThat(count(uncategorized)).isEqualTo(defaultCount);
        recount(removed, published, deleted, uncategorized);
        assertThat(List.of(count(removed), count(published), count(deleted))).containsExactly(0L, 1L, 0L);
        assertThat(count(uncategorized)).isEqualTo(defaultCount + 1);
    }

    @Test
    void theDeferralBelongsToItsThreadAndEndsWithItsWork() throws Exception {
        PostId post = TestData.post(dataSource, site, "post", "publish", "p", "P");
        TermId t = TestData.term(dataSource, site, "post_tag", "t", "t", null);
        // every check runs in one scope call, so on the thread that deferred
        asAdmin(() -> {
            assertThat(counting.active()).isFalse();
            counting.deferred(() -> {
                assertThat(counting.active()).isTrue();
                // nested deferrals keep the outer one
                counting.deferred(() -> null);
                assertThat(counting.active()).isTrue();
                boolean elsewhere = CompletableFuture.supplyAsync(counting::active)
                        .orTimeout(10, TimeUnit.SECONDS)
                        .join();
                assertThat(elsewhere).isFalse();
                return null;
            });
            assertThat(counting.active()).isFalse();
            assertThatThrownBy(() -> counting.deferred(() -> {
                        throw new IllegalStateException("work failed");
                    }))
                    .hasMessage("work failed");
            assertThat(counting.active()).isFalse();
            return terms.setPostTerms(post, "post_tag", List.of(TermRef.id(t)), false);
        });
        assertThat(count(t)).isEqualTo(1);
    }

    @Test
    void deferringAndRecountingNeedTheImportCapability() throws Exception {
        var user = TestData.profile(dataSource, "editor");
        TestData.member(dataSource, site, user, "[\"editor\"]");
        SecurityIdentity editor = Identities.user(user);
        TermId t = TestData.term(dataSource, site, "post_tag", "t", "t", null);
        assertThatThrownBy(() -> Identities.onSite(site, editor, () -> counting.deferred(() -> null)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> Identities.onSite(site, editor, () -> {
                    counting.recount(site, List.of(t));
                    return null;
                }))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void assignedGivesTheTermsOfThePostsInEveryTaxonomyEachOnce() throws Exception {
        PostId one = TestData.post(dataSource, site, "post", "publish", "one", "One");
        PostId two = TestData.post(dataSource, site, "post", "draft", "two", "Two");
        PostId bare = TestData.post(dataSource, site, "post", "publish", "bare", "Bare");
        PostId elsewhere = TestData.post(dataSource, site, "post", "publish", "elsewhere", "Elsewhere");
        TermId tag = TestData.term(dataSource, site, "post_tag", "t", "t", null);
        TermId shared = TestData.term(dataSource, site, "post_tag", "shared", "shared", null);
        TermId category = TestData.term(dataSource, site, "category", "c", "c", null);
        TermId other = TestData.term(dataSource, site, "post_tag", "other", "other", null);
        TestData.assign(dataSource, site, one, tag);
        TestData.assign(dataSource, site, one, shared);
        TestData.assign(dataSource, site, two, shared);
        TestData.assign(dataSource, site, two, category);
        TestData.assign(dataSource, site, elsewhere, other);

        // by ascending id, a term two of the posts are in once, a draft's terms too, nothing of a post not asked for
        List<TermId> ascending = new java.util.ArrayList<>(List.of(tag, shared, category));
        ascending.sort(java.util.Comparator.comparingLong(TermId::value));
        assertThat(asAdmin(() -> counting.assigned(site, List.of(two, one, bare, one))))
                .containsExactlyElementsOf(ascending);
        assertThat(asAdmin(() -> counting.assigned(site, List.of(bare)))).isEmpty();
        assertThat(asAdmin(() -> counting.assigned(site, List.of()))).isEmpty();
        // more posts than one query names, most of them posts the site does not have
        List<PostId> many = new java.util.ArrayList<>();
        for (long id = 1; id <= 2_500; id++) {
            many.add(PostId.of(9_000_000 + id));
        }
        many.add(1_700, elsewhere);
        many.add(one);
        List<TermId> ofMany = new java.util.ArrayList<>(List.of(tag, shared, other));
        ofMany.sort(java.util.Comparator.comparingLong(TermId::value));
        assertThat(asAdmin(() -> counting.assigned(site, many))).containsExactlyElementsOf(ofMany);
    }

    @Test
    void assignedReadsItsOwnSiteAndNeedsTheImportCapability() throws Exception {
        PostId post = TestData.post(dataSource, site, "post", "publish", "p", "P");
        TermId tag = TestData.term(dataSource, site, "post_tag", "t", "t", null);
        TestData.assign(dataSource, site, post, tag);
        SiteId other = TestData.site(dataSource);
        PostId theirs = TestData.post(dataSource, other, "post", "publish", "theirs", "Theirs");
        TermId theirTag = TestData.term(dataSource, other, "post_tag", "t", "t", null);
        TestData.assign(dataSource, other, theirs, theirTag);

        // another site's post gives nothing, and another site cannot be asked for
        assertThat(asAdmin(() -> counting.assigned(site, List.of(post, theirs))))
                .containsExactly(tag);
        assertThatThrownBy(() -> asAdmin(() -> counting.assigned(other, List.of(theirs))))
                .isInstanceOf(IllegalArgumentException.class);
        var user = TestData.profile(dataSource, "editor");
        TestData.member(dataSource, site, user, "[\"editor\"]");
        assertThatThrownBy(() ->
                        Identities.onSite(site, Identities.user(user), () -> counting.assigned(site, List.of(post))))
                .isInstanceOf(ForbiddenException.class);
        // the system has every capability
        assertThat(Identities.onSite(site, Identities.system(), () -> counting.assigned(site, List.of(post))))
                .containsExactly(tag);
    }

    @Test
    void recountRefusesAnotherSite() throws Exception {
        SiteId other = TestData.site(dataSource);
        TermId t = TestData.term(dataSource, other, "post_tag", "t", "t", null);
        assertThatThrownBy(() -> asAdmin(() -> {
                    counting.recount(other, List.of(t));
                    return null;
                }))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
