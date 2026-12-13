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
 * The statements an archives list of posts runs under a permalink structure that names each post's category: the
 * front end's link builder reads each listed post's categories, so the list costs statements per post. WordPress
 * reads them per post as well (its archives query fills no term cache). This pins today's cost, a baseline for priming
 * the categories of a list of links later.
 */
@QuarkusTest
class ArchivesPermalinkStatementsDbTest {

    private static final SiteId MAIN = SiteId.of(1);

    private static final String LIST = "<!-- wp:archives {\"type\":\"postbypost\"} /-->";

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
    void eachPostOfTheListReadsItsCategories() throws Exception {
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
            render();
            long five = statements();
            write(made, category, 5, 15);
            render();
            long fifteen = statements();
            String html = render();
            assertThat(html).contains("/archived-links/archived-link-14/'>Archived link 14</a>");
            // ten more posts, two statements each: the post's categories and their ancestors
            assertThat(fifteen - five).isEqualTo(20);
        } finally {
            sites.call(
                    MAIN,
                    () -> system.call(() -> {
                        for (PostSnapshot post : made) {
                            posts.delete(post.id(), true);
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
            sites.call(
                    MAIN,
                    () -> system.call(() ->
                            terms.setPostTerms(post.id(), "category", List.of(TermRef.id(category.id())), false)));
        }
    }

    /** The statements of one render of the list. */
    private long statements() {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            render();
            return statistics.getPrepareStatementCount() - start;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private String render() {
        try {
            return sites.call(MAIN, () -> ScopeAccess.run(() -> pipeline.doBlocks(LIST, () -> MAIN)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
