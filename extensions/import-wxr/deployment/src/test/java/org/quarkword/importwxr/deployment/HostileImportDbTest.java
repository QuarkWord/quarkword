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
import org.quarkword.posts.ContentSanitizer;
import org.quarkword.posts.SaveFilters;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermImports;
import org.quarkword.taxonomy.TermMeta;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Hostile exports through a whole import, against the database: many term definitions, deep and looping parents,
 * repeated slugs and ids, huge values and names made of entities; and hostile items: a hundred thousand meta rows,
 * fifty megabytes of content, ten thousand terms on one item, one id written a thousand times, types and statuses
 * nobody has; and hostile attachments: downloads that never end, that crawl, that lie about their length or loop
 * through redirects, a host that never answers, files that are not what their name or type says, and names that
 * climb out of their folder. Every
 * import here must end, done, within the limit its test gives it, about five times what it takes on the slower
 * database; what it leaves in the job's row stays small. A value of the export may hold 64 Mi characters here, twice
 * what it may unless set; a download may take three seconds and hold 64 KB.
 */
class HostileImportDbTest {

    private static final Logger LOG = Logger.getLogger(HostileImportDbTest.class);

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    static final FixtureServer SERVER = FixtureServer.get();

    private static final String FETCH_FAILED = "attachment_fetch_failed";

    /** The files the storage's temporary folder held before the import a test runs. */
    private List<String> temporaryBefore = List.of();

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
                    HostileImportDbTest.class,
                    Genre.class,
                    ItemPhaseSteps.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class,
                    FixtureServer.class,
                    AttachmentWorld.class,
                    AttachmentWorld.Media.class)
            .overrideConfigKey("quarkword.import.max-value-chars", "67108864")
            // attachments come from the fixture server, with three seconds and 64 KB each
            .overrideConfigKey("quarkword.import.fetch.allowed-hosts", SERVER.allowedHosts())
            .overrideConfigKey("quarkword.import.fetch.timeout", "3s")
            .overrideConfigKey("quarkword.import.fetch.max-size", "64K");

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

    @Inject
    ContentSanitizer sanitizer;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        site = TestData.site(dataSource);
        AttachmentWorld.clear(site);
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

    @Test
    void anItemWithAHundredThousandMetaRows() throws Exception {
        // half the rows under keys of their own, half under one key; and rows no post gets
        StringBuilder meta = new StringBuilder();
        for (int i = 0; i < 50_000; i++) {
            meta.append(ItemWorld.meta("key-" + i, "value " + i));
            meta.append(ItemWorld.meta("many", i % 2 == 0 ? "v" + i : "a:1:{i:0;i:" + i + ";}"));
        }
        for (int i = 0; i < 1_000; i++) {
            meta.append(ItemWorld.meta("_edit_lock", "1:" + i));
            meta.append(ItemWorld.meta("", "no key " + i));
            meta.append(ItemWorld.meta("_edit_last", Integer.toString(i + 10)));
        }
        ImportSource export = ItemWorld.export("http://meta.example.test", ItemWorld.item(100L, "Many rows", meta));

        ImportStatus status = run(export, Duration.ofMinutes(2));

        ItemWorld.Post post = ItemWorld.post(dataSource, site, "Many rows");
        assertThat(post.meta().size()).isEqualTo(50_001);
        assertThat(post.meta().get("many")).hasSize(50_000);
        assertThat(post.meta().get("many").get(1)).isEqualTo(TermWorld.json("[1]"));
        assertThat(post.meta().get("key-49999")).isEqualTo(TermWorld.json("[\"value 49999\"]"));
        assertThat(status.counts()).containsEntry("posts_created", 1L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .isEmpty();
        assertThat(AuthorWorld.jobRow(dataSource, status.id()).length()).isLessThan(100_000);

        // found again without the map, the post gets none of the rows it already holds
        Jdbc.update(dataSource, "delete from qw_import_map where site_id = ? and kind = 'post'", site.value());
        ImportStatus again = run(export, Duration.ofMinutes(5));
        assertThat(again.counts()).containsEntry("posts_existing", 1L);
        assertThat(ItemWorld.post(dataSource, site, "Many rows").meta()).isEqualTo(post.meta());
    }

    @Test
    void fiftyMegabytesOfContent() throws Exception {
        // in a network the content is rewritten, then filtered as every import's saves are: nothing of it goes
        AuthorWorld.networkAdmin(dataSource, importer);
        String line = "<p>See <a href=\"http://large.example.test/p\">this</a> and that, " + "again and ".repeat(93)
                + "again.</p>\n";
        String content = line.repeat(50_000);
        assertThat(content.length()).isGreaterThan(50_000_000);
        ImportSource export = ItemWorld.export(
                "http://large.example.test",
                ItemWorld.item(100L, "post", "publish", "Large", content, ""),
                ItemWorld.item(101L, "After", ""));
        String siteUrl = ItemWorld.siteUrl(dataSource, site);

        long started = System.nanoTime();
        ImportId id = Identities.onSite(
                site,
                Identities.user(importer),
                () -> imports.start(
                        site,
                        export,
                        new ImportOptions(false, true, true, Map.of(), Optional.empty(), Optional.empty())));
        Duration limit = Duration.ofMinutes(4);
        assertThat(TermWorld.awaitEnd(dataSource, id, limit)).isEqualTo("DONE");
        LOG.infof(
                "import %d took %d ms",
                id.value(), Duration.ofNanos(System.nanoTime() - started).toMillis());

        // every link of the content points at this site, and the item after the large one is imported too
        String expected = line.replace("http://large.example.test/p", siteUrl + "/p");
        assertThat(Jdbc.count(
                        dataSource,
                        "select char_length(content) from qw_post where site_id = ? and title = 'Large'",
                        site.value()))
                .isEqualTo(expected.length() * 50_000L);
        assertThat(Jdbc.strings(
                        dataSource,
                        "select substring(content, 1, " + expected.length() + ") from qw_post where site_id = ?"
                                + " and title = 'Large'",
                        site.value()))
                .containsExactly(expected);
        assertThat(ItemWorld.post(dataSource, site, "After").content()).isEqualTo("content of After");
    }

    @Test
    void aPostLargerThanAStatementMayBe() throws Exception {
        // 25,000,000 characters of three bytes each: under the limit of a value, over the 64 MB a MySQL statement
        // may be unless the server is set otherwise
        String large = "\u65e5".repeat(25_000_000);
        ImportSource export = ItemWorld.export(
                "http://packet.example.test",
                ItemWorld.item(9001L, "Before", ""),
                ItemWorld.item(9002L, "post", "publish", "Large", large, ItemWorld.meta("m", "of large")),
                ItemWorld.item(9003L, "After", ItemWorld.meta("m", "of after")));

        ImportStatus status = run(export, Duration.ofMinutes(5));

        // the posts around the large one are there on both databases
        List<Object[]> stored = Jdbc.rows(
                dataSource,
                "select id, title, char_length(content) from qw_post where site_id = ? order by id",
                site.value());
        assertThat(stored).extracting(row -> ((Number) row[0]).longValue()).contains(9001L, 9003L);
        if (TestDb.kind().equals("mysql")) {
            // MySQL refuses the statement: the item alone is left out, whole, with WordPress's line for it
            assertThat(stored).hasSize(2);
            assertThat(ItemWorld.rows(dataSource, site).keySet()).containsExactly("9001", "9003");
            assertThat(status.counts()).containsEntry("posts_created", 2L).containsEntry("posts_failed", 1L);
            assertThat(status.problems())
                    .filteredOn(problem -> problem.code().startsWith("post_"))
                    .containsExactly(
                            ImportProblem.about("post_failed", "Large", "Failed to import Post \u201CLarge\u201D"));
        } else {
            assertThat(stored).hasSize(3);
            assertThat(((Number) stored.get(1)[2]).longValue()).isEqualTo(25_000_000L);
            assertThat(status.counts()).containsEntry("posts_created", 3L);
            assertThat(status.counts()).doesNotContainKey("posts_failed");
        }
    }

    @Test
    void megabytesOfFilteredContent() throws Exception {
        // in a network the content goes through the save filters
        String line = "<p onclick=\"x()\">Text <script>alert(1)</script> and <b>bold</b> <a href=\"/x\">x</a></p>\n";
        String content = line.repeat(4_000_000 / line.length());
        ImportSource export = ItemWorld.export(
                "http://filtered.example.test", ItemWorld.item(100L, "post", "publish", "Filtered", content, ""));

        ImportStatus status = run(export, Duration.ofMinutes(3));

        String stored = ItemWorld.post(dataSource, site, "Filtered").content();
        assertThat(stored).isEqualTo(sanitizer.content(content, new SaveFilters(true, true)));
        assertThat(stored)
                .startsWith("<p>Text alert(1) and <b>bold</b> <a href=\"/x\">x</a></p>\n<p>Text ")
                .doesNotContain("<script")
                .doesNotContain("onclick");
        assertThat(stored.length()).isGreaterThan(2_000_000);
        assertThat(status.counts()).containsEntry("posts_created", 1L);
    }

    @Test
    void tenThousandTermsOnOneItem() throws Exception {
        StringBuilder named = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            named.append(ItemWorld.term("post_tag", "tag-" + i, "Tag " + i));
        }
        // and one term ten thousand times
        named.append(ItemWorld.term("category", "same", "Same").repeat(10_000));
        ImportSource export = ItemWorld.export(
                "http://terms.example.test",
                ItemWorld.item(100L, "Many terms", named),
                ItemWorld.item(101L, "Again", ItemWorld.term("post_tag", "tag-9999", "Tag 9999")));

        ImportStatus status = run(export, Duration.ofMinutes(2));

        // an item's first five hundred terms are its terms; the others are left out, with one line for all of them
        ItemWorld.Post post = ItemWorld.post(dataSource, site, "Many terms");
        List<String> assigned = ItemWorld.terms(dataSource, post.id());
        assertThat(assigned).hasSize(500).contains("post_tag/tag-0", "post_tag/tag-499");
        assertThat(ItemWorld.terms(
                        dataSource, ItemWorld.post(dataSource, site, "Again").id()))
                .containsExactly("post_tag/tag-9999");
        assertThat(TermWorld.counts(dataSource, site)).containsOnly(Map.entry("post_tag", 501L));
        assertThat(status.counts()).containsEntry("terms_created", 501L).containsEntry("posts_created", 2L);
        assertThat(status.skipped()).containsEntry("terms_over_limit", 19_500L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .containsExactly(ImportProblem.about(
                        "post_terms_over_limit",
                        "Many terms",
                        "The Post “Many terms” names 20000 terms: the first 500 are imported, the others are"
                                + " left out."));
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_import_map where site_id = ? and kind = 'term'",
                        site.value()))
                .isEqualTo(501);
        assertThat(AuthorWorld.jobRow(dataSource, status.id()).length()).isLessThan(100_000);
    }

    @Test
    void itemAfterItemWithManyTerms() throws Exception {
        // twenty items of two hundred terms each, no two the same: each batch closes once its items name enough
        List<String> items = new ArrayList<>();
        for (int item = 0; item < 20; item++) {
            StringBuilder named = new StringBuilder();
            for (int i = 0; i < 200; i++) {
                named.append(ItemWorld.term("post_tag", "t-" + item + "-" + i, "T " + item + " " + i));
            }
            items.add(ItemWorld.item(200L + item, "Tagged " + item, named));
        }

        ImportStatus status = run(
                ItemWorld.export("http://tagged.example.test", items.toArray(String[]::new)), Duration.ofMinutes(4));

        assertThat(TermWorld.counts(dataSource, site)).containsOnly(Map.entry("post_tag", 4_000L));
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_term_assignment where site_id = ?", site.value()))
                .isEqualTo(4_000);
        assertThat(status.counts()).containsEntry("posts_created", 20L).containsEntry("terms_created", 4_000L);
        assertThat(status.counts()).doesNotContainKey("posts_failed");
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .isEmpty();
    }

    @Test
    void oneIdWrittenAThousandTimes() throws Exception {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            items.add(ItemWorld.item(4242L, "Post " + i, ItemWorld.meta("n", Integer.toString(i))));
        }
        // and an item without an id, a thousand times the same
        for (int i = 0; i < 1_000; i++) {
            items.add(ItemWorld.item(null, "No id", ItemWorld.meta("n", Integer.toString(i))));
        }

        ImportStatus status =
                run(ItemWorld.export("http://same.example.test", items.toArray(String[]::new)), Duration.ofMinutes(1));

        // the first of each is the post, as in WordPress, which takes an id once
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored).hasSize(2);
        assertThat(stored.get(4242L).title()).isEqualTo("Post 0");
        assertThat(stored.get(4242L).meta()).isEqualTo(TermWorld.json("{\"n\":[\"0\"]}"));
        assertThat(ItemWorld.post(dataSource, site, "No id").meta()).isEqualTo(TermWorld.json("{\"n\":[\"0\"]}"));
        assertThat(status.counts()).containsEntry("posts_created", 2L);
        assertThat(status.skipped()).containsEntry("duplicate_id", 1_998L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .isEmpty();
    }

    @Test
    void typesAndStatusesNobodyHas() throws Exception {
        int huge = 1_000_000;
        List<String> items = new ArrayList<>();
        for (int i = 0; i < 80; i++) {
            items.add(ItemWorld.item(1_000L + i, "ghost-type-" + i, "publish", "Ghost " + i, "g", ""));
        }
        items.add(ItemWorld.item(2_000L, "t".repeat(huge), "publish", "Huge type", "g", ""));
        items.add(ItemWorld.item(2_001L, "<script>alert(1)</script>", "publish", "Markup type", "g", ""));
        items.add(ItemWorld.item(2_002L, "post ", "publish", "Padded type", "g", ""));
        items.add(ItemWorld.item(2_003L, "POST", "publish", "Upper type", "g", ""));
        // statuses: one no column holds, and some that are stored as keys are
        items.add(ItemWorld.item(3_000L, "post", "s".repeat(huge), "Huge status", "g", ""));
        items.add(ItemWorld.item(3_001L, "post", "<b>x</b>", "Markup status", "g", ""));
        items.add(ItemWorld.item(3_002L, "post", "Pub Lish!", "Odd status", "g", ""));
        items.add(ItemWorld.item(3_003L, "post", "Publish", "Upper status", "g", ""));
        items.add(ItemWorld.item(3_004L, "post", "trash", "Trashed", "g", ""));
        items.add(ItemWorld.item(3_005L, "post", "inherit", "Inherit", "g", ""));
        items.add(ItemWorld.item(3_006L, "page", "auto-draft", "Auto", "g", ""));
        items.add(ItemWorld.item(3_007L, "post", "publish", "T".repeat(huge), "g", ""));

        ImportStatus status = run(
                ItemWorld.export("http://ghosts.example.test", items.toArray(String[]::new)), Duration.ofSeconds(30));

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.keySet()).containsExactly(3_001L, 3_002L, 3_003L, 3_004L, 3_005L);
        // as WordPress stores the same statuses
        assertThat(stored.get(3_001L).status()).isEqualTo("bxb");
        assertThat(stored.get(3_002L).status()).isEqualTo("publish");
        assertThat(stored.get(3_003L).status()).isEqualTo("publish");
        assertThat(stored.get(3_004L).status()).isEqualTo("trash");
        assertThat(stored.get(3_005L).status()).isEqualTo("inherit");
        // fifty types nobody registered are counted by name, any further ones together
        assertThat(status.skipped().keySet().stream().filter(kind -> kind.startsWith("unknown_type:")))
                .hasSize(51);
        assertThat(status.skipped()).containsEntry("unknown_type:(others)", 34L).containsEntry("auto_draft", 1L);
        assertThat(status.skipped().keySet())
                .allSatisfy(kind -> assertThat(kind.length()).isLessThan(120));
        assertThat(status.counts()).containsEntry("posts_created", 5L).containsEntry("posts_failed", 2L);
        // one line per item left out; none repeats a huge value
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("post_invalid_type"))
                .hasSize(84);
        assertThat(status.problems()).allSatisfy(problem -> {
            assertThat(problem.message().length()).isLessThan(400);
            assertThat(problem.item().orElseThrow().length()).isLessThanOrEqualTo(81);
        });
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("post_failed"))
                .extracting(ImportProblem::message)
                .containsExactly(
                        "Failed to import Post \u201CHuge status\u201D: Could not insert post into the database.",
                        "Failed to import Post \u201C" + "T".repeat(80) + "\u2026\u201D: Could not insert post into the"
                                + " database.");
        assertThat(AuthorWorld.jobRow(dataSource, status.id()).length()).isLessThan(100_000);
    }

    @Test
    void downloadsThatNeverEndOrCrawl() throws Exception {
        // three of them at once: the time one may take bounds them all
        ImportStatus status = fetching(
                ItemWorld.export(
                        "http://endless.example.test",
                        AttachmentWorld.attachment(9001L, "Endless", SERVER.url("/endless.png"), null, ""),
                        AttachmentWorld.attachment(9002L, "Slow", SERVER.url("/slow.png"), null, ""),
                        AttachmentWorld.attachment(9003L, "Stalled", SERVER.rawUrl("/stall.png"), null, ""),
                        ItemWorld.item(9004L, "After", "")),
                Duration.ofSeconds(20));

        String timedOut = "Request failed due to an error: Operation timed out after 3000 milliseconds."
                + " (http_request_failed)";
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FETCH_FAILED))
                .containsExactly(
                        failed("Endless", "Remote file is too large, limit is 64 KB"),
                        failed("Slow", timedOut),
                        failed("Stalled", timedOut));
        nothingStored(status, 3);
        assertThat(ItemWorld.posts(dataSource, site).keySet()).contains(9001L, 9002L, 9003L, 9004L);
    }

    @Test
    void redirectsThatLoopOrLeadAway() throws Exception {
        ImportStatus status = fetching(
                ItemWorld.export(
                        "http://redirects.example.test",
                        AttachmentWorld.attachment(9101L, "Loop", SERVER.url("/loop"), null, ""),
                        AttachmentWorld.attachment(9102L, "Metadata", SERVER.url("/to-metadata"), null, ""),
                        AttachmentWorld.attachment(
                                9103L, "Metadata itself", "http://169.254.169.254/latest/meta-data/x.png", null, ""),
                        AttachmentWorld.attachment(9104L, "File", "file:///etc/passwd", null, ""),
                        AttachmentWorld.attachment(
                                9105L, "User", "http://user:pw@127.0.0.1:" + SERVER.port() + "/noext/blob", null, ""),
                        AttachmentWorld.attachment(9106L, "Other port", "http://127.0.0.1:1/x.png", null, ""),
                        AttachmentWorld.attachment(
                                9107L, "Six", "http://[::1]:" + SERVER.port() + "/noext/blob", null, ""),
                        AttachmentWorld.attachment(9108L, "No URL", "http://exa mple.test/x.png", null, ""),
                        AttachmentWorld.attachment(
                                9109L,
                                "Too long",
                                SERVER.url("/wp-content/uploads/a/" + "u".repeat(2_100) + ".png"),
                                null,
                                "")),
                Duration.ofSeconds(10));

        String refused = "Request failed due to an error: A valid URL was not provided. (http_request_failed)";
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FETCH_FAILED))
                .containsExactly(
                        // five redirects are followed; the sixth answer is no file
                        failed("Loop", "Remote server returned the following unexpected result: Found (302)"),
                        failed("Metadata", refused),
                        failed("Metadata itself", refused),
                        failed("File", refused),
                        failed("User", refused),
                        failed("Other port", refused),
                        failed("Six", refused),
                        failed("No URL", refused),
                        failed("Too long", refused));
        nothingStored(status, 9);
        assertThat(SERVER.requests("/loop")).isEqualTo(6);
    }

    @Test
    void aLengthThatLies() throws Exception {
        ImportStatus status = fetching(
                ItemWorld.export(
                        "http://lies.example.test",
                        // 1000 bytes declared, 100 sent
                        AttachmentWorld.attachment(9201L, "More", SERVER.rawUrl("/lie/more.png"), null, ""),
                        // 50 bytes declared, 100 sent: the half that was declared is no image
                        AttachmentWorld.attachment(9202L, "Less", SERVER.rawUrl("/lie/less.png"), null, "")),
                Duration.ofSeconds(10));

        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FETCH_FAILED))
                .extracting(problem -> problem.item().orElse(""))
                .contains("More");
        // whatever was stored holds no more than was declared
        for (String file : AttachmentWorld.files(site)) {
            assertThat(java.nio.file.Files.size(AttachmentWorld.folder(site).resolve(file)))
                    .as(file)
                    .isLessThanOrEqualTo(50);
        }
        assertThat(ItemWorld.posts(dataSource, site).keySet()).contains(9201L, 9202L);
    }

    @Test
    void filesThatAreNotWhatTheySay() throws Exception {
        ImportStatus status = fetching(
                ItemWorld.export(
                        "http://types.example.test",
                        AttachmentWorld.attachment(9301L, "Php", SERVER.url("/evil.php"), null, ""),
                        // a PHP name from the header, on an image
                        AttachmentWorld.attachment(9302L, "Php header", SERVER.url("/cd?name=evil.php"), null, ""),
                        AttachmentWorld.attachment(
                                9303L, "Php type", SERVER.url("/typed?type=application%2Fx-httpd-php"), null, ""),
                        // markup that calls itself an image, by its type and by its name
                        AttachmentWorld.attachment(
                                9304L, "Html as png", SERVER.url("/typed?type=image%2Fpng&body=html"), null, ""),
                        AttachmentWorld.attachment(9306L, "Double", SERVER.url("/cd?name=shell.php.png"), null, ""),
                        AttachmentWorld.attachment(9307L, "Dotfile", SERVER.url("/cd?name=.htaccess"), null, ""),
                        AttachmentWorld.attachment(9308L, "Trailing dot", SERVER.url("/cd?name=evil.php."), null, ""),
                        AttachmentWorld.attachment(
                                9309L, "Trailing blank", SERVER.url("/cd?name=evil.php%20"), null, ""),
                        AttachmentWorld.attachment(9310L, "Upper", SERVER.url("/cd?name=EVIL.PHP"), null, ""),
                        AttachmentWorld.attachment(9311L, "Null", SERVER.url("/cd?name=evil.php%2500.png"), null, "")),
                Duration.ofSeconds(10));

        String refused = "Sorry, you are not allowed to upload this file type.";
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FETCH_FAILED))
                .extracting(problem -> problem.item().orElse(""), ImportProblem::message)
                .contains(
                        Tuple.tuple("Php", failed("Php", refused).message()),
                        Tuple.tuple("Php header", failed("Php header", refused).message()),
                        Tuple.tuple("Php type", failed("Php type", refused).message()),
                        Tuple.tuple(
                                "Html as png", failed("Html as png", refused).message()),
                        Tuple.tuple("Dotfile", failed("Dotfile", refused).message()),
                        Tuple.tuple(
                                "Trailing blank",
                                failed("Trailing blank", refused).message()),
                        Tuple.tuple("Upper", failed("Upper", refused).message()));
        // what is stored is an image, under a name no server runs
        Map<Long, AttachmentWorld.Media> media = AttachmentWorld.media(dataSource, site);
        assertThat(media.values()).allSatisfy(row -> assertThat(row.mimeType()).isEqualTo("image/png"));
        assertThat(AttachmentWorld.files(site))
                .allSatisfy(file -> assertThat(file).endsWith(".png").doesNotContain(".php."));
        assertThat(media.keySet()).doesNotContain(9301L, 9302L, 9303L, 9304L, 9307L, 9309L, 9310L);
    }

    @Test
    void namesThatClimbOutOfTheirFolder() throws Exception {
        // every name holds "qwclimb", so that a file of this test is known wherever it lands
        List<String> names = List.of(
                "../../../../etc/qwclimb-up.png",
                "..%5C..%5C..%5Cqwclimb-back.png",
                "%2Fabs%2Fqwclimb-absolute.png",
                "a%2Fb%2Fc%2Fqwclimb-nested.png",
                "....%2F%2F....%2F%2Fqwclimb-dots.png",
                "qwclimb-tab%09name.png",
                "qwclimb-sp%20ace.png",
                "%E2%80%AEgnp.qwclimb.exe.png",
                "qwclimb-" + "n".repeat(1_800) + ".png",
                "CON.qwclimb.png",
                "-rf.qwclimb.png",
                "~qwclimb-home.png",
                "$(qwclimb).png",
                "qwclimb-semi;colon.png");
        List<String> items = new ArrayList<>();
        long id = 9400;
        for (String name : names) {
            items.add(AttachmentWorld.attachment(++id, "Name " + id, SERVER.url("/cd?name=" + name), null, ""));
        }
        // and the same through the URL's last segment, and through the folder the export names
        items.add(AttachmentWorld.attachment(
                ++id, "Encoded", SERVER.url("/wp-content/uploads/a/..%2F..%2F..%2Fqwclimb-encoded.png"), null, ""));
        items.add(AttachmentWorld.attachment(
                ++id,
                "Folder",
                SERVER.url("/wp-content/uploads/a/qwclimb-folder.png"),
                null,
                ItemWorld.meta("_wp_attached_file", "../../../../../qwclimb-folder.png")));
        items.add(AttachmentWorld.attachment(
                ++id,
                "Folder two",
                SERVER.url("/wp-content/uploads/a/qwclimb-folder-two.png"),
                null,
                ItemWorld.meta("_wp_attached_file", "2019/03/../../../../qwclimb-folder-two.png")));

        ImportStatus status = fetching(
                ItemWorld.export("http://climb.example.test", items.toArray(String[]::new)), Duration.ofSeconds(20));

        // every stored file is in the folder of its date, or of the month the export names, and nowhere else
        List<String> files = AttachmentWorld.files(site);
        assertThat(files).isNotEmpty().allSatisfy(file -> {
            assertThat(file.startsWith("2020/01/") || file.startsWith("2019/03/"))
                    .as(file)
                    .isTrue();
            assertThat(file.substring(8)).as(file).doesNotContain("/").doesNotContain("\\");
        });
        assertThat(files).contains("2019/03/qwclimb-folder-two.png", "2020/01/qwclimb-folder.png");
        assertThat(climbed()).as("files of this test outside the site's folder").isEmpty();
        assertThat(status.counts().getOrDefault("attachments_created", 0L)
                        + status.counts().getOrDefault("attachments_without_file", 0L))
                .isEqualTo(items.size());
        assertThat(AuthorWorld.jobRow(dataSource, status.id()).length()).isLessThan(100_000);
    }

    /** The files named by the climbing test anywhere under the module's build folder but in the site's own folder. */
    private List<String> climbed() throws java.io.IOException {
        java.nio.file.Path root = AttachmentWorld.MEDIA.toAbsolutePath().getParent();
        java.nio.file.Path own = AttachmentWorld.folder(site).toAbsolutePath();
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(root)) {
            return walk.filter(file -> file.getFileName().toString().contains("qwclimb"))
                    .filter(file -> !file.startsWith(own))
                    .map(java.nio.file.Path::toString)
                    .sorted()
                    .toList();
        }
    }

    @Test
    void attachmentAfterAttachmentThatIsRefused() throws Exception {
        // the file is stored, then the post is refused for its ping status: the attachment is tried again without its
        // file, and refused again; ten in a row, and the import goes on
        List<String> items = new ArrayList<>();
        for (long i = 1; i <= 10; i++) {
            items.add(AttachmentWorld.attachment(
                            9500 + i,
                            "Refused " + i,
                            SERVER.url("/wp-content/uploads/r/refused-" + i + ".png"),
                            null,
                            "")
                    .replace(
                            "<wp:ping_status><![CDATA[closed]]></wp:ping_status>",
                            "<wp:ping_status><![CDATA[" + "s".repeat(25) + "]]></wp:ping_status>"));
        }
        items.add(AttachmentWorld.attachment(9520L, "Fine", SERVER.url("/wp-content/uploads/r/fine.png"), null, ""));

        ImportStatus status = fetching(
                ItemWorld.export("http://refused.example.test", items.toArray(String[]::new)), Duration.ofSeconds(15));

        assertThat(status.counts()).containsEntry("attachments_created", 1L);
        assertThat(AttachmentWorld.files(site)).containsExactly("2020/01/fine.png");
        assertThat(AttachmentWorld.media(dataSource, site).keySet()).containsExactly(9520L);
        // each is reported with the reason it was refused for, and none counts as a failure of the server
        assertThat(status.counts()).containsEntry("posts_failed", 10L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("post_failed"))
                .hasSize(10)
                .allSatisfy(problem -> assertThat(problem.message())
                        .isEqualTo("Failed to import Media \u201C"
                                + problem.item().orElseThrow() + "\u201D: Could not insert post into the database."));
    }

    @Test
    void nineHundredAttachmentsOnAHostThatDoesNotAnswer() throws Exception {
        // every download would wait its three seconds: after five in a row the host is given up
        List<String> items = new ArrayList<>();
        for (long i = 1; i <= 900; i++) {
            items.add(AttachmentWorld.attachment(20_000 + i, "Dead " + i, SERVER.rawUrl("/stall.png"), null, ""));
        }
        // a host that answers, after them: it is still asked
        items.add(
                AttachmentWorld.attachment(21_500L, "Alive", SERVER.url("/wp-content/uploads/d/alive.png"), null, ""));
        long asked = SERVER.requests("/stall.png");

        ImportStatus status = fetching(
                ItemWorld.export("http://dead.example.test", items.toArray(String[]::new)), Duration.ofSeconds(100));

        // two rounds of four were tried; the other 892 were not
        assertThat(SERVER.requests("/stall.png") - asked).isEqualTo(8);
        assertThat(status.counts())
                .containsEntry("attachments_without_file", 900L)
                .containsEntry("attachments_created", 1L);
        assertThat(AttachmentWorld.files(site)).containsExactly("2020/01/alive.png");
        List<ImportProblem> problems = status.problems().stream()
                .filter(problem -> problem.code().equals(FETCH_FAILED))
                .toList();
        assertThat(problems).hasSize(900);
        assertThat(problems.subList(0, 8))
                .allSatisfy(problem ->
                        assertThat(problem.message()).contains("Operation timed out after 3000 milliseconds."));
        assertThat(problems.subList(8, 900))
                .allSatisfy(problem -> assertThat(problem.message())
                        .isEqualTo(
                                "Failed to import Media \u201C" + problem.item().orElseThrow()
                                        + "\u201D: Request failed due to an error: The host did not answer the last 5"
                                        + " downloads; this one was not tried. (http_request_failed)"));
        assertThat(ItemWorld.posts(dataSource, site)).hasSize(901);
        assertThat(temporaryFiles()).isEqualTo(temporaryBefore);
    }

    @Test
    void aHundredAttachments() throws Exception {
        List<String> items = new ArrayList<>();
        for (long i = 1; i <= 100; i++) {
            items.add(AttachmentWorld.attachment(
                    9600 + i, "Many " + i, SERVER.url("/wp-content/uploads/m/many-" + i + ".png"), null, ""));
        }

        ImportStatus status = fetching(
                ItemWorld.export("http://many.example.test", items.toArray(String[]::new)), Duration.ofSeconds(75));

        assertThat(status.counts()).containsEntry("attachments_created", 100L);
        assertThat(AttachmentWorld.files(site)).hasSize(100);
        // no fetched file is left in the storage's temporary folder
        assertThat(temporaryFiles()).isEqualTo(temporaryBefore);
    }

    private static ImportProblem failed(String title, String reason) {
        return ImportProblem.about(FETCH_FAILED, title, "Failed to import Media \u201C" + title + "\u201D: " + reason);
    }

    /** No file and no media row; {@code posts} attachment posts without a file; no fetched file left behind. */
    private void nothingStored(ImportStatus status, long posts) {
        assertThat(AttachmentWorld.files(site)).isEmpty();
        assertThat(AttachmentWorld.media(dataSource, site)).isEmpty();
        assertThat(status.counts()).containsEntry("attachments_without_file", posts);
        assertThat(status.counts()).doesNotContainKey("attachments_created");
        assertThat(temporaryFiles()).isEqualTo(temporaryBefore);
    }

    /** The files in the storage's temporary folder. */
    private static List<String> temporaryFiles() {
        java.nio.file.Path folder = AttachmentWorld.MEDIA.resolve(".tmp");
        if (!java.nio.file.Files.isDirectory(folder)) {
            return List.of();
        }
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Imports {@code export}, fetching its attachments, and answers how the job ended: done, within {@code limit}. */
    private ImportStatus fetching(ImportSource export, Duration limit) throws Exception {
        temporaryBefore = temporaryFiles();
        return run(export, limit, true);
    }

    /** Imports {@code export} and answers how the job ended: done, within {@code limit}. */
    private ImportStatus run(ImportSource export, Duration limit) throws Exception {
        return run(export, limit, false);
    }

    private ImportStatus run(ImportSource export, Duration limit, boolean fetch) throws Exception {
        long started = System.nanoTime();
        ImportId id = Identities.onSite(
                site,
                Identities.user(importer),
                () -> imports.start(
                        site,
                        export,
                        new ImportOptions(fetch, false, true, Map.of(), Optional.empty(), Optional.empty())));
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
