package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.builder.BuildContext;
import io.quarkus.builder.BuildStep;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.core.deployment.spi.TaxonomyBuildItem;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.lib.phpserialize.MaybeUnserializeResult;
import org.quarkword.lib.phpserialize.WordPressSerialization;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermImports;
import org.quarkword.taxonomy.TermMetaKey;
import org.quarkword.taxonomy.TermMetaKeyProvider;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The terms phase: the categories, tags and other terms of an export, against WordPress's recorded imports of the
 * same files. Batches hold seven entries here, so every export spans several.
 */
class TermStepDbTest {

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    @Taxonomy(key = "flatx", objectTypes = "post")
    static class Flat {}

    /** Registers the genre meta key {@code rating}: a whole number, stored as a number; anything else is refused. */
    @ApplicationScoped
    public static class Ratings implements TermMetaKeyProvider {
        @Override
        public List<TermMetaKey> termMetaKeys() {
            return List.of(new TermMetaKey("rating", "genre", (value, context) -> {
                if (!value.isTextual() || !value.asText().chars().allMatch(c -> c >= '0' && c <= '9')) {
                    throw new IllegalArgumentException("not a rating");
                }
                return IntNode.valueOf(Integer.parseInt(value.asText()));
            }));
        }
    }

    /** The text WordPress's importer shows for a term it could not create, in each of the three groups. */
    private static final String FAILED_CATEGORY = "Failed to import category ";

    private static final String FAILED_TAG = "Failed to import post tag ";

    private static final String FAILED = "Failed to import ";

    /** A serialized array nested 70 levels deep. */
    private static final String DEEP = "a:1:{i:0;".repeat(70) + "i:1;" + "}".repeat(70);

    /** A meta value that is the export's text here: what WordPress stored for it, and the text. */
    private record Kept(String wordpress, String here) {}

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
                    TermStepDbTest.class,
                    Genre.class,
                    Flat.class,
                    Ratings.class,
                    TermPhaseSteps.class,
                    TermProbe.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.batch-size", "7")
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            // a taxonomy whose terms an administrator may not create
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("guarded", List.of("post"))
                                    .hierarchical(true)
                                    .capabilities(Map.of("edit_terms", "manage_guarded"))
                                    .build()));
                        }
                    })
                    .produces(TaxonomyBuildItem.class)
                    .build());

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    TermProbe probe;

    @Inject
    Terms terms;

    @Inject
    TermImports termImports;

    SiteId site;

    /** The importing user: an administrator of the site. */
    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        probe.reset();
        site = TestData.site(dataSource);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        probe.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void fixtureTerms() throws Exception {
        // the site as WordPress's run found it
        existing(site, "category", "Uncategorized", "uncategorized");
        existing(site, "post_tag", "T1 original", "t1");

        ImportId id = run(site, AuthorWorld.fixture());

        JsonNode wordpress = AuthorWorld.wordpressRun();
        // WordPress creates the menu as a term; three more terms come with its items, not with its terms
        assertSameTerms(
                wordpress,
                Set.of("nav_menu/main", "category/brand-new", "post_tag/t3", "post_tag/dup-tag"),
                Set.of(),
                Set.of(),
                Map.of());
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);

        TermWorld.Term news = stored.get("category/news");
        assertThat(news.description()).isEqualTo("Back\\slash desc");
        assertThat(news.meta()).isEqualTo(TermWorld.json("{\"color\":[\"red\"]}"));
        assertThat(TermWorld.parentSlug(stored, stored.get("category/kid"))).isEqualTo("parent-cat");
        // the parent of news comes after it: none yet, as in WordPress, and marked for the fix-ups
        assertThat(news.parent()).isNull();
        assertThat(rows.get("category:31"))
                .isEqualTo(new TermWorld.Row(
                        "category:31", news.id(), true, TermWorld.json("{\"termParent\":\"parent-cat\"}")));
        assertThat(rows.get("genre:50").pending()).isEqualTo(TermWorld.json("{\"termParent\":\"rock\"}"));
        assertThat(stored.get("genre/rock-sub").parent()).isNull();

        // a term that exists is used as it is: no new name, no meta
        TermWorld.Term t1 = stored.get("post_tag/t1");
        assertThat(t1.name()).isEqualTo("T1 original");
        assertThat(rows.get("post_tag:40")).isEqualTo(new TermWorld.Row("post_tag:40", t1.id(), false, null));
        assertThat(stored.get("category/uncategorized").meta()).isEmpty();
        assertThat(rows.get("category:33").created()).isFalse();

        // the name is stored as WordPress stores it
        assertThat(stored.get("post_tag/t2").name()).isEqualTo("T2 &amp; more");
        // term meta keeps every key, and a serialized object is read
        assertThat(stored.get("post_tag/t2").meta()).isEqualTo(TermWorld.json("{\"_edit_lock\":[\"123:1\"]}"));
        assertThat(stored.get("genre/rock").meta()).isEqualTo(TermWorld.json("{\"obj\":[{\"date\":\"2020-01-01\"}]}"));
        assertThat(stored).containsKey("post_format/post-format-gallery");

        // every term created or found has its row
        assertThat(rows.keySet())
                .containsExactly(
                        "category:31",
                        "category:30",
                        "category:32",
                        "category:33",
                        "post_tag:40",
                        "post_tag:41",
                        "genre:50",
                        "genre:51",
                        "post_format:54");
        assertThat(rows.values()).filteredOn(row -> row.pending() != null).hasSize(2);

        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("terms_created", 7L).containsEntry("terms_reused", 2L);
        assertThat(status.counts()).doesNotContainKeys("terms_mapped", "terms_failed");
        // the menu is left out and counted; the taxonomy nobody registered is reported as WordPress reports it
        assertThat(status.skipped()).containsEntry("nav_menu", 1L).containsEntry("unknown_taxonomy:mystery", 1L);
        assertThat(status.problems())
                .containsExactly(ImportProblem.about("term_failed", "X", "Failed to import mystery X"));
        assertThat(wordpress.path("output").asText()).contains("Failed to import mystery X\n");
    }

    @Test
    void rerunCreatesNothing() throws Exception {
        existing(site, "category", "Uncategorized", "uncategorized");
        existing(site, "post_tag", "T1 original", "t1");
        run(site, AuthorWorld.fixture());
        Map<String, TermWorld.Term> first = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> firstRows = TermWorld.rows(dataSource, site);

        ImportId again = run(site, AuthorWorld.fixture());

        // nothing new, nothing changed, no meta added a second time
        assertThat(TermWorld.counts(dataSource, site))
                .containsOnly(
                        Map.entry("category", 4L),
                        Map.entry("post_tag", 2L),
                        Map.entry("genre", 2L),
                        Map.entry("post_format", 1L));
        assertThat(TermWorld.terms(dataSource, site)).isEqualTo(first);
        assertThat(TermWorld.rows(dataSource, site)).isEqualTo(firstRows);
        ImportStatus status = status(site, again);
        assertThat(status.counts()).containsEntry("terms_mapped", 9L);
        assertThat(status.counts()).doesNotContainKeys("terms_created", "terms_reused");
        assertThat(status.skipped()).containsEntry("nav_menu", 1L).containsEntry("unknown_taxonomy:mystery", 1L);
    }

    @Test
    void termShapesAgainstWordPress() throws Exception {
        // the site as WordPress's run found it
        existing(site, "category", "Uncategorized", "uncategorized");
        existing(site, "post_tag", "T1 original", "t1");
        existing(site, "category", "Alpha Beta", "ab-slug");
        existing(site, "category", "Parent Name", "pslug");
        existing(site, "category", "Existing & Co", "existing-co");
        existing(site, "category", "R & D", "research");

        ImportId id = run(site, TermWorld.edge());

        JsonNode wordpress = TermWorld.json(TermWorld.EDGE_WORDPRESS);
        assertSameTerms(
                wordpress,
                // two terms without a slug whose name a sibling has, which WordPress created because its term
                // cache was stale; the menu; and a taxonomy QuarkWord does not have
                Set.of("category/no-slug-2", "post_tag/tag-no-slug-2", "nav_menu/main", "link_category/blogroll"),
                // three definitions whose slug the slug rule reduces to nothing ("!!!", "?", "---"): WordPress took
                // the oldest term of the taxonomy for each and created none
                Set.of("category/bangs", "post_tag/question", "genre/dashes"),
                // a flat taxonomy has no parents here; and two parents written as "!!!" and "---", for which
                // WordPress took the oldest term of the taxonomy
                Set.of("flatx/flat-kid", "post_tag/term-tag", "category/kid-bang", "genre/g-kid-dash"),
                // meta that stays the text it was: text that looks serialized and that WordPress cannot read or
                // reads as nothing (it stores an empty text, or no value), a number beyond a double (it stores
                // INF), and an array nested deeper than a stored value goes (it stores the array)
                Map.of(
                        "fail_ser", new Kept("", "s:5:\"abc\";"),
                        "fail_arr", new Kept("", "a:1:{s:1:\"x\";}"),
                        "enum", new Kept("", "E:7:\"Foo:Bar\";"),
                        "nested_enum", new Kept("", "a:1:{i:0;E:7:\"Foo:Bar\";}"),
                        "null", new Kept(null, "N;"),
                        "float_big", new Kept("INF", "d:1.0E+400;"),
                        "deep", new Kept(DEEP, DEEP)));
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);
        assertThat(wordpress.path("terms").findValuesAsText("slug")).contains("no-slug-2", "tag-no-slug-2");
        assertThat(TermWorld.wordpressParentSlug(
                        wordpress, TermWorld.wordpressTerms(wordpress).get("flatx/flat-kid")))
                .isEqualTo("flat-parent");
        assertThat(stored.get("flatx/flat-kid").parent()).isNull();
        assertThat(stored.get("post_tag/term-tag").parent()).isNull();
        // the terms WordPress did not create are made from their names, with their description and meta
        assertThat(stored.get("category/bangs").name()).isEqualTo("Bangs");
        assertThat(stored.get("category/bangs").description()).isEqualTo("bang desc");
        assertThat(stored.get("category/bangs").meta()).isEqualTo(TermWorld.json("{\"b\":[\"1\"]}"));
        assertThat(stored.get("genre/dashes").meta()).isEqualTo(TermWorld.json("{\"d\":[\"1\"]}"));
        assertThat(stored.get("post_tag/question").name()).isEqualTo("Question");
        JsonNode theirKid = TermWorld.wordpressTerms(wordpress).get("category/kid-bang");
        assertThat(TermWorld.wordpressParentSlug(wordpress, theirKid)).isEqualTo("uncategorized");
        assertThat(TermWorld.wordpressParentSlug(
                        wordpress, TermWorld.wordpressTerms(wordpress).get("genre/g-kid-dash")))
                .isEqualTo("rock-sub");
        // blanks as a parent are none on both sides; " 0 " is the category named 0 on both sides
        assertThat(stored.get("category/ws-parent").parent()).isNull();
        assertThat(TermWorld.parentSlug(stored, stored.get("category/zero-ws-parent")))
                .isEqualTo("nm0");

        // what WordPress reports, and four lines more: the two terms it created by accident, the taxonomy QuarkWord
        // does not have, and the term without a taxonomy whose slug a category has (WordPress found that category
        // and said nothing)
        List<String> reported = new ArrayList<>();
        for (String line : wordpress.path("output").asText().split("\n")) {
            if (line.startsWith(FAILED)) {
                reported.add(line);
            }
        }
        ImportStatus status = status(site, id);
        List<String> messages = new ArrayList<>(status.problems().stream()
                .filter(problem -> problem.code().equals("term_failed"))
                .map(ImportProblem::message)
                .toList());
        assertThat(messages)
                .contains(
                        FAILED_CATEGORY,
                        FAILED_TAG + "Tag No Slug",
                        FAILED + "link_category Blogroll",
                        FAILED + " Empty Tax Hit");
        assertThat(messages.remove(FAILED_CATEGORY)).isTrue();
        assertThat(messages.remove(FAILED_TAG + "Tag No Slug")).isTrue();
        assertThat(messages.remove(FAILED + "link_category Blogroll")).isTrue();
        assertThat(messages.remove(FAILED + " Empty Tax Hit")).isTrue();
        assertThat(messages).containsExactlyElementsOf(reported);
        // a parent that names no term and never will is reported, and not left as a mark
        assertThat(status.problems())
                .filteredOn(problem -> !problem.code().equals("term_failed"))
                .containsExactly(
                        ImportProblem.about(
                                "term_parent_failed",
                                "Kid Bang",
                                "The parent !!! of the category term Kid Bang names no term: the term has no parent."),
                        ImportProblem.about(
                                "term_parent_failed",
                                "G Kid Dash",
                                "The parent --- of the genre term G Kid Dash names no term: the term has no parent."));
        assertThat(rows.get("category:171").pending()).isNull();
        assertThat(rows.get("genre:331").pending()).isNull();
        assertThat(reported)
                .containsExactly(
                        FAILED_CATEGORY + "empty-name",
                        FAILED_CATEGORY + "long-name",
                        FAILED_CATEGORY + "ws-name",
                        FAILED_CATEGORY + "tag-only",
                        FAILED_CATEGORY + "mb201",
                        FAILED_CATEGORY + "amp41",
                        FAILED_CATEGORY + "ampenc41",
                        FAILED_TAG,
                        FAILED + "mystery X",
                        FAILED + " No Tax",
                        FAILED + "genre ",
                        FAILED + "genre Rock");

        // rows: an entry without an id goes by its slug, and an id written twice gets a key of its own
        assertThat(rows.get("category:slug:no-id").term())
                .isEqualTo(stored.get("category/no-id").id());
        assertThat(rows.get("post_tag:205").term())
                .isEqualTo(stored.get("post_tag/my-tag").id());
        assertThat(rows.get("post_tag:again:2:205").term())
                .isEqualTo(stored.get("post_tag/dup-id").id());
        // found by its name, by its slug, and as the term an earlier entry of the file created
        assertThat(rows.get("category:108"))
                .isEqualTo(new TermWorld.Row(
                        "category:108", stored.get("category/pslug").id(), false, null));
        assertThat(rows.get("category:125").term())
                .isEqualTo(stored.get("category/existing-co").id());
        assertThat(rows.get("category:113"))
                .isEqualTo(new TermWorld.Row(
                        "category:113", stored.get("category/dup").id(), false, null));
        assertThat(rows.get("post_tag:212").term())
                .isEqualTo(stored.get("post_tag/tag-amp").id());
        // nothing failed or skipped has a row
        assertThat(rows.keySet())
                .doesNotContain("category:111", "category:119", "post_tag:204", "mystery:304", "nav_menu:305", ":312");
        long created = rows.values().stream().filter(TermWorld.Row::created).count();
        assertThat(created).isEqualTo(stored.size() - 6);
        assertThat(status.counts())
                .containsEntry("terms_created", created)
                .containsEntry("terms_reused", rows.size() - created)
                .containsEntry("terms_failed", 12L);
        assertThat(status.skipped())
                .containsOnly(
                        Map.entry("unknown_taxonomy:mystery", 1L),
                        Map.entry("nav_menu", 1L),
                        Map.entry("unknown_taxonomy:", 2L),
                        Map.entry("unknown_taxonomy:link_category", 1L));

        // the parents that were not there yet are marked; a term that names itself, a parent written as "0" and a
        // term of a flat taxonomy are not
        Map<String, String> pending = new LinkedHashMap<>();
        rows.values().stream()
                .filter(row -> row.pending() != null)
                .forEach(row -> pending.put(row.key(), row.pending().toString()));
        assertThat(pending)
                .containsOnly(
                        Map.entry("category:115", "{\"termParent\":\"cyc-b\"}"),
                        Map.entry("category:131", "{\"termParent\":\"nowhere\"}"),
                        Map.entry("category:137", "{\"termParent\":\"late-parent\"}"),
                        Map.entry("category:154", "{\"termParent\":\"4\"}"),
                        Map.entry("genre:301", "{\"termParent\":\"rock\"}"),
                        Map.entry("genre:324", "{\"termParent\":\"g-cyc-b\"}"));

        // the marks can be followed as they are: a parent that came later is set, one that never came is not found,
        // and one that would close a loop is refused
        List<String> backfilled = new ArrayList<>();
        for (TermWorld.Row row : rows.values()) {
            if (row.pending() == null) {
                continue;
            }
            String taxonomy = row.key().substring(0, row.key().indexOf(':'));
            String wanted = row.pending().path("termParent").asText();
            backfilled.add(row.key() + " "
                    + asImporter(site, () -> {
                        Optional<TermSnapshot> parent = terms.exists(taxonomy, wanted, OptionalLong.empty());
                        if (parent.isEmpty()) {
                            return "not found";
                        }
                        try {
                            termImports.setParent(
                                    TermId.of(row.term()), parent.get().id());
                            return "set";
                        } catch (TermException refused) {
                            return refused.code();
                        }
                    }));
        }
        assertThat(backfilled)
                .containsExactly(
                        "category:115 term_parent_loop",
                        "category:131 not found",
                        "category:137 set",
                        "category:154 not found",
                        "genre:301 set",
                        "genre:324 term_parent_loop");
        Map<String, TermWorld.Term> after = TermWorld.terms(dataSource, site);
        assertThat(TermWorld.parentSlug(after, after.get("category/late-kid"))).isEqualTo("late-parent");
        assertThat(TermWorld.parentSlug(after, after.get("genre/rock-sub"))).isEqualTo("rock");
    }

    @Test
    void aSecondImportOfTheShapesAddsNothing() throws Exception {
        existing(site, "category", "Uncategorized", "uncategorized");
        existing(site, "post_tag", "T1 original", "t1");
        existing(site, "category", "Alpha Beta", "ab-slug");
        existing(site, "category", "Parent Name", "pslug");
        existing(site, "category", "Existing & Co", "existing-co");
        existing(site, "category", "R & D", "research");
        ImportId first = run(site, TermWorld.edge());
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);

        ImportId second = run(site, TermWorld.edge());

        assertThat(TermWorld.terms(dataSource, site)).isEqualTo(stored);
        assertThat(TermWorld.rows(dataSource, site)).isEqualTo(rows);
        ImportStatus status = status(site, second);
        assertThat(status.counts()).containsEntry("terms_mapped", (long) rows.size());
        assertThat(status.counts()).doesNotContainKeys("terms_created", "terms_reused");
        // what could not be imported is tried, and reported, again; what was said about a term that is there is not
        assertThat(status.problems())
                .isEqualTo(status(site, first).problems().stream()
                        .filter(problem -> problem.code().equals("term_failed"))
                        .toList());
    }

    @Test
    void aMappedTermThatWasDeletedIsImportedAgain() throws Exception {
        existing(site, "category", "Uncategorized", "uncategorized");
        existing(site, "post_tag", "T1 original", "t1");
        run(site, AuthorWorld.fixture());
        Map<String, TermWorld.Term> first = TermWorld.terms(dataSource, site);
        long kid = first.get("category/kid").id();
        long t1 = first.get("post_tag/t1").id();
        Jdbc.update(dataSource, "delete from qw_term where id in (?, ?)", kid, t1);

        ImportId again = run(site, AuthorWorld.fixture());

        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);
        TermWorld.Term newKid = stored.get("category/kid");
        assertThat(newKid.id()).isNotEqualTo(kid);
        assertThat(TermWorld.parentSlug(stored, newKid)).isEqualTo("parent-cat");
        assertThat(rows.get("category:32")).isEqualTo(new TermWorld.Row("category:32", newKid.id(), true, null));
        // the tag is created now, with the export's name
        TermWorld.Term newT1 = stored.get("post_tag/t1");
        assertThat(newT1.name()).isEqualTo("T1 renamed");
        assertThat(rows.get("post_tag:40")).isEqualTo(new TermWorld.Row("post_tag:40", newT1.id(), true, null));
        assertThat(rows).hasSize(9);
        assertThat(stored).hasSize(first.size());
        assertThat(status(site, again).counts())
                .containsEntry("terms_created", 2L)
                .containsEntry("terms_mapped", 7L);
    }

    @Test
    void anotherSiteGetsItsOwnTerms() throws Exception {
        run(site, AuthorWorld.fixture());
        Map<String, TermWorld.Term> here = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> hereRows = TermWorld.rows(dataSource, site);
        SiteId other = TestData.site(dataSource);
        TestData.member(dataSource, other, importer, "[\"administrator\"]");

        ImportId id = run(other, AuthorWorld.fixture());

        Map<String, TermWorld.Term> there = TermWorld.terms(dataSource, other);
        assertThat(there.keySet()).isEqualTo(here.keySet());
        assertThat(there.values()).extracting(TermWorld.Term::id).doesNotContainAnyElementsOf(ids(here));
        assertThat(TermWorld.parentSlug(there, there.get("category/kid"))).isEqualTo("parent-cat");
        assertThat(TermWorld.rows(dataSource, other).values())
                .extracting(TermWorld.Row::term)
                .containsExactlyInAnyOrderElementsOf(ids(there));
        assertThat(status(other, id).counts()).containsEntry("terms_created", 9L);
        // the first site is as it was
        assertThat(TermWorld.terms(dataSource, site)).isEqualTo(here);
        assertThat(TermWorld.rows(dataSource, site)).isEqualTo(hereRows);
    }

    @Test
    void aJobTakenUpAgainGoesOnAfterItsLastBatch() throws Exception {
        // while the second batch runs, another worker takes the job over: that batch is not written
        List<ImportId> running = new ArrayList<>();
        AtomicBoolean taken = new AtomicBoolean();
        probe.whenCreated(created -> {
            if (created.term().slug().equals("dup") && taken.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get(0).value());
            }
        });
        worker.stopForTest();
        ImportId id = start(site, TermWorld.edge());
        running.add(id);
        worker.startForTest();
        long deadline = System.nanoTime() + AuthorWorld.WAIT.toNanos();
        while (System.nanoTime() < deadline && !taken.get()) {
            Thread.sleep(20);
        }
        assertThat(taken).isTrue();
        Thread.sleep(1_000);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        // the first batch is there, whole, and nothing of the second
        Map<String, TermWorld.Term> partial = TermWorld.terms(dataSource, site);
        assertThat(partial.keySet())
                .containsExactly(
                        "category/cats-dogs",
                        "category/fish-chips",
                        "category/salt-pepper",
                        "category/a-b",
                        "category/bold",
                        "category/quotes",
                        "category/alpha-beta");
        assertThat(TermWorld.rows(dataSource, site)).hasSize(7);
        assertThat(Jdbc.count(dataSource, "select position from qw_import_job where id = ?", id.value()))
                .isEqualTo(7);

        // the job's heartbeat grows old and it is taken up again
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        // every term once, and the counts are those of the terms and rows there are
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        Map<String, TermWorld.Row> rows = TermWorld.rows(dataSource, site);
        long created = rows.values().stream().filter(TermWorld.Row::created).count();
        assertThat(created).isEqualTo(stored.size());
        ImportStatus status = status(site, id);
        assertThat(status.counts())
                .containsEntry("terms_created", created)
                .containsEntry("terms_reused", rows.size() - created);
        assertThat(stored.get("category/dup").meta()).isEqualTo(TermWorld.json("{\"k\":[\"v1\"]}"));
    }

    @Test
    void aTermThatCannotBeStoredIsLeftOutAlone() throws Exception {
        // an observer of the application fails every transaction that creates this term
        probe.whenCreated(created -> {
            if (created.term().slug().equals("kid")) {
                throw new IllegalStateException("no kid");
            }
        });

        ImportId id = run(site, AuthorWorld.fixture());

        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        assertThat(stored.keySet())
                .containsExactly(
                        "category/news",
                        "category/parent-cat",
                        "category/uncategorized",
                        "post_tag/t1",
                        "post_tag/t2",
                        "genre/rock-sub",
                        "genre/rock",
                        "post_format/post-format-gallery");
        assertThat(stored.get("category/news").meta()).isEqualTo(TermWorld.json("{\"color\":[\"red\"]}"));
        assertThat(TermWorld.rows(dataSource, site)).hasSize(8).doesNotContainKey("category:32");
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("terms_created", 8L).containsEntry("terms_failed", 1L);
        assertThat(status.problems())
                .containsExactly(
                        ImportProblem.about("term_failed", "kid", FAILED_CATEGORY + "kid"),
                        ImportProblem.about("term_failed", "X", "Failed to import mystery X"));
    }

    @Test
    void whenTermAfterTermCannotBeStoredTheImportStops() throws Exception {
        // every transaction that creates a term fails, as when the database is in trouble
        probe.whenCreated(created -> {
            throw new IllegalStateException("no terms today");
        });

        ImportId id = start(site, AuthorWorld.fixture());

        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("FAILED");
        // four entries were left out one by one; the fifth in a row stopped the import
        assertThat(TermWorld.terms(dataSource, site)).isEmpty();
        assertThat(TermWorld.rows(dataSource, site)).isEmpty();
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsOnly(Map.entry("terms_failed", 4L));
        assertThat(status.problems())
                .extracting(ImportProblem::code, ImportProblem::message)
                .containsExactly(
                        Tuple.tuple("term_failed", FAILED_CATEGORY + "news"),
                        Tuple.tuple("term_failed", FAILED_CATEGORY + "parent-cat"),
                        Tuple.tuple("term_failed", FAILED_CATEGORY + "kid"),
                        Tuple.tuple("term_failed", FAILED_CATEGORY + "uncategorized"),
                        Tuple.tuple("quarkword_import_failed", "The import stopped on an unexpected error."));

        // once terms can be stored again, a new import brings them all
        probe.reset();
        ImportId again = run(site, AuthorWorld.fixture());
        assertThat(TermWorld.terms(dataSource, site)).hasSize(9);
        assertThat(status(site, again).counts()).containsOnly(Map.entry("terms_created", 9L));
    }

    @Test
    void termsTheUserMayNotCreateAreReported() throws Exception {
        ImportSource export = TermWorld.export(
                "http://guarded.example.test",
                TermWorld.term(1L, "guarded", "locked", "", "Locked", List.of("k", "v")),
                TermWorld.term(2L, "genre", "open", "", "Open"));

        ImportId id = run(site, export);

        assertThat(TermWorld.terms(dataSource, site).keySet()).containsExactly("genre/open");
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("terms_created", 1L).containsEntry("terms_failed", 1L);
        assertThat(status.problems())
                .containsExactly(ImportProblem.about("term_failed", "Locked", "Failed to import guarded Locked"));
        assertThatThrownBy(() -> asImporter(
                        site,
                        () -> terms.create(
                                "guarded", TermChanges.builder().name("Mine").build())))
                .isInstanceOf(io.quarkus.security.ForbiddenException.class);
    }

    @Test
    void aRegisteredKeyIsSanitizedAndARefusedValueIsReported() throws Exception {
        ImportSource export = TermWorld.export(
                "http://ratings.example.test",
                TermWorld.term(
                        1L, "genre", "rated", "", "Rated", List.of("rating", "5", "rating", "five", "color", "red")),
                TermWorld.term(2L, "genre", "plain", "", "Plain", List.of("color", "blue")));

        ImportId id = run(site, export);

        // the term is there with what could be stored; the value its sanitizer refused is reported
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        assertThat(stored.get("genre/rated").meta()).isEqualTo(TermWorld.json("{\"rating\":[5],\"color\":[\"red\"]}"));
        assertThat(stored.get("genre/plain").meta()).isEqualTo(TermWorld.json("{\"color\":[\"blue\"]}"));
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsOnly(Map.entry("terms_created", 2L));
        assertThat(status.problems())
                .containsExactly(ImportProblem.about(
                        "term_meta_failed",
                        "rating",
                        "The meta value rating of the genre term Rated could not be stored and was left out."));
    }

    // helpers

    /**
     * The site's terms are WordPress's after its run: the same taxonomies and slugs, each with WordPress's name,
     * description, parent and meta.
     *
     * @param wordpressOnly terms only WordPress has, as {@code <taxonomy>/<slug>}
     * @param hereOnly terms only this site has
     * @param noParent terms that have a parent in WordPress and none here
     * @param keptText meta keys whose value is the export's text here and something else in WordPress
     */
    private void assertSameTerms(
            JsonNode wordpress,
            Set<String> wordpressOnly,
            Set<String> hereOnly,
            Set<String> noParent,
            Map<String, Kept> keptText) {
        Map<String, JsonNode> expected = new LinkedHashMap<>(TermWorld.wordpressTerms(wordpress));
        assertThat(expected.keySet()).containsAll(wordpressOnly);
        assertThat(hereOnly).noneMatch(expected::containsKey);
        expected.keySet().removeAll(wordpressOnly);
        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        Set<String> shared = new LinkedHashSet<>(stored.keySet());
        assertThat(shared).containsAll(hereOnly);
        shared.removeAll(hereOnly);
        assertThat(shared).containsExactlyInAnyOrderElementsOf(expected.keySet());
        Set<String> emptied = new LinkedHashSet<>();
        for (Map.Entry<String, JsonNode> entry : expected.entrySet()) {
            String key = entry.getKey();
            JsonNode theirs = entry.getValue();
            TermWorld.Term ours = stored.get(key);
            assertThat(ours.name())
                    .as("name of %s", key)
                    .isEqualTo(theirs.path("name").asText());
            assertThat(ours.description())
                    .as("description of %s", key)
                    .isEqualTo(theirs.path("description").asText());
            String theirParent = TermWorld.wordpressParentSlug(wordpress, theirs);
            if (noParent.contains(key)) {
                assertThat(theirParent).as("WordPress's parent of %s", key).isNotNull();
                assertThat(ours.parent()).as("parent of %s", key).isNull();
            } else {
                assertThat(TermWorld.parentSlug(stored, ours))
                        .as("parent of %s", key)
                        .isEqualTo(theirParent);
            }
            Map<String, List<String>> theirMeta = new LinkedHashMap<>();
            for (Map.Entry<String, String> row : TermWorld.wordpressMeta(wordpress, theirs)) {
                theirMeta
                        .computeIfAbsent(row.getKey(), name -> new ArrayList<>())
                        .add(row.getValue());
            }
            List<String> ourKeys = new ArrayList<>();
            ours.meta().fieldNames().forEachRemaining(ourKeys::add);
            assertThat(ourKeys).as("meta keys of %s", key).containsExactlyInAnyOrderElementsOf(theirMeta.keySet());
            for (Map.Entry<String, List<String>> meta : theirMeta.entrySet()) {
                JsonNode values = ours.meta().get(meta.getKey());
                assertThat(values.size())
                        .as("values of %s %s", key, meta.getKey())
                        .isEqualTo(meta.getValue().size());
                for (int i = 0; i < values.size(); i++) {
                    String theirValue = meta.getValue().get(i);
                    if (keptText.containsKey(meta.getKey())) {
                        Kept kept = keptText.get(meta.getKey());
                        assertThat(theirValue)
                                .as("WordPress's %s", meta.getKey())
                                .isEqualTo(kept.wordpress());
                        assertThat(values.get(i)).as(meta.getKey()).isEqualTo(TextNode.valueOf(kept.here()));
                        emptied.add(meta.getKey());
                    } else {
                        assertSameStored(key + " " + meta.getKey(), values.get(i), theirValue);
                    }
                }
            }
        }
        assertThat(emptied).isEqualTo(keptText.keySet());
    }

    /**
     * {@code ours} is the value WordPress stored as {@code theirs}: equal as WordPress compares stored values, a
     * scalar as PHP's text of it, an array or object after reading its serialized form.
     */
    private static void assertSameStored(String what, JsonNode ours, String theirs) {
        if (theirs == null) {
            assertThat(ours.isNull()).as(what).isTrue();
            return;
        }
        MaybeUnserializeResult read = WordPressSerialization.tryMaybeUnserialize(theirs);
        if (read instanceof MaybeUnserializeResult.Parsed parsed) {
            assertThat(ours).as(what).isEqualTo(TermWorld.json(parsed.value().toJson()));
        } else if (ours.isBoolean()) {
            assertThat(ours.asBoolean() ? "1" : "").as(what).isEqualTo(theirs);
        } else if (ours.isNumber()) {
            assertThat(ours.decimalValue()).as(what).isEqualByComparingTo(new BigDecimal(theirs));
        } else {
            assertThat(ours.isTextual()).as(what).isTrue();
            assertThat(ours.asText()).as(what).isEqualTo(theirs);
        }
    }

    private static List<Long> ids(Map<String, TermWorld.Term> terms) {
        return terms.values().stream().map(TermWorld.Term::id).toList();
    }

    /** A term the site had before the import, created as the importer creates one by hand. */
    private TermSnapshot existing(SiteId where, String taxonomy, String name, String slug) throws Exception {
        return asImporter(
                where,
                () -> terms.create(
                        taxonomy, TermChanges.builder().name(name).slug(slug).build()));
    }

    private <T> T asImporter(SiteId where, java.util.concurrent.Callable<T> work) throws Exception {
        return Identities.onSite(where, Identities.user(importer), work);
    }

    private ImportId start(SiteId where, ImportSource export) throws Exception {
        return asImporter(
                where,
                () -> imports.start(
                        where,
                        export,
                        new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty())));
    }

    private ImportId run(SiteId where, ImportSource export) throws Exception {
        ImportId id = start(where, export);
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s", id.value())
                .isEqualTo("DONE");
        return id;
    }

    private ImportStatus status(SiteId where, ImportId id) throws Exception {
        Optional<ImportStatus> status = asImporter(where, () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
