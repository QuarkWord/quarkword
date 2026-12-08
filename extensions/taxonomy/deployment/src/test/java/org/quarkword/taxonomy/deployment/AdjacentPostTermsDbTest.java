package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.posts.AdjacentPosts;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.TermCondition;
import org.quarkword.posts.TermConditionProvider;

/**
 * Adjacent posts in the same term and with excluded terms, answered over this module's terms, as WordPress 7.1.3's
 * {@code get_adjacent_post} answers them on the same posts: {@code paged} (17 February 2026, uncategorized), {@code
 * prev} (1 March, other), {@code main} (4 March 05:06:07, local and news, tags zeta and alpha), {@code sametime} (same
 * date, created later, local), {@code protected} (5 March, uncategorized), {@code next} (8 March, other) and {@code
 * next2} (9 March, news).
 */
class AdjacentPostTermsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.with(AdjacentPostTermsDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    AdjacentPosts adjacent;

    @Inject
    TermConditionProvider terms;

    SiteId site;
    TermId news;
    TermId local;
    TermId other;
    TermId zeta;
    TermId alpha;
    final Map<String, PostSnapshot> named = new LinkedHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        site = TestData.site(dataSource);
        news = TestData.term(dataSource, site, "category", "News & Views", "news", null);
        local = TestData.term(dataSource, site, "category", "Local", "local", news);
        other = TestData.term(dataSource, site, "category", "Other", "other", null);
        zeta = TestData.term(dataSource, site, "post_tag", "Zeta", "zeta", null);
        alpha = TestData.term(dataSource, site, "post_tag", "alpha <i>x</i>", "alpha", null);
        named.clear();
        post("paged", "2026-02-17 10:00:00");
        post("prev", "2026-03-01 10:00:00");
        post("main", "2026-03-04 05:06:07");
        post("next", "2026-03-08 10:00:00");
        post("next2", "2026-03-09 10:00:00");
        post("sametime", "2026-03-04 05:06:07");
        post("protected", "2026-03-05 10:00:00");
        // the assignments are written as WordPress's fixture has them, whatever the save assigned
        Jdbc.update(dataSource, "delete from qw_term_assignment where site_id = ?", site.value());
        TermId uncategorized = TestData.defaultCategory(dataSource, site);
        assign("paged", uncategorized);
        assign("prev", other);
        assign("main", local, news, zeta, alpha);
        assign("next", other);
        assign("next2", news);
        assign("sametime", local);
        assign("protected", uncategorized);
    }

    private void post(String name, String date) throws Exception {
        named.put(
                name,
                Identities.onSite(
                        site,
                        Identities.system(),
                        () -> posts.create(PostChanges.builder()
                                .title(name)
                                .status("publish")
                                .date(LocalDateTime.parse(date.replace(' ', 'T')))
                                .build())));
    }

    private void assign(String name, TermId... ids) {
        for (TermId id : ids) {
            TestData.assign(dataSource, site, named.get(name).id(), id);
        }
    }

    /** The names of the previous and the next post of {@code main} for a visitor, {@code -} for none. */
    private List<String> aroundMain(boolean inSameTerm, String taxonomy, TermId... excluded) throws Exception {
        PostSnapshot main = named.get("main");
        return Identities.onSite(
                site,
                Identities.anonymous(),
                () -> List.of(
                        nameOf(adjacent.adjacent(main, true, inSameTerm, List.of(excluded), taxonomy)),
                        nameOf(adjacent.adjacent(main, false, inSameTerm, List.of(excluded), taxonomy))));
    }

    private String nameOf(Optional<PostSnapshot> post) {
        return post.map(found -> named.entrySet().stream()
                        .filter(entry -> entry.getValue().id().equals(found.id()))
                        .map(Map.Entry::getKey)
                        .findFirst()
                        .orElse("#" + found.id().value()))
                .orElse("-");
    }

    @Test
    void theTermFactsOfAPost() throws Exception {
        List<Long> categories = new ArrayList<>(List.of(news.value(), local.value()));
        categories.sort(Long::compare);
        assertThat(Identities.onSite(
                        site, Identities.anonymous(), () -> terms.assignedTerms(site, named.get("main"), "category")))
                .containsExactlyElementsOf(categories);
        assertThat(terms.registered("category")).isTrue();
        assertThat(terms.registered("nope")).isFalse();
        // a post type outside the taxonomy has no terms of it
        PostSnapshot main = named.get("main");
        PostSnapshot asPage = new PostSnapshot(
                main.id(),
                main.site(),
                "page",
                main.status(),
                main.slug(),
                main.title(),
                main.content(),
                main.excerpt(),
                main.author(),
                main.parent(),
                main.menuOrder(),
                main.publishedAt(),
                main.createdAt(),
                main.modifiedAt(),
                main.commentStatus(),
                main.pingStatus(),
                main.password(),
                main.sticky(),
                main.guid(),
                main.meta(),
                main.version());
        assertThat(Identities.onSite(site, Identities.anonymous(), () -> terms.assignedTerms(site, asPage, "category")))
                .isEmpty();
    }

    @Test
    void neighboursWithoutTerms() throws Exception {
        assertThat(aroundMain(false, "category")).containsExactly("prev", "sametime");
        assertThat(aroundMain(false, "nope")).containsExactly("-", "-");
        assertThat(aroundMain(true, "nope")).containsExactly("-", "-");
    }

    @Test
    void inTheSameTerm() throws Exception {
        assertThat(aroundMain(true, "category")).containsExactly("-", "sametime");
        assertThat(aroundMain(true, "post_tag")).containsExactly("-", "-");
    }

    @Test
    void excludedTermsInAnyTaxonomy() throws Exception {
        assertThat(aroundMain(false, "category", local)).containsExactly("prev", "protected");
        assertThat(aroundMain(false, "category", local, zeta)).containsExactly("prev", "protected");
        assertThat(aroundMain(false, "category", other)).containsExactly("paged", "sametime");
        assertThat(aroundMain(true, "category", local)).containsExactly("-", "next2");
        assertThat(aroundMain(true, "category", local, news)).containsExactly("-", "-");
        assertThat(aroundMain(false, "category", TermId.of(999_999_999))).containsExactly("prev", "sametime");
    }

    @Test
    void excludedIdsOfZeroOrLessNameNoTerm() throws Exception {
        // WordPress casts them with intval: excluding -<id> excludes nothing
        assertThat(Identities.onSite(
                        site,
                        Identities.anonymous(),
                        () -> terms.withoutTerms(site, List.of(-local.value(), 0L), "p.id", "x")))
                .isEqualTo(new TermCondition.None());
    }
}
