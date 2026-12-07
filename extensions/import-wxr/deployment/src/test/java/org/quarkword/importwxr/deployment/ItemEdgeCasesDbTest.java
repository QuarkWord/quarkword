package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.lib.phpserialize.MaybeUnserializeResult;
import org.quarkword.lib.phpserialize.WordPressSerialization;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Item shapes against WordPress's recorded imports of the same exports, on a single site in the Europe/Paris time
 * zone, as WordPress's site was: dates that are given, missing, zero or no dates; statuses, types, parents, ids,
 * authors and fields at their edges; the terms and meta of items. Where QuarkWord differs on purpose, the test names
 * the item and both outcomes.
 */
class ItemEdgeCasesDbTest {

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    private static final DateTimeFormatter TEXT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
            ItemEdgeCasesDbTest.class,
            Genre.class,
            ItemPhaseSteps.class,
            ItemWorld.class,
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
    FakeUserProvisioner idp;

    @Inject
    Posts posts;

    @Inject
    Terms terms;

    SiteId site;

    /** The importing user: an administrator of the site. */
    UserId importer;

    @BeforeEach
    void aSiteInParis() throws Exception {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        site = TestData.site(dataSource);
        TestData.siteOption(dataSource, site, "timezone_string", "\"Europe/Paris\"");
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
        TermSnapshot uncategorized = existing("category", "Uncategorized", "uncategorized");
        TestData.siteOption(
                dataSource,
                site,
                "default_category",
                Long.toString(uncategorized.id().value()));
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void datesStatusesAndSlugs() throws Exception {
        // the site as WordPress's run found it: a post that holds the slug two items ask for
        asImporter(() -> posts.create(PostChanges.builder()
                .title("Occupies same")
                .slug("same")
                .status("publish")
                .content("x")
                .build()));
        Instant before = Instant.now().minusSeconds(2);

        ImportId id = run(ItemWorld.f2(), true);

        JsonNode wordpress = ItemWorld.wordpress("f2a");
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(wordpress);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);

        // in July Paris is two hours ahead: a post without a GMT date gets it from its local date
        assertThat(stored.get(400L).publishedAt())
                .isEqualTo("2020-07-01 10:00:00")
                .isEqualTo(theirs.get(400L).path("post_date_gmt").asText());
        assertThat(stored.get(401L).publishedAt())
                .isEqualTo("2020-07-01 10:00:00")
                .isEqualTo(theirs.get(401L).path("post_date_gmt").asText());
        // an item without a date is dated when it is imported
        assertThat(LocalDateTime.parse(stored.get(408L).publishedAt(), TEXT).toInstant(ZoneOffset.UTC))
                .isBetween(before, Instant.now().plusSeconds(2));
        assertThat(theirs.get(408L).path("post_date_gmt").asText()).startsWith("2026-");

        // a status that is not given is the type's: open for a post, closed for a page
        assertThat(stored.get(402L).commentStatus()).isEqualTo("open");
        assertThat(stored.get(403L).commentStatus()).isEqualTo("closed");
        assertThat(stored.get(403L).pingStatus()).isEqualTo("open");

        // a page is made sticky too, as WordPress's importer makes it
        assertThat(stored.values().stream().filter(ItemWorld.Post::sticky).map(ItemWorld.Post::id))
                .containsExactly(404L);
        assertThat(wordpress.path("sticky").toString()).isEqualTo("[404]");

        // a slug that is taken gets a number
        assertThat(stored.get(410L).slug()).isEqualTo("same-2");
        assertThat(stored.get(411L).slug()).isEqualTo("same-3");
        assertThat(stored.get(413L).menuOrder()).isEqualTo(7);
        assertThat(stored.get(407L).title()).isEqualTo("Back\\slash title");
        assertThat(ItemWorld.terms(dataSource, 412))
                .containsExactly("category/uncategorized", "post_format/post-format-aside")
                .isEqualTo(ItemWorld.wordpressTerms(wordpress, 412));

        // field by field, every post WordPress made is here, but the revision
        Set<Long> compared = new TreeSet<>();
        for (Map.Entry<Long, JsonNode> entry : theirs.entrySet()) {
            JsonNode their = entry.getValue();
            String title = their.path("post_title").asText();
            if (title.equals("Occupies same")
                    || their.path("post_type").asText().equals("revision")) {
                continue;
            }
            ItemWorld.Post ours = stored.get(entry.getKey());
            assertThat(ours).as(title).isNotNull();
            assertSamePost(ours, their, entry.getKey() != 408);
            compared.add(entry.getKey());
        }
        assertThat(compared)
                .containsExactly(400L, 401L, 402L, 403L, 404L, 405L, 407L, 408L, 410L, 411L, 412L, 413L, 414L);

        // a revision is left out and counted (WordPress imports it as a post of the type revision)
        assertThat(theirs.get(406L).path("post_type").asText()).isEqualTo("revision");
        assertThat(stored).doesNotContainKey(406L);
        // its child keeps waiting for a parent the import will not have (WordPress: parent 406)
        assertThat(stored.get(414L).parent()).isNull();
        assertThat(rows.get("414").pending()).isEqualTo(TermWorld.json("{\"parent\":406,\"text\":true}"));
        assertThat(theirs.get(414L).path("post_parent").asText()).isEqualTo("406");

        // a day the calendar does not have fails the item alone, with WordPress's line
        assertThat(stored).doesNotContainKey(409L);
        // the item without a title is taken for the first post of its type with its date, as in WordPress
        assertThat(stored).doesNotContainKey(415L);
        assertThat(rows.get("415")).isEqualTo(new ItemWorld.Row("415", 402, false, null, id.value()));
        ImportStatus status = status(id);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .containsExactly(
                        ImportProblem.about(
                                "post_failed", "Bad date", "Failed to import Post “Bad date”: Invalid date."),
                        ImportProblem.about("post_exists", "", "Post “” already exists."));
        assertThat(ItemWorld.wordpressLines(wordpress))
                .containsSubsequence("Failed to import Post “Bad date”: Invalid date.", "Post “” already exists.");
        assertThat(status.counts())
                .containsEntry("posts_created", 13L)
                .containsEntry("posts_existing", 1L)
                .containsEntry("posts_failed", 1L);
        assertThat(status.skipped()).containsOnly(Map.entry("revision", 1L));
    }

    @Test
    void aSecondImportFindsATitleWithABackslash() throws Exception {
        run(ItemWorld.f2(), true);
        Map<Long, ItemWorld.Post> first = ItemWorld.posts(dataSource, site);

        // without the map, every post is found again by title, date and type
        Jdbc.update(dataSource, "delete from qw_import_map where site_id = ? and kind = 'post'", site.value());
        ImportId id = run(ItemWorld.f2(), true);

        Map<Long, ItemWorld.Post> second = ItemWorld.posts(dataSource, site);
        assertThat(second.values())
                .filteredOn(post -> post.title().equals("Back\\slash title"))
                .hasSize(1);
        // WordPress's second import made the post again
        assertThat(ItemWorld.wordpress("f2b").path("posts"))
                .filteredOn(post -> post.path("post_title").asText().equals("Back\\slash title"))
                .hasSize(2);
        // nothing is made twice here
        assertThat(second.keySet()).isEqualTo(first.keySet());
        ImportStatus status = status(id);
        assertThat(status.counts()).containsEntry("posts_existing", 14L).containsEntry("posts_failed", 1L);
        assertThat(status.counts()).doesNotContainKey("posts_created");
        // the lines WordPress prints for the posts it finds
        List<String> theirLines = ItemWorld.wordpressLines(ItemWorld.wordpress("f2b"));
        for (ImportProblem problem : status.problems()) {
            if (problem.code().equals("post_exists") && !problem.message().contains("Back\\slash")) {
                assertThat(theirLines).contains(problem.message());
            }
        }
    }

    @Test
    void itemShapesAgainstWordPress() throws Exception {
        // the site as WordPress's run found it
        existing("category", "Bare Cat", "bare-cat");
        existing("category", "Named Only", "named-only-slug");
        Instant before = Instant.now().minusSeconds(2);

        ImportId id = run(ItemWorld.edge(), true);

        JsonNode wordpress = ItemWorld.wordpress("items-edge");
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        Map<String, ItemWorld.Post> byTitle = new LinkedHashMap<>();
        stored.values().forEach(post -> byTitle.put(post.title(), post));
        long alice = AuthorWorld.created(dataSource, "alice").value();

        // what WordPress imports and QuarkWord does not, each for its reason
        Set<String> wordpressOnly = Set.of(
                // an hour the day does not have: WordPress stores the zero date for it
                "Hour 25",
                // a year before 1000, which the posts module does not store
                "Year 999",
                // the first minutes of the year 1000 in Paris, which are in 999 by GMT
                "Year 1000");
        // posts whose GMT date WordPress stored as zero although they are published: computed here from the local date
        Map<String, String> computedGmt =
                Map.of("Garbage gmt", "2020-01-02 02:04:05", "Invalid gmt day", "2020-01-02 02:04:05");
        // posts dated when they are imported
        Set<String> datedNow = Set.of("Zero dates", "Dates 0");
        // ids WordPress keeps and QuarkWord does not: not a whole number, or beyond the largest id that is kept
        Set<String> newId = Set.of("Id with letters", "Above int", "Huge id");

        int compared = 0;
        for (JsonNode their : wordpress.path("posts")) {
            String title = their.path("post_title").asText();
            if (wordpressOnly.contains(title)) {
                assertThat(byTitle).as(title).doesNotContainKey(title);
                continue;
            }
            ItemWorld.Post ours = byTitle.get(title);
            assertThat(ours).as("the post titled %s", title).isNotNull();
            assertSamePost(ours, their, !computedGmt.containsKey(title) && !datedNow.contains(title));
            if (computedGmt.containsKey(title)) {
                assertThat(their.path("post_date_gmt").asText()).isEqualTo("0000-00-00 00:00:00");
                assertThat(ours.publishedAt()).as(title).isEqualTo(computedGmt.get(title));
            }
            if (datedNow.contains(title)) {
                assertThat(LocalDateTime.parse(ours.publishedAt(), TEXT).toInstant(ZoneOffset.UTC))
                        .as(title)
                        .isBetween(before, Instant.now().plusSeconds(2));
            }
            // the author: alice's user, or the importing user where WordPress has its own
            assertThat(ours.author())
                    .as("author of %s", title)
                    .isEqualTo(their.path("post_author").asText().equals("2") ? alice : importer.value());
            // the terms
            assertThat(ItemWorld.terms(dataSource, ours.id()))
                    .as("terms of %s", title)
                    .isEqualTo(
                            ItemWorld.wordpressTerms(wordpress, their.path("ID").asLong()));
            // an id is kept as WordPress keeps it, but for the three
            long theirId = their.path("ID").asLong();
            if (newId.contains(title)) {
                assertThat(ours.id()).as(title).isNotEqualTo(theirId);
            } else if (theirId >= 498 && theirId <= 606 && theirId != 552) {
                assertThat(ours.id()).as(title).isEqualTo(theirId);
            }
            compared++;
        }
        assertThat(compared).isEqualTo(wordpress.path("posts").size() - wordpressOnly.size());
        // nothing but what WordPress has
        assertThat(byTitle.keySet())
                .containsExactlyInAnyOrderElementsOf(titles(wordpress).stream()
                        .filter(title -> !wordpressOnly.contains(title))
                        .toList());
        // the id an auto-draft did not take is the next item's; the item with a negative id gets a new one
        assertThat(byTitle.get("Second of id after auto-draft").id()).isEqualTo(552);
        assertThat(byTitle.get("Negative id").id()).isGreaterThan(606);

        // sticky as in WordPress: a private post, a post with a password and a draft
        assertThat(stored.values().stream().filter(ItemWorld.Post::sticky).map(ItemWorld.Post::id))
                .containsExactly(528L, 529L, 583L);
        assertThat(wordpress.path("sticky").toString()).isEqualTo("[528,529,583]");

        // parents: none for a post that names itself (WordPress stores it as its own parent)
        assertThat(byTitle.get("Own parent").parent()).isNull();
        assertThat(rows.get("540").pending()).isEqualTo(TermWorld.json("{\"text\":true}"));
        assertThat(ItemWorld.wordpressPost(wordpress, "Own parent")
                        .path("post_parent")
                        .asText())
                .isEqualTo("540");
        // of two posts that name each other, the second gets the first at once and the first waits for the fix-ups
        assertThat(byTitle.get("Cycle b").parent()).isEqualTo(541);
        assertThat(rows.get("541").pending()).isEqualTo(TermWorld.json("{\"parent\":542,\"text\":true}"));
        assertThat(byTitle.get("Negative parent").parent()).isNull();
        assertThat(rows.get("543").pending()).isEqualTo(TermWorld.json("{\"text\":true}"));
        assertThat(rows.get("544").pending()).isEqualTo(TermWorld.json("{\"parent\":99999,\"text\":true}"));
        // a parent of another type is kept, as in WordPress
        assertThat(byTitle.get("Post under page").parent())
                .isEqualTo(544)
                .isEqualTo(ItemWorld.wordpressPost(wordpress, "Post under page")
                        .path("post_parent")
                        .asLong());

        // the lines WordPress prints, and two more for the items only WordPress imports
        ImportStatus status = status(id);
        List<String> failed = new ArrayList<>();
        List<String> invalidType = new ArrayList<>();
        List<String> termLines = new ArrayList<>();
        for (ImportProblem problem : status.problems()) {
            switch (problem.code()) {
                case "post_failed" ->
                    failed.add(problem.message().substring(0, problem.message().lastIndexOf('”') + 1));
                case "post_invalid_type" -> invalidType.add(problem.message());
                case "term_failed" -> termLines.add(problem.message());
                default -> {}
            }
        }
        List<String> theirLines = ItemWorld.wordpressLines(wordpress);
        List<String> theirFailed = theirLines.stream()
                .filter(line -> line.startsWith("Failed to import Post"))
                .toList();
        List<String> expectedFailed = new ArrayList<>(theirFailed);
        expectedFailed.add(
                expectedFailed.indexOf("Failed to import Post “Month 13”") + 1, "Failed to import Post “Hour 25”");
        expectedFailed.add(
                expectedFailed.indexOf("Failed to import Post “Status long”"), "Failed to import Post “Year 999”");
        expectedFailed.add(
                expectedFailed.indexOf("Failed to import Post “Status long”"), "Failed to import Post “Year 1000”");
        assertThat(failed).containsExactlyElementsOf(expectedFailed);
        // the reasons
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("post_failed"))
                .extracting(problem -> problem.item().orElseThrow() + ": "
                        + problem.message().substring(problem.message().lastIndexOf('”') + 3))
                .containsExactly(
                        "Year zero: Invalid date.",
                        "Year 99999: Invalid date.",
                        "Garbage dates: Invalid date.",
                        "Month 13: Invalid date.",
                        "Hour 25: Invalid date.",
                        "Padded date: Invalid date.",
                        "Year 999: Invalid date.",
                        "Year 1000: Invalid date.",
                        "Status long: Could not insert post into the database.",
                        "Long password: Could not insert post into the database.",
                        "Long ping status: Could not insert post into the database.",
                        "Long guid: Could not insert post into the database.",
                        ": Content, title, and excerpt are empty.");
        // an unknown type is named as written, cut to eighty characters
        List<String> theirInvalid = theirLines.stream()
                .filter(line -> line.contains(": Invalid post type "))
                .map(line -> line.contains("ttttt") ? line.substring(0, line.indexOf("ttttt") + 80) + "…" : line)
                .toList();
        assertThat(invalidType).containsExactlyElementsOf(theirInvalid).hasSize(7);
        assertThat(termLines)
                .containsExactly("Failed to import category Named Only", "Failed to import category ")
                .isEqualTo(theirLines.stream()
                        .filter(line -> line.startsWith("Failed to import category"))
                        .toList());
        assertThat(status.skipped())
                .containsEntry("unknown_type:Post", 1L)
                .containsEntry("unknown_type: post", 1L)
                .containsEntry("unknown_type:", 2L)
                .containsEntry("unknown_type:product", 1L)
                .containsEntry("duplicate_id", 1L)
                .containsEntry("auto_draft", 1L);

        // the meta of the item of meta shapes, row by row as WordPress stored it
        ItemWorld.Post shapes = byTitle.get("Meta shapes");
        Map<String, List<String>> theirMeta = new LinkedHashMap<>();
        for (Map.Entry<String, String> row : ItemWorld.wordpressMeta(wordpress, 600)) {
            theirMeta.computeIfAbsent(row.getKey(), key -> new ArrayList<>()).add(row.getValue());
        }
        List<String> ourKeys = new ArrayList<>();
        shapes.meta().fieldNames().forEachRemaining(ourKeys::add);
        assertThat(ourKeys).containsExactlyInAnyOrderElementsOf(theirMeta.keySet());
        for (Map.Entry<String, List<String>> their : theirMeta.entrySet()) {
            JsonNode values = shapes.meta().get(their.getKey());
            assertThat(values.size())
                    .as(their.getKey())
                    .isEqualTo(their.getValue().size());
            for (int i = 0; i < values.size(); i++) {
                String theirValue = their.getValue().get(i);
                switch (their.getKey()) {
                    // the user alice is here, where WordPress has its user 2
                    case "_edit_last" -> {
                        assertThat(theirValue).isEqualTo("2");
                        assertThat(values.get(i).asLong()).isEqualTo(alice);
                    }
                    // PHP's null as a whole value stays its text; WordPress stores no value
                    case "null" -> {
                        assertThat(theirValue).isNull();
                        assertThat(values.get(i)).isEqualTo(TextNode.valueOf("N;"));
                    }
                    default -> assertSameStored(their.getKey(), values.get(i), theirValue);
                }
            }
        }
        assertThat(shapes.meta().get("_edit_last")).hasSize(4);
        assertThat(shapes.meta().has("_EDIT_LOCK")).isTrue();

        // featured images: what names no post stays as it is (WordPress points it at a post that had no id)
        assertThat(byTitle.get("Thumbnail text").meta()).isEqualTo(TermWorld.json("{\"_thumbnail_id\":[\"abc\"]}"));
        // of two, the last counts
        assertThat(byTitle.get("Two thumbnails").meta()).isEqualTo(TermWorld.json("{\"_thumbnail_id\":[544]}"));
        // an image the import does not have is no image yet: WordPress keeps the export's id, 88888
        assertThat(byTitle.get("Thumbnail absent").meta()).isEqualTo(TermWorld.json("{}"));
        assertThat(rows.get("603").pending()).isEqualTo(TermWorld.json("{\"thumbnail\":88888,\"text\":true}"));
        assertThat(ItemWorld.wordpressMeta(wordpress, 603))
                .extracting(Map.Entry::getValue)
                .containsExactly("88888");
        assertThat(rows.get("604").pending()).isEqualTo(TermWorld.json("{\"thumbnail\":604,\"text\":true}"));
        assertThat(rows.get("605").pending()).isEqualTo(TermWorld.json("{\"thumbnail\":606,\"text\":true}"));
    }

    @Test
    void anotherExportOfTheSameItemsFindsThePostsAsWordPressDoes() throws Exception {
        existing("category", "Bare Cat", "bare-cat");
        existing("category", "Named Only", "named-only-slug");
        run(ItemWorld.edge(), true);
        Map<Long, ItemWorld.Post> first = ItemWorld.posts(dataSource, site);

        // the same items under another address: nothing is mapped, every post is looked for by title, date and type
        String moved = Files.readString(ItemWorld.EDGE, StandardCharsets.UTF_8)
                .replace(
                        "<wp:base_site_url>" + ItemWorld.EDGE_SOURCE + "</wp:base_site_url>",
                        "<wp:base_site_url>http://moved.example.test</wp:base_site_url>");
        ImportId id = run(upload(moved), true);

        ImportStatus status = status(id);
        Set<String> found = new LinkedHashSet<>();
        for (ImportProblem problem : status.problems()) {
            if (problem.code().equals("post_exists")) {
                found.add(problem.message());
            }
        }
        // WordPress's second import of the export, with the long title cut as problems cut it
        Set<String> theirs = new LinkedHashSet<>();
        for (String line : ItemWorld.wordpressLines(ItemWorld.wordpress("items-edge-again"))) {
            if (line.endsWith(" already exists.")) {
                theirs.add(line.contains("TTTTT") ? "Post “" + "T".repeat(80) + "…” already exists." : line);
            }
        }
        Set<String> expected = new LinkedHashSet<>(theirs);
        // not imported here in the first place
        assertThat(expected.remove("Post “Year 999” already exists.")).isTrue();
        assertThat(expected.remove("Post “Year 1000” already exists.")).isTrue();
        // found here by its date without the fraction; WordPress, which rounded the date it stored, makes it again
        assertThat(expected.add("Post “Fractional seconds” already exists.")).isTrue();
        // MySQL's dates end with the year 9999: a post dated in its last hours is not found there, and is made again
        boolean endOfTime = TestDb.kind().equals("mysql");
        if (endOfTime) {
            assertThat(expected.remove("Post “Year 9999” already exists.")).isTrue();
        }
        assertThat(found).containsExactlyInAnyOrderElementsOf(expected);

        // made again, as in WordPress: the two items with the zero date, which no post has
        Map<Long, ItemWorld.Post> second = ItemWorld.posts(dataSource, site);
        List<String> again = new ArrayList<>(second.values().stream()
                .filter(post -> !first.containsKey(post.id()))
                .map(ItemWorld.Post::title)
                .toList());
        assertThat(again.remove("Year 9999")).isEqualTo(endOfTime);
        assertThat(again).containsExactlyInAnyOrder("Zero dates", "Zero local, gmt given");
        assertThat(status.counts()).containsEntry("posts_created", endOfTime ? 3L : 2L);
        // a post that is found gets no meta row it already holds; WordPress doubled every row
        ItemWorld.Post shapes = ItemWorld.post(dataSource, site, "Meta shapes");
        assertThat(shapes.meta()).isEqualTo(first.get(shapes.id()).meta());
        assertThat(ItemWorld.wordpressMeta(ItemWorld.wordpress("items-edge-again"), 600))
                .hasSize(2
                        * ItemWorld.wordpressMeta(ItemWorld.wordpress("items-edge"), 600)
                                .size());
        // and keeps its terms
        ItemWorld.Post jazz = ItemWorld.post(dataSource, site, "Genre child by item");
        assertThat(ItemWorld.terms(dataSource, jazz.id())).containsExactly("category/uncategorized", "genre/jazz");
    }

    @Test
    void alikeItemsSlugsThatAreNothingGuidsAndSkippedHoursAgainstWordPress() throws Exception {
        // the site as WordPress's run found it
        existing("post_tag", "Old Tag", "old-tag");
        existing("genre", "Jazz", "jazz");
        long occupant = asImporter(() -> posts.create(PostChanges.builder()
                        .title("Occupant")
                        .status("publish")
                        .content("here before")
                        .date(LocalDateTime.of(2017, 1, 1, 0, 0))
                        .build()))
                .id()
                .value();

        ImportId id = run(ItemWorld.fix(), true);

        JsonNode wordpress = ItemWorld.wordpress("items-fix");
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        List<ItemWorld.Post> all = new ArrayList<>(stored.values());
        ImportStatus status = status(id);

        // two items without an id that differ in content only: the second finds the first by title, date and type,
        // and the first gets the second's meta and tag, as in WordPress
        ItemWorld.Post same = ItemWorld.post(dataSource, site, "N same");
        JsonNode theirSame = ItemWorld.wordpressPost(wordpress, "N same");
        assertThat(same.content())
                .isEqualTo("first of N same")
                .isEqualTo(theirSame.path("post_content").asText());
        assertThat(same.meta()).isEqualTo(TermWorld.json("{\"which\":[\"first\",\"second\"]}"));
        assertThat(ItemWorld.wordpressMeta(wordpress, theirSame.path("ID").asLong()))
                .extracting(Map.Entry::getValue)
                .containsExactly("first", "second");
        assertThat(ItemWorld.terms(dataSource, same.id()))
                .containsExactly("category/uncategorized", "post_tag/n-second")
                .isEqualTo(
                        ItemWorld.wordpressTerms(wordpress, theirSame.path("ID").asLong()));
        // with the zero date, which no post has, each is a post, as in WordPress
        assertThat(all)
                .filteredOn(post -> post.title().equals("N zero"))
                .extracting(ItemWorld.Post::content)
                .containsExactly("first of N zero", "second of N zero");
        assertThat(wordpress.path("posts"))
                .filteredOn(post -> post.path("post_title").asText().equals("N zero"))
                .hasSize(2);
        // without title and date each is a post too; WordPress gave both items' meta to the post the site had
        assertThat(all)
                .filteredOn(post -> post.title().isEmpty())
                .extracting(ItemWorld.Post::content, post -> post.meta().toString())
                .containsExactly(
                        Tuple.tuple("first untitled undated", "{\"untitled\":[\"first\"]}"),
                        Tuple.tuple("second untitled undated", "{\"untitled\":[\"second\"]}"));
        assertThat(stored.get(occupant).meta()).isEqualTo(TermWorld.json("{}"));
        assertThat(ItemWorld.wordpressMeta(
                        wordpress,
                        ItemWorld.wordpressPost(wordpress, "Occupant")
                                .path("ID")
                                .asLong()))
                .extracting(Map.Entry::getKey)
                .contains("untitled", "untitled");

        // a true repeat, alike in content and excerpt too, is the first item again: left out and counted, so its
        // meta and tag are not added (WordPress finds the post and adds them) ...
        ItemWorld.Post repeat = ItemWorld.post(dataSource, site, "N repeat");
        assertThat(repeat.meta()).isEqualTo(TermWorld.json("{\"repeat\":[\"first\"]}"));
        assertThat(ItemWorld.terms(dataSource, repeat.id())).containsExactly("category/uncategorized");
        long theirRepeat =
                ItemWorld.wordpressPost(wordpress, "N repeat").path("ID").asLong();
        assertThat(ItemWorld.wordpressMeta(wordpress, theirRepeat))
                .extracting(Map.Entry::getValue)
                .containsExactly("first", "second");
        assertThat(ItemWorld.wordpressTerms(wordpress, theirRepeat)).contains("post_tag/n-repeat-tag");
        // ... and with the zero date it is one post (WordPress makes two)
        assertThat(all).filteredOn(post -> post.title().equals("N zero repeat")).hasSize(1);
        assertThat(wordpress.path("posts"))
                .filteredOn(post -> post.path("post_title").asText().equals("N zero repeat"))
                .hasSize(2);
        assertThat(status.skipped()).containsOnly(Map.entry("duplicate_id", 2L));

        // an item's term whose slug is nothing once sanitized is created from its name; WordPress creates none and
        // assigns the oldest term of the taxonomy
        Map<String, TermWorld.Term> terms = TermWorld.terms(dataSource, site);
        assertThat(terms.get("category/bang").name()).isEqualTo("Bang");
        assertThat(terms.get("post_tag/dashes").name()).isEqualTo("Dashes");
        assertThat(terms.get("genre/question").name()).isEqualTo("Question");
        assertThat(ItemWorld.terms(dataSource, 7201)).containsExactly("category/bang");
        assertThat(ItemWorld.terms(dataSource, 7202)).containsExactly("category/uncategorized", "post_tag/dashes");
        assertThat(ItemWorld.terms(dataSource, 7205)).containsExactly("category/uncategorized", "genre/question");
        assertThat(ItemWorld.wordpressTerms(wordpress, 7201)).containsExactly("category/uncategorized");
        assertThat(ItemWorld.wordpressTerms(wordpress, 7202))
                .containsExactly("category/uncategorized", "post_tag/old-tag");
        assertThat(ItemWorld.wordpressTerms(wordpress, 7205)).containsExactly("category/uncategorized", "genre/jazz");
        assertThat(TermWorld.wordpressTerms(wordpress)).doesNotContainKeys("category/bang", "post_tag/dashes");

        // a guid is stored as WordPress stores it
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(wordpress);
        assertThat(stored.get(7211L).guid())
                .isEqualTo("http://old.example.test/?post_type=book&amp;p=7211")
                .isEqualTo(theirs.get(7211L).path("guid").asText());
        assertThat(stored.get(7213L).guid())
                .isEqualTo("http://old.example.test/a%20b")
                .isEqualTo(theirs.get(7213L).path("guid").asText());
        assertThat(stored.get(7214L).guid())
                .isEqualTo("http://old.example.test/?p=7214&amp;x=")
                .isEqualTo(theirs.get(7214L).path("guid").asText());
        // nothing is left of a script URL: the post's own link, here as there
        assertThat(theirs.get(7212L).path("guid").asText()).isEqualTo("http://127.0.0.1:8099/?p=7212");
        assertThat(stored.get(7212L).guid()).startsWith(ItemWorld.siteUrl(dataSource, site) + "/");

        // a local time Paris skips: the GMT date WordPress computed for it, a floating draft, and the GMT date given
        assertThat(stored.get(7221L).publishedAt())
                .isEqualTo("2021-03-28 01:30:00")
                .isEqualTo(theirs.get(7221L).path("post_date_gmt").asText());
        assertThat(stored.get(7222L).publishedAt()).isNull();
        assertThat(theirs.get(7222L).path("post_date_gmt").asText()).isEqualTo("0000-00-00 00:00:00");
        assertThat(stored.get(7223L).publishedAt())
                .isEqualTo("2021-03-28 01:30:00")
                .isEqualTo(theirs.get(7223L).path("post_date_gmt").asText());

        assertThat(status.counts())
                .containsEntry("posts_created", 17L)
                .containsEntry("posts_existing", 1L)
                .containsEntry("terms_created", 4L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .containsExactly(ImportProblem.about("post_exists", "N same", "Post “N same” already exists."));
        assertThat(ItemWorld.wordpressLines(wordpress)).contains("Post “N same” already exists.");

        // found again without the map, as WordPress's second import finds them: the skipped hour too
        Jdbc.update(dataSource, "delete from qw_import_map where site_id = ? and kind = 'post'", site.value());
        ImportId again = run(ItemWorld.fix(), true);
        List<String> found = status(again).problems().stream()
                .filter(problem -> problem.code().equals("post_exists"))
                .map(ImportProblem::message)
                .toList();
        List<String> theirLines = ItemWorld.wordpressLines(ItemWorld.wordpress("items-fix-again"));
        assertThat(found)
                .contains(
                        "Post “Z gap published” already exists.",
                        "Post “Z gap draft” already exists.",
                        "Post “Z gap with gmt” already exists.",
                        "Post “U script guid” already exists.",
                        "Post “Q bang” already exists.",
                        "Post “N repeat” already exists.")
                .allSatisfy(line -> assertThat(theirLines).contains(line));
        // made again: the items no post can be found for, here as there (but the two WordPress gave to another post)
        Map<Long, ItemWorld.Post> second = ItemWorld.posts(dataSource, site);
        assertThat(second.values().stream()
                        .filter(post -> !stored.containsKey(post.id()))
                        .map(ItemWorld.Post::content))
                .containsExactlyInAnyOrder(
                        "first of N zero",
                        "second of N zero",
                        "zero repeat",
                        "first untitled undated",
                        "second untitled undated");
    }

    /**
     * {@code ours} is the post WordPress stored as {@code their}: type, status, title, content, excerpt, slug,
     * password, comment and ping status, menu order and, with {@code gmt}, the GMT date. A guid WordPress generated
     * is the post's own link here as there, each in its site's permalink form.
     */
    private void assertSamePost(ItemWorld.Post ours, JsonNode their, boolean gmt) {
        String title = their.path("post_title").asText();
        assertThat(ours.type())
                .as("type of %s", title)
                .isEqualTo(their.path("post_type").asText());
        assertThat(ours.status())
                .as("status of %s", title)
                .isEqualTo(their.path("post_status").asText());
        assertThat(ours.title()).isEqualTo(title);
        assertThat(ours.content())
                .as("content of %s", title)
                .isEqualTo(their.path("post_content").asText());
        assertThat(ours.excerpt())
                .as("excerpt of %s", title)
                .isEqualTo(their.path("post_excerpt").asText());
        assertThat(ours.slug())
                .as("slug of %s", title)
                .isEqualTo(their.path("post_name").asText());
        assertThat(ours.password())
                .as("password of %s", title)
                .isEqualTo(their.path("post_password").asText());
        assertThat(ours.commentStatus())
                .as("comment status of %s", title)
                .isEqualTo(their.path("comment_status").asText());
        assertThat(ours.pingStatus())
                .as("ping status of %s", title)
                .isEqualTo(their.path("ping_status").asText());
        assertThat(ours.menuOrder())
                .as("menu order of %s", title)
                .isEqualTo(their.path("menu_order").asInt());
        String theirGuid = their.path("guid").asText();
        if (theirGuid.equals("http://127.0.0.1:8099/?p=" + their.path("ID").asText())) {
            assertThat(ours.guid()).as("guid of %s", title).startsWith(ItemWorld.siteUrl(dataSource, site) + "/");
        } else {
            assertThat(ours.guid()).as("guid of %s", title).isEqualTo(theirGuid);
        }
        if (gmt) {
            String theirGmt = their.path("post_date_gmt").asText();
            assertThat(ours.publishedAt())
                    .as("GMT date of %s", title)
                    .isEqualTo(theirGmt.equals("0000-00-00 00:00:00") ? null : theirGmt);
        }
    }

    /**
     * {@code ours} is the value WordPress stored as {@code theirs}: equal as WordPress compares stored values, a
     * scalar as PHP's text of it, an array or object after reading its serialized form.
     */
    private static void assertSameStored(String what, JsonNode ours, String theirs) {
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

    private static List<String> titles(JsonNode run) {
        List<String> titles = new ArrayList<>();
        run.path("posts").forEach(post -> titles.add(post.path("post_title").asText()));
        return titles;
    }

    private static ImportSource upload(String export) throws IOException {
        Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
        Path file = directory.resolve(UUID.randomUUID() + ".xml");
        return new ImportSource.Upload(Files.writeString(file, export, StandardCharsets.UTF_8), "moved.xml");
    }

    /** A term the site had before the import, created as the importer creates one by hand. */
    private TermSnapshot existing(String taxonomy, String name, String slug) throws Exception {
        return asImporter(() -> terms.create(
                taxonomy, TermChanges.builder().name(name).slug(slug).build()));
    }

    private <T> T asImporter(java.util.concurrent.Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.user(importer), work);
    }

    private ImportId run(ImportSource export, boolean preserveIds) throws Exception {
        ImportId id = asImporter(() -> imports.start(
                site,
                export,
                new ImportOptions(false, false, preserveIds, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
        return id;
    }

    private ImportStatus status(ImportId id) throws Exception {
        Optional<ImportStatus> status = asImporter(() -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
