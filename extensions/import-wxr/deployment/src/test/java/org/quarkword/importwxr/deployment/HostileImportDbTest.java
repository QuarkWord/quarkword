package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.assertj.core.groups.Tuple;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermImports;
import org.quarkword.taxonomy.TermMeta;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Hostile exports through a whole import, against the database: many term definitions, deep and looping parents,
 * repeated slugs and ids, huge values and names made of entities. Every import here must end, done, within the limit
 * its test gives it, about five times what it takes on the slower database; what it leaves in the job's row stays
 * small.
 */
class HostileImportDbTest {

    private static final Logger LOG = Logger.getLogger(HostileImportDbTest.class);

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
            HostileImportDbTest.class,
            Genre.class,
            TermPhaseSteps.class,
            TermWorld.class,
            AuthorWorld.class,
            AuthorWorld.Log.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    Terms terms;

    @Inject
    TermImports termImports;

    @Inject
    TermMeta termMeta;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        site = TestData.site(dataSource);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void twentyThousandFlatTerms() throws Exception {
        // tags whose names all have one length, the shape whose every new term once read all the others
        List<String> definitions = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            definitions.add(TermWorld.category((long) i + 1, "cat-" + i, "", "Cat " + i));
        }
        for (int i = 0; i < 20_000; i++) {
            definitions.add(TermWorld.tag(10_000L + i, "tag-%05d".formatted(i), "Tag %05d".formatted(i)));
        }
        for (int i = 0; i < 500; i++) {
            definitions.add(TermWorld.term(40_000L + i, "genre", "genre-" + i, "", "Genre " + i));
            definitions.add(TermWorld.term(50_000L + i, "nav_menu", "menu-" + i, "", "Menu " + i));
        }

        ImportStatus status = run(
                TermWorld.export("http://many.example.test", definitions.toArray(String[]::new)),
                Duration.ofMinutes(8));

        assertThat(TermWorld.counts(dataSource, site))
                .containsOnly(Map.entry("category", 500L), Map.entry("post_tag", 20_000L), Map.entry("genre", 500L));
        assertThat(status.counts()).containsOnly(Map.entry("terms_created", 21_000L));
        assertThat(status.skipped()).containsOnly(Map.entry("nav_menu", 500L));
        assertThat(status.problems()).isEmpty();
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_import_map where site_id = ? and kind = 'term' and created = true",
                        site.value()))
                .isEqualTo(21_000);
    }

    @Test
    void aParentChainTenThousandDeep() throws Exception {
        int depth = 10_000;
        List<String> chain = new ArrayList<>();
        for (int i = 0; i < depth; i++) {
            chain.add(TermWorld.category((long) i + 1, "c-" + i, i == 0 ? "" : "c-" + (i - 1), "Chain " + i));
        }

        ImportStatus status =
                run(TermWorld.export("http://chain.example.test", chain.toArray(String[]::new)), Duration.ofMinutes(4));

        assertThat(status.counts()).containsOnly(Map.entry("terms_created", (long) depth));
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        assertThat(stored).hasSize(depth);
        Map<Long, String> slugs = new LinkedHashMap<>();
        stored.values().forEach(term -> slugs.put(term.id(), term.slug()));
        // every category sits under the one before it
        assertThat(stored.get("category/c-0").parent()).isNull();
        for (int i = 1; i < depth; i++) {
            assertThat(slugs.get(stored.get("category/c-" + i).parent()))
                    .as("the parent of c-%s", i)
                    .isEqualTo("c-" + (i - 1));
        }
        assertThat(TermWorld.rows(dataSource, site).values()).allMatch(row -> row.pending() == null);
    }

    @Test
    void aChainWhoseParentsComeLater() throws Exception {
        int depth = 2_000;
        List<String> chain = new ArrayList<>();
        for (int i = 0; i < depth; i++) {
            chain.add(TermWorld.term((long) i + 1, "genre", "g-" + i, i == depth - 1 ? "" : "g-" + (i + 1), "G " + i));
        }

        ImportStatus status =
                run(TermWorld.export("http://later.example.test", chain.toArray(String[]::new)), Duration.ofMinutes(1));

        // nobody has a parent yet, and all but the last are marked
        assertThat(status.counts()).containsOnly(Map.entry("terms_created", (long) depth));
        assertThat(TermWorld.terms(dataSource, site).values()).hasSize(depth).allMatch(term -> term.parent() == null);
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);
        assertThat(rows.get("genre:1").pending()).isEqualTo(TermWorld.json("{\"termParent\":\"g-1\"}"));
        assertThat(rows.get("genre:" + depth).pending()).isNull();
        assertThat(rows.values()).filteredOn(row -> row.pending() != null).hasSize(depth - 1);
    }

    @Test
    void parentCyclesAndTermsThatNameThemselves() throws Exception {
        int ring = 200;
        List<String> definitions = new ArrayList<>();
        for (int i = 0; i < ring; i++) {
            definitions.add(TermWorld.term((long) i + 1, "genre", "ring-" + i, "ring-" + (i + 1) % ring, "Ring " + i));
        }
        // names itself by its slug, by its name, and two that name each other
        definitions.add(TermWorld.category(1_001L, "self", "self", "Self"));
        definitions.add(TermWorld.category(1_002L, "by-name", "By Name", "By Name"));
        definitions.add(TermWorld.category(1_003L, "left", "right", "Left"));
        definitions.add(TermWorld.category(1_004L, "right", "left", "Right"));

        ImportStatus status = run(
                TermWorld.export("http://ring.example.test", definitions.toArray(String[]::new)),
                Duration.ofSeconds(10));

        assertThat(status.counts()).containsOnly(Map.entry("terms_created", ring + 4L));
        assertThat(status.problems()).isEmpty();
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);
        // only the last of the ring found its parent: every other parent came later
        assertThat(stored.values()).filteredOn(term -> term.parent() != null).hasSize(2);
        assertThat(TermWorld.parentSlug(stored, stored.get("genre/ring-" + (ring - 1))))
                .isEqualTo("ring-0");
        assertThat(TermWorld.parentSlug(stored, stored.get("category/right"))).isEqualTo("left");
        assertThat(rows.get("category:1001").pending()).isNull();
        assertThat(rows.get("category:1002").pending()).isEqualTo(TermWorld.json("{\"termParent\":\"By Name\"}"));
        assertThat(rows.get("category:1003").pending()).isEqualTo(TermWorld.json("{\"termParent\":\"right\"}"));

        // followed as the fix-ups follow them, the marks never close a loop: the ring stays open at one place, and
        // a term is never its own parent
        List<String> refused = new ArrayList<>();
        for (TermWorld.Row row : rows.values()) {
            if (row.pending() == null) {
                continue;
            }
            String taxonomy = row.key().substring(0, row.key().indexOf(':'));
            String wanted = row.pending().path("termParent").asText();
            String outcome = Identities.onSite(site, Identities.user(importer), () -> {
                Optional<TermSnapshot> parent = terms.exists(taxonomy, wanted, OptionalLong.empty());
                try {
                    termImports.setParent(
                            TermId.of(row.term()), parent.orElseThrow().id());
                    return "set";
                } catch (TermException loop) {
                    return loop.code();
                }
            });
            if (!outcome.equals("set")) {
                refused.add(row.key() + " " + outcome);
            }
        }
        assertThat(refused)
                .containsExactly(
                        "category:1002 term_parent_loop",
                        "category:1003 term_parent_loop",
                        "genre:" + (ring - 1) + " term_parent_loop");
        Map<String, TermWorld.Term> after = TermWorld.terms(dataSource, site);
        assertThat(after.values()).filteredOn(term -> term.parent() == null).hasSize(4);
        assertThat(after.values()).noneMatch(term -> term.parent() != null && term.parent() == term.id());
    }

    @Test
    void slugsAndIdsWrittenAgainAndAgain() throws Exception {
        List<String> definitions = new ArrayList<>();
        // one slug under many ids, one id with many slugs, and one definition repeated as it is
        for (int i = 0; i < 500; i++) {
            definitions.add(TermWorld.category((long) i + 1, "same", "", "Same " + i, null, List.of("k", "v" + i)));
        }
        for (int i = 0; i < 500; i++) {
            definitions.add(TermWorld.tag(7L, "seven-" + i, "Seven " + i));
        }
        for (int i = 0; i < 500; i++) {
            definitions.add(TermWorld.term(9L, "genre", "nine", "", "Nine"));
        }

        ImportStatus status = run(
                TermWorld.export("http://again.example.test", definitions.toArray(String[]::new)),
                Duration.ofSeconds(20));

        // the first definition of a slug makes the term, with its name and meta; the others find it
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        assertThat(TermWorld.counts(dataSource, site))
                .containsOnly(Map.entry("category", 1L), Map.entry("post_tag", 500L), Map.entry("genre", 1L));
        assertThat(stored.get("category/same").name()).isEqualTo("Same 0");
        assertThat(stored.get("category/same").meta()).isEqualTo(TermWorld.json("{\"k\":[\"v0\"]}"));
        assertThat(status.counts()).containsOnly(Map.entry("terms_created", 502L), Map.entry("terms_reused", 998L));
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);
        assertThat(rows).hasSize(1_500);
        assertThat(rows.get("post_tag:7").term())
                .isEqualTo(stored.get("post_tag/seven-0").id());
        assertThat(rows.get("post_tag:again:500:7").term())
                .isEqualTo(stored.get("post_tag/seven-499").id());
        assertThat(rows.get("genre:again:500:9"))
                .isEqualTo(new TermWorld.Row(
                        "genre:again:500:9", stored.get("genre/nine").id(), false, null));

        // importing the export again finds every definition settled
        ImportStatus again = run(
                TermWorld.export("http://again.example.test", definitions.toArray(String[]::new)),
                Duration.ofSeconds(10));
        assertThat(again.counts()).containsOnly(Map.entry("terms_mapped", 1_500L));
        assertThat(TermWorld.terms(dataSource, site)).isEqualTo(stored);
    }

    @Test
    void hugeNamesDescriptionsAndValues() throws Exception {
        int huge = 1_000_000;
        List<String> definitions = new ArrayList<>();
        definitions.add(TermWorld.category(1L, "huge-name", "", "n".repeat(huge)));
        definitions.add(
                TermWorld.category(2L, "huge-description", "", "Huge Description", "d".repeat(huge), List.of()));
        definitions.add(TermWorld.category(3L, "huge-parent", "p".repeat(huge), "Huge Parent"));
        definitions.add(TermWorld.category(null, "s".repeat(huge), "", "Huge Slug"));
        definitions.add(TermWorld.tag(4L, "huge-tag", "T".repeat(huge)));
        definitions.add(TermWorld.term(5L, "x".repeat(huge), "y", "", "Lost"));
        definitions.add(TermWorld.term(
                6L,
                "genre",
                "meta-holder",
                "",
                "Meta Holder",
                List.of(
                        "k".repeat(huge),
                        "under a key no column holds",
                        "too-long",
                        "v".repeat(17_000_000),
                        "long",
                        "w".repeat(5_000_000),
                        "deep",
                        "a:1:{i:0;".repeat(200) + "i:1;" + "}".repeat(200))));
        for (int i = 0; i < 60; i++) {
            definitions.add(TermWorld.term(100L + i, "ghost-" + i, "g", "", "Ghost " + i));
        }

        ImportStatus status = run(
                TermWorld.export("http://huge.example.test", definitions.toArray(String[]::new)),
                Duration.ofSeconds(10));

        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        // a name no column holds fails the term, as in WordPress; a description of any length is stored; a slug is
        // cut to what the column holds
        assertThat(stored.keySet())
                .containsExactly(
                        "category/huge-description",
                        "category/huge-parent",
                        "category/" + "s".repeat(200),
                        "genre/meta-holder");
        assertThat(stored.get("category/huge-description").description()).isEqualTo("d".repeat(huge));
        assertThat(stored.get("category/huge-parent").parent()).isNull();
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);
        // a parent that long names no term and is not marked; a slug that long is not a key
        assertThat(rows.values()).allMatch(row -> row.pending() == null);
        assertThat(rows.keySet())
                .hasSize(4)
                .contains("category:2", "category:3", "genre:6")
                .anySatisfy(key -> assertThat(key).startsWith("sha256:").hasSize(71));

        // the term keeps the meta that can be stored, and can be read
        long holder = stored.get("genre/meta-holder").id();
        Map<String, List<JsonNode>> meta =
                Identities.onSite(site, Identities.user(importer), () -> termMeta.all(TermId.of(holder)));
        assertThat(meta.keySet()).containsExactly("long", "deep");
        assertThat(meta.get("long").get(0).asText()).isEqualTo("w".repeat(5_000_000));
        assertThat(meta.get("deep").get(0).asText()).startsWith("a:1:{i:0;a:1:{i:0;");

        assertThat(status.counts()).containsOnly(Map.entry("terms_created", 4L), Map.entry("terms_failed", 2L));
        // fifty taxonomies nobody registered are counted by name, any further ones together
        assertThat(status.skipped()).hasSize(51).containsEntry("unknown_taxonomy:(others)", 11L);
        assertThat(status.skipped().keySet())
                .allSatisfy(kind -> assertThat(kind.length()).isLessThan(120));
        // one line per term that failed or was skipped, one for the value left out; none repeats a huge value
        assertThat(status.problems()).hasSize(64);
        assertThat(status.problems()).allSatisfy(problem -> {
            assertThat(problem.message().length()).isLessThan(400);
            assertThat(problem.item().orElseThrow().length()).isLessThanOrEqualTo(81);
        });
        assertThat(status.problems().subList(0, 4))
                .extracting(ImportProblem::code, ImportProblem::message)
                .containsExactly(
                        Tuple.tuple("term_failed", "Failed to import category huge-name"),
                        Tuple.tuple("term_failed", "Failed to import post tag " + "T".repeat(80) + "…"),
                        Tuple.tuple("term_failed", "Failed to import " + "x".repeat(80) + "… Lost"),
                        Tuple.tuple(
                                "term_meta_failed",
                                "The meta value too-long of the genre term Meta Holder could not be stored and"
                                        + " was left out."));
        assertThat(AuthorWorld.jobRow(dataSource, status.id()).length()).isLessThan(100_000);
    }

    @Test
    void namesMadeOfEntities() throws Exception {
        String entities = "&amp;".repeat(200_000);

        ImportStatus status = run(
                TermWorld.export(
                        "http://entities.example.test",
                        TermWorld.category(1L, "amp", "", entities),
                        TermWorld.category(2L, "amp-deep", "", "&" + "amp;".repeat(250_000)),
                        TermWorld.category(3L, "numeric", "", "&#38;".repeat(200_000)),
                        TermWorld.category(4L, "markup", "", "&lt;script&gt;".repeat(100_000)),
                        TermWorld.category(5L, "tags", "", "<b>".repeat(300_000) + "x"),
                        TermWorld.category(6L, "described", "", "Described", entities, List.of()),
                        TermWorld.tag(7L, "tag-amp", "&".repeat(1_000_000))),
                Duration.ofSeconds(10));

        // a name of that many entities is longer than a name may be, as it is in WordPress from 41 of them on
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        assertThat(stored.keySet()).containsExactly("category/tags", "category/described");
        assertThat(stored.get("category/tags").name()).isEqualTo("x");
        assertThat(stored.get("category/described").description()).isEqualTo(entities);
        assertThat(status.counts()).containsOnly(Map.entry("terms_created", 2L), Map.entry("terms_failed", 5L));
        assertThat(status.problems())
                .extracting(ImportProblem::message)
                .containsExactly(
                        "Failed to import category amp",
                        "Failed to import category amp-deep",
                        "Failed to import category numeric",
                        "Failed to import category markup",
                        "Failed to import post tag " + "&".repeat(80) + "…");
    }

    /** Imports {@code export} and answers how the job ended: done, within {@code limit}. */
    private ImportStatus run(ImportSource export, Duration limit) throws Exception {
        long started = System.nanoTime();
        ImportId id = Identities.onSite(
                site,
                Identities.user(importer),
                () -> imports.start(
                        site,
                        export,
                        new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(TermWorld.awaitEnd(dataSource, id, limit))
                .as("the state of import %s after %s", id.value(), limit)
                .isEqualTo("DONE");
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        LOG.infof("import %d took %d ms of the %d ms it may take", id.value(), took.toMillis(), limit.toMillis());
        assertThat(took).isLessThan(limit);
        Optional<ImportStatus> status = Identities.onSite(site, Identities.user(importer), () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
