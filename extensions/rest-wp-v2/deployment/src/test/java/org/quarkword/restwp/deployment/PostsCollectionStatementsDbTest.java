package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;

/**
 * A page of a post collection reads its items' terms (the taxonomy fields and the class list) and formats once per
 * taxonomy for the whole page, as WordPress's {@code WP_Query} primes the term cache of the posts it lists: a page of
 * 3 posts and one of 10 run the same statements for those fields (php: {@code /wp/v2/posts} reads its posts' terms in
 * one statement, whatever the page's size), and give what each item's own reads give.
 */
class PostsCollectionStatementsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(
            PostsCollectionStatementsDbTest.class, BookType.class, PostFixtures.class, PostFixtures.Builder.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String FIELDS = "_fields=id,link,categories,tags,format,class_list";

    static AgroalDataSource data;
    static SiteId site;
    static String host;
    static final List<PostId> made = new ArrayList<>();

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @BeforeAll
    static void posts() {
        data = Jdbc.dataSource();
        site = TestData.site(data);
        host = Jdbc.strings(data, "select domain from qw_site where id = ?", site.value())
                .get(0);
        // as every WordPress site holds them (without them each link reads the site's address)
        TestData.siteOption(data, site, "home", "\"http://" + host + "\"");
        TestData.siteOption(data, site, "siteurl", "\"http://" + host + "\"");
        UserId author = TestData.profile(data, "author");
        TestData.member(data, site, author, "[\"author\"]");
        for (int i = 0; i < 12; i++) {
            PostId post = PostFixtures.builder(site)
                    .title("Listed " + i)
                    .slug("listed-" + i)
                    .author(author.value())
                    .publishedAt(String.format("2025-03-%02dT10:00:00Z", i + 1))
                    .insert(data);
            made.add(post);
            assign(post, "category", "Listed cat " + i, "listed-cat-" + i);
            assign(post, "post_tag", "Listed tag " + i, "listed-tag-" + i);
            if (i % 3 == 0) {
                assign(post, "post_format", "post-format-aside", "post-format-aside");
            }
        }
    }

    /** Gives {@code post} the term {@code slug} of {@code taxonomy}, made on first use. */
    private static void assign(PostId post, String taxonomy, String name, String slug) {
        if (Jdbc.strings(
                        data,
                        "select slug from qw_term where site_id = ? and taxonomy = ? and slug = ?",
                        site.value(),
                        taxonomy,
                        slug)
                .isEmpty()) {
            Jdbc.update(
                    data,
                    "insert into qw_term (site_id, taxonomy, name, slug, description) values (?, ?, ?, ?, '')",
                    site.value(),
                    taxonomy,
                    name,
                    slug);
        }
        long term = TestData.termId(data, site, taxonomy, slug);
        Jdbc.update(
                data,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                post.value(),
                term);
    }

    @Test
    void aPageReadsItsItemsTermsOncePerTaxonomy() {
        // a first request reads what every request of the site reads once
        get(3);
        long[] three = statements(3);
        long[] ten = statements(10);
        assertThat(three[1]).isEqualTo(3);
        assertThat(ten[1]).isEqualTo(10);
        // the terms, the class list's terms and the formats of 3 items or of 10
        assertThat(ten[0]).isPositive().isEqualTo(three[0]);
        JsonNode items = get(10);
        JsonNode newest = items.get(0);
        assertThat(newest.get("id").asLong()).isEqualTo(made.get(11).value());
        assertThat(newest.get("link").asText()).endsWith("?p=" + made.get(11).value());
        assertThat(newest.get("format").asText()).isEqualTo("standard");
        assertThat(newest.get("categories")).hasSize(1);
        assertThat(newest.get("tags")).hasSize(1);
        assertThat(newest.get("class_list").toString())
                .contains("\"format-standard\"", "\"category-listed-cat-11\"", "\"tag-listed-tag-11\"");
        JsonNode aside = items.get(2);
        assertThat(aside.get("id").asLong()).isEqualTo(made.get(9).value());
        assertThat(aside.get("format").asText()).isEqualTo("aside");
        assertThat(aside.get("class_list").toString())
                .contains("\"format-aside\"", "\"post_format-post-format-aside\"");
    }

    /** The statements of a request for a page of {@code size} posts, and the items it answered. */
    private long[] statements(int size) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            JsonNode items = get(size);
            return new long[] {statistics.getPrepareStatementCount() - start, items.size()};
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private JsonNode get(int size) {
        String body = Http.at(host, null)
                .get("/wp-json/wp/v2/posts?per_page=" + size + "&" + FIELDS)
                .then()
                .statusCode(200)
                .extract()
                .asString();
        try {
            return MAPPER.readTree(body);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
