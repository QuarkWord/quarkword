package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The statements an archives list of posts runs under a permalink structure that names each post's category: the list
 * primes its links, so the front end's link builder reads the listed posts' categories at once and the list costs the
 * same statements for 5 posts as for 15. WordPress reads them per post (php: 2 statements a post under
 * {@code %category%}, as its archives query fills no term cache).
 */
@QuarkusTest
class ArchivesPermalinkStatementsDbTest {

    private static final SiteId MAIN = SiteId.of(1);

    private static final String LIST =
            "<!-- wp:archives {\"type\":\"postbypost\"} /--><!-- wp:archives {\"type\":\"alpha\"} /-->";

    @Inject
    Posts posts;

    @Inject
    Terms terms;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SiteContext site;

    @Inject
    SystemIdentity system;

    @Inject
    Pipeline pipeline;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @Test
    void theListReadsItsPostsCategoriesAtOnce() throws Exception {
        List<PostSnapshot> made = new ArrayList<>();
        Optional<JsonNode> structure = sites.call(MAIN, () -> site.options().get("permalink_structure"));
        TermSnapshot category = sites.call(
                MAIN,
                () -> system.call(() -> terms.create(
                        "category", TermChanges.builder().name("Archived links").build())));
        try {
            sites.call(
                    MAIN,
                    () -> system.call(
                            () -> options.set("permalink_structure", TextNode.valueOf("/%category%/%postname%/"))));
            write(made, category, 0, 5);
            render(LIST);
            long five = statements(LIST);
            String loopFive = loop(category, 5);
            render(loopFive);
            long loopFiveStatements = statements(loopFive);
            write(made, category, 5, 15);
            render(LIST);
            long fifteen = statements(LIST);
            String loopFifteen = loop(category, 15);
            render(loopFifteen);
            long loopFifteenStatements = statements(loopFifteen);
            String html = render(LIST);
            String loopHtml = render(loopFifteen);
            assertThat(html).contains("/archived-links/archived-link-14/'>Archived link 14</a>");
            assertThat(count(html, "/archived-links/archived-link-14/")).isEqualTo(2);
            // ten more posts in both lists read nothing more (before the lists primed their links: 2 statements a post
            // and list)
            assertThat(fifteen).isPositive().isEqualTo(five);
            // a post template of the category's posts, each with its own tag, linking titles, categories and tags:
            // its links read the categories and tags once for the list (php: WordPress's loop links read nothing)
            assertThat(loopHtml)
                    .contains("/archived-links/archived-link-14/\" target=\"_self\" >Archived link 14</a>")
                    .contains("/tag/archived-tag-14/\" rel=\"tag\">Archived tag 14</a>")
                    .contains("/category/archived-links/\" rel=\"tag\">Archived links</a>");
            assertThat(loopFifteenStatements).isPositive().isEqualTo(loopFiveStatements);
        } finally {
            sites.call(
                    MAIN,
                    () -> system.call(() -> {
                        for (PostSnapshot post : made) {
                            posts.delete(post.id(), true);
                        }
                        for (TermSnapshot tag : tags) {
                            terms.delete(tag.id(), "post_tag");
                        }
                        terms.delete(category.id(), "category");
                        if (structure.isPresent()) {
                            options.set("permalink_structure", structure.get());
                        } else {
                            options.delete("permalink_structure");
                        }
                        return null;
                    }));
        }
    }

    /** Posts {@code Archived link <from>} to {@code <to - 1>} in {@code category}. */
    private void write(List<PostSnapshot> made, TermSnapshot category, int from, int to) throws Exception {
        for (int i = from; i < to; i++) {
            int n = i;
            PostSnapshot post = sites.call(
                    MAIN,
                    () -> system.call(() -> posts.create(PostChanges.builder()
                            .title("Archived link " + n)
                            .slug("archived-link-" + n)
                            .content("x")
                            .status("publish")
                            .dateGmt(Instant.parse("2019-02-01T10:00:00Z").plusSeconds(60L * n))
                            .build())));
            made.add(post);
            TermSnapshot tag = sites.call(
                    MAIN,
                    () -> system.call(() -> terms.create(
                            "post_tag",
                            TermChanges.builder()
                                    .name("Archived tag " + n)
                                    .slug("archived-tag-" + n)
                                    .build())));
            tags.add(tag);
            sites.call(
                    MAIN,
                    () -> system.call(() -> {
                        terms.setPostTerms(post.id(), "category", List.of(TermRef.id(category.id())), false);
                        return terms.setPostTerms(post.id(), "post_tag", List.of(TermRef.id(tag.id())), false);
                    }));
        }
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    /** The tags the posts were given, one each. */
    private final List<TermSnapshot> tags = new ArrayList<>();

    /** A Query block of the category's {@code size} newest posts: titles, categories and tags, all linked. */
    private static String loop(TermSnapshot category, int size) {
        return "<!-- wp:query {\"queryId\":7,\"query\":{\"perPage\":" + size + ",\"pages\":0,\"offset\":0,"
                + "\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\","
                + "\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false,\"taxQuery\":{\"category\":["
                + category.id().value() + "]}}} --><div class=\"wp-block-query\"><!-- wp:post-template -->"
                + "<!-- wp:post-title {\"isLink\":true} /--><!-- wp:post-terms {\"term\":\"category\"} /-->"
                + "<!-- wp:post-terms {\"term\":\"post_tag\"} /--><!-- /wp:post-template --></div><!-- /wp:query -->";
    }

    /** The statements of one render of {@code markup}. */
    private long statements(String markup) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            render(markup);
            return statistics.getPrepareStatementCount() - start;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private String render(String markup) {
        try {
            return sites.call(MAIN, () -> ScopeAccess.run(() -> pipeline.doBlocks(markup, () -> MAIN)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
