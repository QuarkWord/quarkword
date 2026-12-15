package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.front.runtime.FrontLinkBuilder;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.security.ProfileClaims;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfileCreated;
import org.quarkword.security.runtime.ProfileProvisioning;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * With the front module deployed, the posts module's {@code LinkBuilder} is the front one: links follow the permalink
 * structure, and a new post's guid is its pretty permalink when it is published.
 */
class FrontLinkBuilderDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            FrontApp.with(FrontLinkBuilderDbTest.class, BookType.class, GenreTaxonomy.class, TestClock.class);

    private static final String HOME = "http://wp.test";

    static SiteId site;
    static UserId alice;
    static TermId news;
    static TermId scifi;
    static PostId hello;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    LinkBuilder links;

    @Inject
    TestClock clock;

    @Inject
    ProfileProvisioning provisioning;

    @Inject
    Event<UserProfileCreated> profileCreated;

    @Inject
    Posts posts;

    @Inject
    PostRepository repository;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @Inject
    Terms terms;

    @Inject
    PostImports imports;

    @BeforeEach
    void cast() {
        if (site == null) {
            site = TestData.site(dataSource);
            alice = TestData.profile(dataSource, "alice", "alice-" + site.value());
            // capabilities are read on the main site for writes and on the bound site for object checks
            TestData.member(dataSource, TestData.MAIN, alice, "[\"editor\"]");
            TestData.member(dataSource, site, alice, "[\"editor\"]");
            news = TestData.term(dataSource, site, "category", "News", "news", null);
            scifi = TestData.term(dataSource, site, "genre", "Scifi", "scifi", null);
            hello = TestData.post(
                    dataSource, site, "post", "publish", "hello-world", alice, null, "2025-11-20T10:15:30Z", false);
        }
        TestData.textOption(dataSource, site, "home", HOME);
        TestData.textOption(dataSource, site, "siteurl", HOME);
        TestData.textOption(dataSource, site, "permalink_structure", "/%year%/%monthnum%/%day%/%postname%/");
    }

    private PostSnapshot snapshot(PostId post) {
        return repository.findPost(site, post).map(PostEntity::toSnapshot).orElseThrow();
    }

    @Test
    void theFrontBuilderReplacesThePlainOne() throws Exception {
        assertThat(links).isInstanceOf(FrontLinkBuilder.class);
        Identities.onSite(site, Identities.anonymous(), () -> {
            assertThat(links.home()).isEqualTo(HOME);
            assertThat(links.siteUrl()).isEqualTo(HOME);
            assertThat(links.admin("")).isEqualTo(HOME + "/wp-admin/");
            assertThat(links.rest("/wp/v2/posts")).isEqualTo(HOME + "/wp-json/wp/v2/posts");
            assertThat(links.post(snapshot(hello))).isEqualTo(HOME + "/2025/11/20/hello-world/");
            assertThat(links.postSample(snapshot(hello))).isEqualTo(HOME + "/2025/11/20/%postname%/");
            assertThat(links.term("category", news, "news")).isEqualTo(HOME + "/category/news/");
            assertThat(links.term("category", TermId.of(999999), "gone")).isEqualTo(HOME + "/?cat=999999");
            assertThat(links.term("genre", scifi, "scifi")).isEqualTo(HOME + "/genre/scifi/");
            assertThat(links.term("mood", TermId.of(999999), "gone")).isEqualTo(HOME + "/?taxonomy=mood&term=gone");
            assertThat(links.author(alice)).isEqualTo(HOME + "/author/alice-" + site.value() + "/");
            assertThat(links.author(UserId.of(999999))).isEqualTo(HOME + "/author/");
            assertThat(links.postTypeArchive("book")).contains(HOME + "/books/");
            assertThat(links.postTypeArchive("page")).isEmpty();
            assertThat(links.postFormat("aside")).isEqualTo(HOME + "/type/aside/");
            assertThat(links.date(2025, OptionalInt.of(3), OptionalInt.empty())).isEqualTo(HOME + "/2025/03/");
            assertThat(links.date(2025, OptionalInt.of(3), OptionalInt.of(7))).isEqualTo(HOME + "/2025/03/07/");
            assertThat(links.date(2025, OptionalInt.empty(), OptionalInt.empty()))
                    .isEqualTo(HOME + "/2025/");
            // php: the year as given, never padded; the month and day zeroised (a negative month stays as it is)
            assertThat(links.date(5, OptionalInt.empty(), OptionalInt.empty())).isEqualTo(HOME + "/5/");
            assertThat(links.date(25, OptionalInt.of(3), OptionalInt.of(5))).isEqualTo(HOME + "/25/03/05/");
            assertThat(links.date(999, OptionalInt.of(3), OptionalInt.empty())).isEqualTo(HOME + "/999/03/");
            assertThat(links.date(100, OptionalInt.of(3), OptionalInt.of(5))).isEqualTo(HOME + "/100/03/05/");
            assertThat(links.date(2025, OptionalInt.of(-3), OptionalInt.of(3))).isEqualTo(HOME + "/2025/-3/03/");
            // php: a year, month or day of 0 is today's in the site's time (here 2026-12-14); a negative year stays
            clock.set(Instant.parse("2026-12-14T14:40:00Z"));
            assertThat(links.date(0, OptionalInt.empty(), OptionalInt.empty())).isEqualTo(HOME + "/2026/");
            assertThat(links.date(0, OptionalInt.of(0), OptionalInt.empty())).isEqualTo(HOME + "/2026/12/");
            assertThat(links.date(2024, OptionalInt.of(0), OptionalInt.empty())).isEqualTo(HOME + "/2024/12/");
            assertThat(links.date(0, OptionalInt.of(0), OptionalInt.of(0))).isEqualTo(HOME + "/2026/12/14/");
            assertThat(links.date(2024, OptionalInt.of(3), OptionalInt.of(0))).isEqualTo(HOME + "/2024/03/14/");
            assertThat(links.date(0, OptionalInt.of(3), OptionalInt.of(5))).isEqualTo(HOME + "/2026/03/05/");
            assertThat(links.date(-5, OptionalInt.empty(), OptionalInt.empty())).isEqualTo(HOME + "/-5/");
            assertThat(links.search("java 21")).isEqualTo(HOME + "/search/java+21/");
            return null;
        });
        TestData.textOption(dataSource, site, "permalink_structure", "");
        Identities.onSite(site, Identities.anonymous(), () -> {
            assertThat(links.post(snapshot(hello))).isEqualTo(HOME + "/?p=" + hello.value());
            assertThat(links.term("genre", scifi, "scifi")).isEqualTo(HOME + "/?genre=scifi");
            assertThat(links.term("genre", TermId.of(999999), "gone")).isEqualTo(HOME + "/?genre=gone");
            assertThat(links.author(UserId.of(999999))).isEqualTo(HOME + "/?author=999999");
            assertThat(links.rest("/wp/v2/posts")).isEqualTo(HOME + "/index.php?rest_route=/wp/v2/posts");
            // php: plain date links write the year as given
            assertThat(links.date(25, OptionalInt.of(3), OptionalInt.of(5))).isEqualTo(HOME + "/?m=250305");
            assertThat(links.date(999, OptionalInt.of(3), OptionalInt.empty())).isEqualTo(HOME + "/?m=99903");
            assertThat(links.date(5, OptionalInt.empty(), OptionalInt.empty())).isEqualTo(HOME + "/?m=5");
            return null;
        });
    }

    @Test
    void aNewPostsGuidIsItsPermalink() throws Exception {
        List<PostSnapshot> created = Identities.onSite(
                site,
                Identities.user(alice),
                () -> List.of(
                        posts.create(PostChanges.builder()
                                .title("Hello")
                                .status("publish")
                                .date(LocalDateTime.of(2025, 11, 20, 10, 15, 30))
                                .build()),
                        posts.create(PostChanges.builder().title("Draft").build()),
                        posts.create(PostChanges.builder()
                                .type("page")
                                .title("About")
                                .status("publish")
                                .build()),
                        posts.create(PostChanges.builder()
                                .type("book")
                                .title("Dune")
                                .status("publish")
                                .build()),
                        posts.create(PostChanges.builder()
                                .type("book")
                                .title("Draft book")
                                .build())));
        assertThat(created.get(0).guid()).isEqualTo(HOME + "/2025/11/20/hello/");
        assertThat(created.get(1).guid())
                .isEqualTo(HOME + "/?p=" + created.get(1).id().value());
        assertThat(created.get(2).guid()).isEqualTo(HOME + "/about/");
        assertThat(created.get(3).guid()).isEqualTo(HOME + "/books/dune/");
        assertThat(created.get(4).guid())
                .isEqualTo(HOME + "/?post_type=book&p=" + created.get(4).id().value());
    }

    /**
     * A trail of links to every level of a deep category and page hierarchy, built in one request as breadcrumbs
     * build it: each level's parents are read once for the whole trail, so the statements grow with the depth, not
     * with its square (about 22,000 for these 120 levels when every link walked its own ancestors again).
     */
    @Test
    @Timeout(60)
    void aDeepTrailReadsEachLevelOnce() throws Exception {
        int depth = 120;
        List<TermId> categories = new ArrayList<>();
        List<PostId> pages = new ArrayList<>();
        TermId parentTerm = null;
        PostId parentPage = null;
        for (int i = 0; i < depth; i++) {
            parentTerm = TestData.term(dataSource, site, "category", "Trail " + i, "trail-" + i, parentTerm);
            categories.add(parentTerm);
            parentPage = TestData.post(
                    dataSource,
                    site,
                    "page",
                    "publish",
                    "level-" + i,
                    alice,
                    parentPage,
                    "2025-11-20T10:15:30Z",
                    false);
            pages.add(parentPage);
        }
        StringBuilder categoryPath = new StringBuilder(HOME + "/category");
        StringBuilder pagePath = new StringBuilder(HOME);
        for (int i = 0; i < depth; i++) {
            categoryPath.append("/trail-").append(i);
            pagePath.append("/level-").append(i);
        }
        Statistics statistics = statistics();
        Identities.onSite(site, Identities.anonymous(), () -> {
            List<PostSnapshot> snapshots = new ArrayList<>();
            pages.forEach(page -> snapshots.add(snapshot(page)));
            links.home();
            long before = statistics.getPrepareStatementCount();
            List<String> termLinks = new ArrayList<>();
            for (int i = 0; i < depth; i++) {
                termLinks.add(links.term("category", categories.get(i), "trail-" + i));
            }
            long termStatements = statistics.getPrepareStatementCount() - before;
            before = statistics.getPrepareStatementCount();
            List<String> pageLinks = new ArrayList<>();
            snapshots.forEach(page -> pageLinks.add(links.post(page)));
            long pageStatements = statistics.getPrepareStatementCount() - before;

            assertThat(termLinks.get(0)).isEqualTo(HOME + "/category/trail-0/");
            assertThat(termLinks.get(depth - 1)).isEqualTo(categoryPath + "/");
            assertThat(pageLinks.get(0)).isEqualTo(HOME + "/level-0/");
            assertThat(pageLinks.get(depth - 1)).isEqualTo(pagePath + "/");
            assertThat(termStatements)
                    .as("statements for %d category links", depth)
                    .isLessThanOrEqualTo(3L * depth + 50);
            assertThat(pageStatements).as("statements for %d page links", depth).isLessThanOrEqualTo(3L * depth + 50);
            return null;
        });
    }

    /**
     * Many children of one category, linked in one request as a post's terms are: the parent is read once, so each
     * link costs a read of its own term and nothing more.
     */
    @Test
    @Timeout(60)
    void manyTermLinksStayLinear() throws Exception {
        int count = 200;
        TermId parent = TestData.term(dataSource, site, "category", "Wide", "wide", null);
        List<TermId> children = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            children.add(TestData.term(dataSource, site, "category", "Wide " + i, "wide-" + i, parent));
        }
        Statistics statistics = statistics();
        Identities.onSite(site, Identities.anonymous(), () -> {
            links.home();
            long before = statistics.getPrepareStatementCount();
            List<String> built = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                built.add(links.term("category", children.get(i), "wide-" + i));
            }
            long statements = statistics.getPrepareStatementCount() - before;
            for (int i = 0; i < count; i++) {
                assertThat(built.get(i)).isEqualTo(HOME + "/category/wide/wide-" + i + "/");
            }
            assertThat(statements).as("statements for %d term links", count).isLessThanOrEqualTo(3L * count + 50);
            return null;
        });
    }

    /**
     * The terms, authors and categories links read are kept for the request, and a list primes them: a loop's term and
     * author links, and its posts' links under {@code %category%} or {@code %author%}, read the same few statements
     * for 5 posts as for 20 (php: WordPress's loop links read nothing per link; its archives list reads each post's
     * categories, 2 statements a post, and each author once). A write in the request is read again.
     */
    @Test
    @Timeout(60)
    void listsPrimeWhatTheirLinksRead() throws Exception {
        int count = 20;
        List<TermId> cats = new ArrayList<>();
        List<UserId> writers = new ArrayList<>();
        List<PostId> made = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            cats.add(TestData.term(dataSource, site, "category", "Primed " + i, "primed-" + i, null));
            UserId writer = TestData.profile(dataSource, "Writer " + i, "writer-" + i + "-" + site.value());
            writers.add(writer);
            PostId post = TestData.post(
                    dataSource,
                    site,
                    "post",
                    "publish",
                    "primed-post-" + i,
                    writer,
                    null,
                    "2025-10-01T10:00:00Z",
                    false);
            TestData.assign(dataSource, site, post, cats.get(i));
            made.add(post);
        }
        Statistics statistics = statistics();
        long[] termLinks = new long[2];
        long[] authorLinks = new long[2];
        long[] categoryLinks = new long[2];
        long[] authorPostLinks = new long[2];
        int[] sizes = {5, count};
        for (int round = 0; round < 2; round++) {
            int n = sizes[round];
            TestData.textOption(dataSource, site, "permalink_structure", "/%category%/%postname%/");
            int r = round;
            Identities.onSite(site, Identities.anonymous(), () -> {
                links.home();
                long before = statistics.getPrepareStatementCount();
                links.primeTerms("category", cats.subList(0, n));
                for (int i = 0; i < n; i++) {
                    assertThat(links.term("category", cats.get(i), "primed-" + i))
                            .isEqualTo(HOME + "/category/primed-" + i + "/");
                    // a second link of the same term reads nothing
                    links.term("category", cats.get(i), "primed-" + i);
                }
                termLinks[r] = statistics.getPrepareStatementCount() - before;
                before = statistics.getPrepareStatementCount();
                links.primeAuthors(writers.subList(0, n));
                for (int i = 0; i < n; i++) {
                    assertThat(links.author(writers.get(i)))
                            .isEqualTo(HOME + "/author/writer-" + i + "-" + site.value() + "/");
                }
                authorLinks[r] = statistics.getPrepareStatementCount() - before;
                return null;
            });
            Identities.onSite(site, Identities.anonymous(), () -> {
                links.home();
                links.post(snapshot(hello));
                List<PostSnapshot> listed =
                        made.subList(0, n).stream().map(id -> snapshot(id)).toList();
                long before = statistics.getPrepareStatementCount();
                links.primePosts(listed);
                for (int i = 0; i < n; i++) {
                    assertThat(links.post(listed.get(i))).isEqualTo(HOME + "/primed-" + i + "/primed-post-" + i + "/");
                }
                categoryLinks[r] = statistics.getPrepareStatementCount() - before;
                return null;
            });
            TestData.textOption(dataSource, site, "permalink_structure", "/%author%/%postname%/");
            Identities.onSite(site, Identities.anonymous(), () -> {
                links.home();
                links.post(snapshot(hello));
                List<PostSnapshot> listed =
                        made.subList(0, n).stream().map(id -> snapshot(id)).toList();
                long before = statistics.getPrepareStatementCount();
                links.primePosts(listed);
                for (int i = 0; i < n; i++) {
                    assertThat(links.post(listed.get(i)))
                            .isEqualTo(HOME + "/writer-" + i + "-" + site.value() + "/primed-post-" + i + "/");
                }
                authorPostLinks[r] = statistics.getPrepareStatementCount() - before;
                return null;
            });
        }
        assertThat(termLinks[0]).isPositive().isEqualTo(termLinks[1]);
        assertThat(authorLinks[0]).isPositive().isEqualTo(authorLinks[1]);
        assertThat(categoryLinks[0]).isPositive().isEqualTo(categoryLinks[1]);
        assertThat(authorPostLinks[0]).isPositive().isEqualTo(authorPostLinks[1]);
        // a post's new category, and a renamed category, are read again in the same request
        TestData.textOption(dataSource, site, "permalink_structure", "/%category%/%postname%/");
        Identities.onSite(site, Identities.user(alice), () -> {
            PostSnapshot first = snapshot(made.get(0));
            links.primePosts(List.of(first));
            links.primeTerms("category", List.of(cats.get(1)));
            assertThat(links.post(first)).isEqualTo(HOME + "/primed-0/primed-post-0/");
            assertThat(links.term("category", cats.get(1), "primed-1")).isEqualTo(HOME + "/category/primed-1/");
            terms.setPostTerms(made.get(0), "category", List.of(TermRef.id(cats.get(1))), false);
            assertThat(links.post(first)).isEqualTo(HOME + "/primed-1/primed-post-0/");
            terms.update(
                    cats.get(1),
                    "category",
                    TermChanges.builder().slug("renamed-1").build());
            assertThat(links.post(first)).isEqualTo(HOME + "/renamed-1/primed-post-0/");
            assertThat(links.term("category", cats.get(1), "primed-1")).isEqualTo(HOME + "/category/renamed-1/");
            return null;
        });
    }

    /** A post format's link leaves out every post-format- of its slug, as WordPress's does. */
    @Test
    void aProfileRenamedInTheRequestIsReadAgain() throws Exception {
        String u = Long.toString(System.nanoTime(), 36);
        UserProfile boot = provisioning.provisionBootstrap(new ProfileClaims(
                "boot-" + u, Optional.of("boot-old-" + u), Optional.empty(), Optional.empty(), Optional.empty()));
        TestData.textOption(dataSource, site, "permalink_structure", "/%postname%/");
        Statistics statistics = statistics();
        long[] reads = new long[2];
        List<String> seen = Identities.onSite(site, Identities.anonymous(), () -> {
            List<String> out = new ArrayList<>();
            out.add(links.author(boot.id()));
            // the profile is kept: marking it for a list reads nothing more
            long before = statistics.getPrepareStatementCount();
            links.primeAuthors(List.of(boot.id()));
            links.author(boot.id());
            reads[0] = statistics.getPrepareStatementCount() - before;
            // its first login names the bootstrap's profile from the token, which forgets the kept profile
            out.add(provisioning
                    .provision(
                            new ProfileClaims(
                                    "boot-" + u,
                                    Optional.of("boot-new-" + u),
                                    Optional.empty(),
                                    Optional.empty(),
                                    Optional.empty()),
                            true)
                    .nicename());
            before = statistics.getPrepareStatementCount();
            links.primeAuthors(List.of(boot.id()));
            links.author(boot.id());
            reads[1] = statistics.getPrepareStatementCount() - before;
            return out;
        });
        assertThat(seen).containsExactly(HOME + "/author/boot-old-" + u + "/", "boot-new-" + u);
        assertThat(reads[0]).isZero();
        // php: get_author_posts_url after wp_update_user changed the nicename in the request reads the profile again
        assertThat(reads[1]).isPositive();
        // and a later request links the new nicename
        assertThat(Identities.onSite(site, Identities.anonymous(), () -> links.author(boot.id())))
                .isEqualTo(HOME + "/author/boot-new-" + u + "/");
    }

    /** An author a link found missing is read again once a profile is made for it in the same request. */
    @Test
    void aProfileMadeInTheRequestIsReadAgain() throws Exception {
        UserId missing = UserId.of(987_654_321L);
        Statistics statistics = statistics();
        long[] reads = new long[2];
        Identities.onSite(site, Identities.anonymous(), () -> {
            links.author(missing);
            // the missing profile is kept: a second link reads nothing
            long before = statistics.getPrepareStatementCount();
            links.author(missing);
            reads[0] = statistics.getPrepareStatementCount() - before;
            // a profile made with that id forgets it
            profileCreated.fire(new UserProfileCreated(
                    Instant.EPOCH,
                    new UserProfile(
                            missing,
                            "made-" + missing.value(),
                            "Made",
                            "made",
                            Optional.empty(),
                            Optional.empty(),
                            Instant.EPOCH,
                            Optional.empty())));
            before = statistics.getPrepareStatementCount();
            links.author(missing);
            reads[1] = statistics.getPrepareStatementCount() - before;
            return null;
        });
        assertThat(reads[0]).isZero();
        assertThat(reads[1]).isPositive();
    }

    @Test
    void aFormatLinkDropsEveryPrefix() throws Exception {
        TermId odd = TestData.term(dataSource, site, "post_format", "Odd", "x-post-format-y", null);
        Identities.onSite(site, Identities.anonymous(), () -> {
            assertThat(links.term("post_format", odd, "x-post-format-y")).isEqualTo(HOME + "/type/x-y/");
            assertThat(links.term("post_format", TermId.of(999999), "x-post-format-y"))
                    .isEqualTo(HOME + "/?post_format=x-y");
            return null;
        });
    }

    /** A link built after a term's parent changed in the same request follows the change. */
    @Test
    void aChangedParentIsReadAgain() throws Exception {
        TermId top = TestData.term(dataSource, site, "category", "Top", "top", null);
        TermId other = TestData.term(dataSource, site, "category", "Other", "other", null);
        TermId leaf = TestData.term(dataSource, site, "category", "Leaf", "leaf", top);
        Identities.onSite(site, Identities.user(alice), () -> {
            assertThat(links.term("category", leaf, "leaf")).isEqualTo(HOME + "/category/top/leaf/");
            terms.update(
                    leaf,
                    "category",
                    TermChanges.builder().parent(other.value()).build());
            assertThat(links.term("category", leaf, "leaf")).isEqualTo(HOME + "/category/other/leaf/");
            return null;
        });
    }

    /**
     * A link built after an import re-parented one of the page's ancestors in the same request follows the change, as
     * does one built after an ancestor that is an attachment was edited: neither write is a post save.
     */
    @Test
    void anImportedParentAndAnEditedAttachmentAreReadAgain() throws Exception {
        UserId admin = TestData.profile(dataSource, "importer", "importer-" + site.value());
        TestData.member(dataSource, TestData.MAIN, admin, "[\"administrator\"]");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
        String date = "2025-11-20T10:15:30Z";
        PostId first = TestData.post(dataSource, site, "page", "publish", "first", alice, null, date, false);
        PostId second = TestData.post(dataSource, site, "page", "publish", "second", alice, null, date, false);
        PostId middle = TestData.post(dataSource, site, "page", "publish", "middle", alice, first, date, false);
        PostId leaf = TestData.post(dataSource, site, "page", "publish", "leaf", alice, middle, date, false);
        Identities.onSite(site, Identities.user(admin), () -> {
            assertThat(links.post(snapshot(leaf))).isEqualTo(HOME + "/first/middle/leaf/");
            imports.setParent(middle, second);
            assertThat(links.post(snapshot(leaf))).isEqualTo(HOME + "/second/middle/leaf/");
            return null;
        });

        PostId file = TestData.post(dataSource, site, "attachment", "inherit", "file", alice, null, date, false);
        PostId under = TestData.post(dataSource, site, "page", "publish", "under", alice, file, date, false);
        Identities.onSite(site, Identities.user(admin), () -> {
            assertThat(links.post(snapshot(under))).isEqualTo(HOME + "/file/under/");
            posts.update(file, PostChanges.builder().slug("renamed").build());
            assertThat(links.post(snapshot(under))).isEqualTo(HOME + "/renamed/under/");
            return null;
        });
    }

    /** The persistence unit's statistics, switched on. */
    private Statistics statistics() {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        return statistics;
    }
}
