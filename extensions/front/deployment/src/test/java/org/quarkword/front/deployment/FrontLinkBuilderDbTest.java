package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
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
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.Terms;

/**
 * With the front module deployed, the posts module's {@code LinkBuilder} is the front one: links follow the permalink
 * structure, and a new post's guid is its pretty permalink when it is published.
 */
class FrontLinkBuilderDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            FrontApp.with(FrontLinkBuilderDbTest.class, BookType.class, GenreTaxonomy.class);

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

    /** A post format's link leaves out every post-format- of its slug, as WordPress's does. */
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
