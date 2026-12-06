package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.OptionalLong;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Looking a term up and creating one cost the same in a taxonomy of 100,000 terms as on a site with a handful: every
 * read by name or slug is answered from an index. The terms here have names of one length, and none is found by the
 * lookups that miss, which are the shapes that once read the whole taxonomy.
 */
class TermScaleDbTest {

    private static final Logger LOG = Logger.getLogger(TermScaleDbTest.class);

    private static final int TERMS = 100_000;

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(TermScaleDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Terms terms;

    private interface Call {
        Object run(int i) throws Exception;
    }

    @Test
    void lookupsAndCreatesDoNotGrowWithTheTaxonomy() throws Exception {
        UserId editor = TestData.profile(dataSource, "editor");
        SiteId small = TestData.site(dataSource);
        TestData.member(dataSource, small, editor, "[\"editor\"]");
        SiteId large = TestData.site(dataSource);
        TestData.member(dataSource, large, editor, "[\"editor\"]");
        bulk(large, "post_tag");
        bulk(large, "category");
        // the calls a first use makes once
        time(small, editor, 20, i -> terms.exists("post_tag", "warm-" + i, OptionalLong.empty()));
        time(small, editor, 5, i -> terms.create("post_tag", named("Warm %06d".formatted(i))));

        Times few = measure(small, editor);
        Times many = measure(large, editor);

        LOG.infof("on a site with a handful of terms: %s; among %d terms of each taxonomy: %s", few, TERMS, many);
        // the same work, whatever the taxonomy holds: within three times the small site's time and a second
        assertThat(many.misses())
                .as("200 lookups that miss among %s terms (%s on the small site)", TERMS, few.misses())
                .isLessThan(few.misses().multipliedBy(3).plusSeconds(1));
        assertThat(many.creates())
                .as("100 new terms among %s terms (%s on the small site)", TERMS, few.creates())
                .isLessThan(few.creates().multipliedBy(3).plusSeconds(1));
        assertThat(many.taken())
                .as("20 new terms whose slug is taken, among %s terms (%s on the small site)", TERMS, few.taken())
                .isLessThan(few.taken().multipliedBy(3).plusSeconds(1));
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_term where site_id = ? and slug = 'bulk-000007-parent'",
                        large.value()))
                .isEqualTo(1);
    }

    /** What the three kinds of calls took on a site. */
    private record Times(Duration misses, Duration creates, Duration taken) {}

    private Times measure(SiteId site, UserId editor) throws Exception {
        // a text no term has as slug or name: both lookups miss
        Duration misses = time(site, editor, 200, i -> terms.exists("post_tag", "nope-" + i, OptionalLong.empty()));
        // a name no term has, as long as every other name: the duplicate check finds no sibling to compare
        Duration creates = time(site, editor, 100, i -> terms.create("post_tag", named("Made %06d".formatted(i))));
        // a name a top-level term has, under another parent and without a slug: the generated slug is taken, so the
        // unique-slug rule looks in every taxonomy of the site
        for (int i = 0; i < 20; i++) {
            if (Jdbc.count(
                            dataSource,
                            "select count(*) from qw_term where site_id = ? and taxonomy = 'category' and slug = ?",
                            site.value(),
                            "bulk-%06d".formatted(i))
                    == 0) {
                TestData.term(dataSource, site, "category", "Bulk %06d".formatted(i), "bulk-%06d".formatted(i), null);
            }
        }
        TermSnapshot parent = Identities.onSite(
                site,
                Identities.user(editor),
                () -> terms.create(
                        "category",
                        TermChanges.builder().name("Parent").slug("parent").build()));
        Duration taken = time(
                site,
                editor,
                20,
                i -> terms.create(
                        "category",
                        TermChanges.builder()
                                .name("Bulk %06d".formatted(i))
                                .parent(parent.id().value())
                                .build()));
        return new Times(misses, creates, taken);
    }

    private static TermChanges named(String name) {
        return TermChanges.builder().name(name).build();
    }

    /** The time {@code calls} calls take, each in a site scope of its own. */
    private Duration time(SiteId site, UserId user, int calls, Call call) throws Exception {
        long started = System.nanoTime();
        for (int i = 0; i < calls; i++) {
            int index = i;
            Identities.onSite(site, Identities.user(user), () -> call.run(index));
        }
        return Duration.ofNanos(System.nanoTime() - started);
    }

    /** Writes {@link #TERMS} top-level terms of the taxonomy past the service, 500 rows a statement. */
    private void bulk(SiteId site, String taxonomy) {
        for (int from = 0; from < TERMS; from += 500) {
            StringBuilder sql =
                    new StringBuilder("insert into qw_term (site_id, taxonomy, name, slug, description) values ");
            Object[] params = new Object[500 * 4];
            for (int k = 0; k < 500; k++) {
                sql.append(k == 0 ? "" : ", ").append("(?, ?, ?, ?, '')");
                params[k * 4] = site.value();
                params[k * 4 + 1] = taxonomy;
                params[k * 4 + 2] = "Bulk %06d".formatted(from + k);
                params[k * 4 + 3] = "bulk-%06d".formatted(from + k);
            }
            Jdbc.update(dataSource, sql.toString(), params);
        }
    }
}
