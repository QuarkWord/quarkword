package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.runtime.TermRepository;

/** The terms of many posts read at once: the same terms as one post at a time, for the posts the caller may read. */
@SiteScopedNativeSql
class TermsBatchDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(TermsBatchDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Terms terms;

    @Inject
    TermRepository termRows;

    private SiteId site;

    @BeforeEach
    void newSite() {
        site = TestData.site(dataSource);
    }

    private PostId post(String status, String slug) {
        return TestData.post(dataSource, site, "post", status, slug, slug);
    }

    private TermId term(String taxonomy, String name, String slug) {
        return TestData.term(dataSource, site, taxonomy, name, slug, null);
    }

    private static List<String> slugs(List<TermSnapshot> terms) {
        return terms.stream().map(TermSnapshot::slug).toList();
    }

    @Test
    void sameAsOnePostAtATime() throws Exception {
        // names whose order differs from the order the terms were written in, and from their case
        TermId zulu = term("category", "Zulu", "zulu");
        TermId beta = term("category", "beta", "beta");
        TermId alpha = term("category", "Alpha", "alpha");
        TermId launch = term("post_tag", "launch", "launch");
        TermId big = term("post_tag", "Big", "big");
        TermId aside = term("post_format", "post-format-aside", "post-format-aside");
        TermId gallery = term("post_format", "post-format-gallery", "post-format-gallery");
        TermId uncategorized = TestData.defaultCategory(dataSource, site);

        PostId alphaPost = post("publish", "alpha");
        PostId bravo = post("publish", "bravo");
        PostId charlie = post("publish", "charlie");
        PostId delta = post("publish", "delta");
        PostId echo = post("private", "echo");
        PostId page = TestData.post(dataSource, site, "page", "publish", "page", "page");
        for (TermId term : List.of(zulu, beta, alpha, launch, big, aside)) {
            TestData.assign(dataSource, site, alphaPost, term);
        }
        TestData.assign(dataSource, site, bravo, uncategorized);
        TestData.assign(dataSource, site, bravo, big);
        TestData.assign(dataSource, site, charlie, beta);
        TestData.assign(dataSource, site, charlie, gallery);
        TestData.assign(dataSource, site, echo, zulu);
        TestData.assign(dataSource, site, echo, alpha);
        TestData.assign(dataSource, site, echo, launch);

        List<PostId> all = List.of(alphaPost, bravo, charlie, delta, echo, page, bravo);
        Map<String, Map<String, List<String>>> expected = Map.of(
                "category",
                        Map.of(
                                "alpha", List.of("alpha", "beta", "zulu"),
                                "bravo", List.of("uncategorized"),
                                "charlie", List.of("beta"),
                                "delta", List.of(),
                                "echo", List.of("alpha", "zulu"),
                                "page", List.of()),
                "post_tag",
                        Map.of(
                                "alpha", List.of("big", "launch"),
                                "bravo", List.of("big"),
                                "charlie", List.of(),
                                "delta", List.of(),
                                "echo", List.of("launch"),
                                "page", List.of()),
                "post_format",
                        Map.of(
                                "alpha", List.of("post-format-aside"),
                                "bravo", List.of(),
                                "charlie", List.of("post-format-gallery"),
                                "delta", List.of(),
                                "echo", List.of(),
                                "page", List.of()));
        Map<PostId, String> names = Map.of(
                alphaPost, "alpha", bravo, "bravo", charlie, "charlie", delta, "delta", echo, "echo", page, "page");

        for (String taxonomy : List.of("category", "post_tag", "post_format")) {
            Map<PostId, List<TermSnapshot>> batch =
                    Identities.onSite(site, Identities.system(), () -> terms.postTerms(all, taxonomy));
            assertThat(batch.keySet()).containsExactly(alphaPost, bravo, charlie, delta, echo, page);
            for (PostId post : names.keySet()) {
                List<TermSnapshot> one =
                        Identities.onSite(site, Identities.system(), () -> terms.postTerms(post, taxonomy));
                assertThat(batch.get(post))
                        .as(taxonomy + " of " + names.get(post))
                        .isEqualTo(one);
                assertThat(slugs(batch.get(post)))
                        .as(taxonomy + " of " + names.get(post))
                        .isEqualTo(expected.get(taxonomy).get(names.get(post)));
            }
        }
    }

    @Test
    void trashedPostsAndInheritingAttachmentsAreCheckedAsOneAtATime() throws Exception {
        // the batch read checks trashed posts by their status before trashing, and attachments by their parent's
        TermId news = term("category", "News", "news");
        UserId author = TestData.profile(dataSource, "author");
        TestData.member(dataSource, site, author, "[\"author\"]");
        PostId fromPublish = trashed("publish", "from-publish");
        PostId fromPrivate = trashed("private", "from-private");
        // a contributor's own posts trashed after they were published and while they were drafts
        UserId contributor = TestData.profile(dataSource, "contributor");
        TestData.member(dataSource, site, contributor, "[\"contributor\"]");
        PostId contributed = trashed("publish", "contributed");
        Jdbc.update(
                dataSource, "update qw_post set author_id = ? where id = ?", contributor.value(), contributed.value());
        TestData.assign(dataSource, site, contributed, news);
        PostId contributedDraft = trashed("draft", "contributed-draft");
        Jdbc.update(
                dataSource,
                "update qw_post set author_id = ? where id = ?",
                contributor.value(),
                contributedDraft.value());
        TestData.assign(dataSource, site, contributedDraft, news);
        PostId published = post("publish", "parent-published");
        PostId hidden = post("private", "parent-private");
        PostId binned = trashed("publish", "parent-trashed");
        PostId underPublished = attachment(published, "under-published");
        PostId underPrivate = attachment(hidden, "under-private");
        PostId underTrashed = attachment(binned, "under-trashed");
        List<PostId> asked = List.of(fromPublish, fromPrivate, underPublished, underPrivate, underTrashed);
        for (PostId post : List.of(fromPublish, fromPrivate, published, hidden, binned)) {
            Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", author.value(), post.value());
        }
        for (PostId post : asked) {
            Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", author.value(), post.value());
            TestData.assign(dataSource, site, post, news);
        }
        List<List<PostId>> readable = new ArrayList<>();
        List<PostId> contributorAsked = new ArrayList<>(asked);
        contributorAsked.add(contributed);
        contributorAsked.add(contributedDraft);
        for (var viewer : List.of(Identities.anonymous(), Identities.user(author), Identities.user(contributor))) {
            List<PostId> each = viewer.isAnonymous() || readable.size() < 2 ? asked : contributorAsked;
            List<PostId> read = new ArrayList<>();
            readable.add(read);
            Map<PostId, List<TermSnapshot>> batch =
                    Identities.onSite(site, viewer, () -> terms.postTerms(each, "category"));
            for (PostId post : each) {
                List<TermSnapshot> one;
                try {
                    one = Identities.onSite(site, viewer, () -> terms.postTerms(post, "category"));
                } catch (io.quarkus.security.UnauthorizedException | io.quarkus.security.ForbiddenException e) {
                    one = null;
                }
                assertThat(batch.get(post))
                        .as("%s for viewer %d", post, readable.size())
                        .isEqualTo(one);
                if (one != null) {
                    read.add(post);
                }
            }
        }
        // the visitor reads the attachments whose parent is published, or was before it was trashed; the author
        // reads every one of them
        assertThat(readable.get(0)).containsExactly(underPublished, underTrashed);
        assertThat(readable.get(1)).containsExactlyElementsOf(asked);
        // the contributor reads the published attachments and its own trashed posts, whatever their status before
        assertThat(readable.get(2)).containsExactly(underPublished, underTrashed, contributed, contributedDraft);
    }

    /** A post trashed from {@code before}, as WordPress records it. */
    private PostId trashed(String before, String slug) {
        PostId post = post("trash", slug);
        Jdbc.update(
                dataSource,
                "update qw_post set meta = " + TestDb.json() + " where id = ?",
                "{\"_wp_trash_meta_status\":[\"" + before + "\"]}",
                post.value());
        return post;
    }

    /** An attachment of {@code parent} that inherits its status. */
    private PostId attachment(PostId parent, String slug) {
        PostId post = TestData.post(dataSource, site, "attachment", "inherit", slug, slug);
        Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", parent.value(), post.value());
        return post;
    }

    @Test
    void unreadableAndForeignPostsAreAbsent() throws Exception {
        TermId news = term("category", "News", "news");
        UserId author = TestData.profile(dataSource, "author");
        TestData.member(dataSource, site, author, "[\"author\"]");
        UserId other = TestData.profile(dataSource, "author");
        TestData.member(dataSource, site, other, "[\"author\"]");

        PostId published = post("publish", "published");
        PostId draft = post("draft", "draft");
        PostId ownPrivate = post("private", "own-private");
        PostId othersPrivate = post("private", "others-private");
        Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", author.value(), ownPrivate.value());
        Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", other.value(), othersPrivate.value());
        for (PostId post : List.of(published, draft, ownPrivate, othersPrivate)) {
            TestData.assign(dataSource, site, post, news);
        }
        SiteId otherSite = TestData.site(dataSource);
        TermId foreignTerm = TestData.term(dataSource, otherSite, "category", "Foreign", "foreign", null);
        PostId foreign = TestData.post(dataSource, otherSite, "post", "publish", "foreign", "foreign");
        TestData.assign(dataSource, otherSite, foreign, foreignTerm);
        PostId missing = PostId.of(999_999);

        List<PostId> asked = List.of(missing, draft, published, foreign, othersPrivate, ownPrivate);

        Map<PostId, List<TermSnapshot>> visitor =
                Identities.onSite(site, Identities.anonymous(), () -> terms.postTerms(asked, "category"));
        assertThat(visitor.keySet()).containsExactly(published);
        assertThat(slugs(visitor.get(published))).containsExactly("news");

        Map<PostId, List<TermSnapshot>> asAuthor =
                Identities.onSite(site, Identities.user(author), () -> terms.postTerms(asked, "category"));
        assertThat(asAuthor.keySet()).containsExactly(published, ownPrivate);
        assertThat(slugs(asAuthor.get(ownPrivate))).containsExactly("news");

        assertThat(Identities.onSite(site, Identities.anonymous(), () -> terms.postTerms(List.of(), "category")))
                .isEmpty();
    }

    @Test
    void statementsPerThousand() throws Exception {
        TermId news = term("category", "News", "news");
        TermId sport = term("category", "Sport", "sport");
        List<PostId> many = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement(
                        "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at,"
                                + " modified_at, comment_status, ping_status, guid) values (?, 'post', 'publish', ?,"
                                + " ?, '', '', " + TestDb.now() + ", " + TestDb.now() + ", 'open', 'open', ?)")) {
            String run = UUID.randomUUID().toString();
            for (int i = 0; i < 2500; i++) {
                insert.setLong(1, site.value());
                insert.setString(2, "many-" + i);
                insert.setString(3, "many-" + i);
                insert.setString(4, "guid-" + run + "-" + i);
                insert.addBatch();
            }
            insert.executeBatch();
        }
        Jdbc.strings(
                        dataSource,
                        "select id from qw_post where site_id = ? and slug like 'many-%' order by id",
                        site.value())
                .forEach(id -> many.add(PostId.of(Long.parseLong(id))));
        assertThat(many).hasSize(2500);
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement(
                        "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)")) {
            for (int i = 0; i < many.size(); i++) {
                insert.setLong(1, site.value());
                insert.setLong(2, many.get(i).value());
                insert.setLong(3, (i % 2 == 0 ? news : sport).value());
                insert.addBatch();
            }
            insert.executeBatch();
        }

        Statistics statistics = termRows.getSession().getSessionFactory().getStatistics();
        statistics.setStatisticsEnabled(true);
        Map<PostId, List<TermSnapshot>> read;
        long statements;
        try {
            read = Identities.onSite(site, Identities.anonymous(), () -> {
                statistics.clear();
                return terms.postTerms(many, "category");
            });
            statements = statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
        assertThat(read).hasSize(2500);
        assertThat(slugs(read.get(many.get(0)))).containsExactly("news");
        assertThat(slugs(read.get(many.get(2499)))).containsExactly("sport");
        // three reads of the posts and three of their terms, one each per 1,000 posts, and a few for the caller
        assertThat(statements).isBetween(6L, 10L);
    }
}
