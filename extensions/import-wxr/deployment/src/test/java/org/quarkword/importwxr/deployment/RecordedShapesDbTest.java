package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;

/**
 * Small exports of the shapes where reading decides what an import is, each imported here and compared with what the
 * pinned WordPress importer did with the same file: bytes that are not UTF-8 in every place an item, a term, an author
 * or the channel can hold them; files cut off before, inside and after an item's meta rows and comments; DOCTYPEs of
 * every kind before the root and inside the document; and versions written late, twice, in CDATA or not at all. For
 * the files WordPress imported, its database after the run is in {@code src/test/resources/wordpress/shapes}; for the
 * cut files and the DOCTYPEs that its parser read, its parser's results are written out below; the files it refused
 * are refused here too. Compared: whether the import is refused, the posts by id with their titles and slugs, their
 * meta keys, the terms created, the comments counted, and WordPress's lines among the problems.
 */
class RecordedShapesDbTest {

    private static final Path FILES = Path.of("src/test/resources/wxr/shapes");

    private static final Path RUNS = Path.of("src/test/resources/wordpress/shapes");

    private static final Duration WAIT = Duration.ofSeconds(60);

    /** What WordPress's importer says of a file it refuses. */
    private static final String NOT_WXR = "This does not appear to be a WXR file, missing/invalid WXR version number";

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
            RecordedShapesDbTest.class, ItemWorld.class, TermWorld.class, AuthorWorld.class, AuthorWorld.Log.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    UserId importer;

    /** What an import of a shape left, in the terms both sides share. */
    record Outcome(
            boolean refused,
            Map<Long, String> posts,
            Map<Long, List<String>> meta,
            List<String> terms,
            long comments,
            List<String> lines) {}

    @BeforeEach
    void anAdministrator() throws InterruptedException {
        worker.startForTest();
        clean();
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    private void clean() throws InterruptedException {
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        Jdbc.update(dataSource, "delete from qw_term where site_id = 1 and slug <> 'uncategorized'");
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
    }

    @Test
    void bytesThatAreNotUtf8AreSortedOutPerObjectAsWordPressDoes() throws Exception {
        // a post field: the post is left out; a meta row, a comment, a term: only that; the slug: read as Latin-1;
        // the channel title and an author's name: nothing is left out
        for (String shape : List.of(
                "u-title",
                "u-content",
                "u-excerpt",
                "u-guid",
                "u-overlong",
                "u-surrogate",
                "u-meta",
                "u-comment",
                "u-itemterm",
                "u-category",
                "u-term",
                "u-slug",
                "u-channel",
                "u-author",
                "u-author-mapped")) {
            assertThat(imported(shape)).as(shape).isEqualTo(wordpress(shape));
        }
        // each place is also reported with its line and column
        clean();
        ImportStatus status = run("u-content");
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("wxr:invalid_encoding"))
                .singleElement()
                .satisfies(problem -> {
                    assertThat(problem.line()).isEqualTo(7);
                    assertThat(problem.column()).isPositive();
                });
        // the slug, as WordPress made it
        assertThat(ItemWorld.posts(dataSource, TestData.MAIN).get(602L).slug()).isEqualTo("r-602");
        clean();
        run("u-slug");
        assertThat(ItemWorld.posts(dataSource, TestData.MAIN).get(601L).slug()).isEqualTo("sy");
    }

    @Test
    void cutFilesKeepWhatWordPressKeeps() throws Exception {
        for (String shape : List.of("t-item", "t-meta-cut", "t-author", "t-term", "t-term-after-item-none")) {
            assertThat(imported(shape)).as(shape).isEqualTo(wordpress(shape));
        }
        // what the importer's parser returned for each cut (the importer imports every post it returns): an item cut
        // after its first meta row or comment began is imported with its whole rows; one cut before is not
        Map<Long, String> whole = Map.of(701L, "Whole");
        Map<Long, String> both = new TreeMap<>(Map.of(701L, "Whole", 702L, "Cut"));
        Map<String, Outcome> parsed = new LinkedHashMap<>();
        parsed.put("tc-wp_post_type", outcome(whole, Map.of(), 0));
        parsed.put("tc-term-in-item", outcome(whole, Map.of(), 0));
        parsed.put("tc-wp_postmeta+5", outcome(whole, Map.of(), 0));
        parsed.put("tc-wp_postmeta+14", outcome(both, Map.of(702L, List.of("k1")), 0));
        parsed.put("tc-meta2+10", outcome(both, Map.of(702L, List.of("k1")), 0));
        parsed.put("tc-wp_comment+5", outcome(both, Map.of(702L, List.of("k1", "k2")), 0));
        parsed.put("tc-wp_comment+13", outcome(both, Map.of(702L, List.of("k1", "k2")), 1));
        parsed.put("tc-item+3", outcome(both, Map.of(702L, List.of("k1", "k2")), 1));
        parsed.put("tc-after-item", outcome(both, Map.of(702L, List.of("k1", "k2")), 1));
        parsed.put("tc-author-cut", new Outcome(false, Map.of(), Map.of(), List.of(), 0, List.of()));
        parsed.put("tc-cat-cut", new Outcome(false, Map.of(), Map.of(), List.of("category/c-seven"), 0, List.of()));
        for (Map.Entry<String, Outcome> shape : parsed.entrySet()) {
            assertThat(imported(shape.getKey())).as(shape.getKey()).isEqualTo(shape.getValue());
        }
    }

    @Test
    void doctypesAreReadPastOrRefusedAsWordPressDoes() throws Exception {
        // read past: no internal subset, written in upper case, any root name, identifiers, after a comment or an
        // instruction; one inside the channel stops the reading there
        for (String shape : List.of("r-doctype-plain", "r-comment-doctype", "r-pi-doctype", "r-doctype-in-channel")) {
            assertThat(imported(shape)).as(shape).isEqualTo(wordpress(shape));
        }
        // what the importer's parser returned: the entries before a DOCTYPE after the version, the item after it not
        Map<Long, String> whole = Map.of(701L, "Whole");
        for (String shape : List.of("d-other-root", "d-public", "d-system", "d-after-version")) {
            assertThat(imported(shape)).as(shape).isEqualTo(outcome(whole, Map.of(), 0));
        }
        // refused: an internal subset, even an empty one; lower case; a byte-order mark before it
        for (String shape : List.of("d-empty-subset", "d-entity-unused", "r-doctype-lower", "r-bom-doctype")) {
            assertThat(imported(shape)).as(shape).isEqualTo(refused());
        }
    }

    @Test
    void versionsAndRootsAreReadAsWordPressReadsThem() throws Exception {
        // a version after the first entry, in CDATA, on lines of its own: read
        for (String shape : List.of("r-version-late", "r-version-cdata", "r-version-nl", "r-comment-root")) {
            assertThat(imported(shape)).as(shape).isEqualTo(wordpress(shape));
        }
        // where WordPress's two parsers disagree on a well-formed file, the import follows SimpleXML's, which hosts
        // use for such a file: a version with blanks around it is read (the XML-processor parser refused it), the
        // first of two versions counts (the XML-processor parser took the second), and a byte-order mark alone is
        // read (a lib-wxr difference)
        assertThat(imported("r-version-space")).isEqualTo(outcome(Map.of(640L, "Version spaces"), Map.of(), 0));
        assertThat(imported("r-version-two")).isEqualTo(refused());
        assertThat(imported("r-bom-only")).isEqualTo(outcome(Map.of(634L, "BOM only"), Map.of(), 0));
        // refused: a version outside the channel, none, a root that is no rss, a feed, gzip, the header cut before
        // the version
        for (String shape : List.of(
                "r-version-outside",
                "r-ns-noversion",
                "r-nonrss-root",
                "r-feed-root",
                "r-gzip",
                "t-header-before-version")) {
            assertThat(imported(shape)).as(shape).isEqualTo(refused());
        }
        // cut after the version: nothing to import, nothing refused
        assertThat(imported("t-header-after-version")).isEqualTo(wordpress("t-header-after-version"));
    }

    // ---- outcomes

    private static Outcome outcome(Map<Long, String> posts, Map<Long, List<String>> meta, long comments) {
        return new Outcome(false, new TreeMap<>(posts), new TreeMap<>(meta), List.of(), comments, List.of());
    }

    private static Outcome refused() {
        return new Outcome(true, Map.of(), Map.of(), List.of(), 0, List.of(NOT_WXR));
    }

    /** What WordPress's recorded run of {@code shape} left. */
    private static Outcome wordpress(String shape) {
        JsonNode run = TermWorld.json(RUNS.resolve(shape + ".json"));
        Map<Long, String> posts = new TreeMap<>();
        for (JsonNode post : run.path("posts")) {
            posts.put(post.path("ID").asLong(), post.path("post_title").asText());
        }
        Map<Long, List<String>> meta = new TreeMap<>();
        for (JsonNode row : run.path("postmeta")) {
            meta.computeIfAbsent(row.path("post_id").asLong(), any -> new ArrayList<>())
                    .add(row.path("meta_key").asText());
        }
        meta.values().forEach(keys -> keys.sort(null));
        List<String> terms = new ArrayList<>();
        for (JsonNode term : run.path("terms")) {
            if (!term.path("slug").asText().equals("uncategorized")) {
                terms.add(
                        term.path("taxonomy").asText() + "/" + term.path("slug").asText());
            }
        }
        terms.sort(null);
        List<String> lines = new ArrayList<>();
        for (String line : ItemWorld.wordpressLines(run)) {
            if (line.startsWith("Failed to import")) {
                lines.add(withoutReason(line));
            }
        }
        return new Outcome(false, posts, meta, terms, run.path("comments").size(), lines);
    }

    /** A line without the reason WordPress adds when it debugs: up to the closing quote, or before {@code ": "}. */
    private static String withoutReason(String line) {
        int quote = line.lastIndexOf('”');
        if (quote >= 0) {
            return line.substring(0, quote + 1);
        }
        int reason = line.lastIndexOf(": ");
        return (reason < 0 ? line : line.substring(0, reason)).strip();
    }

    /** Imports {@code shape} into the main site, emptied first, and answers what it left there. */
    private Outcome imported(String shape) throws Exception {
        clean();
        ImportStatus status = run(shape);
        if (status.state().name().equals("FAILED")) {
            List<String> lines =
                    status.problems().stream().map(ImportProblem::message).toList();
            return new Outcome(true, posts(), meta(), terms(), 0, lines);
        }
        assertThat(status.state().name()).as(shape).isEqualTo("DONE");
        List<String> lines = new ArrayList<>();
        for (ImportProblem problem : status.problems()) {
            if (problem.message().startsWith("Failed to import")) {
                lines.add(problem.message().strip());
            }
        }
        return new Outcome(false, posts(), meta(), terms(), status.skipped().getOrDefault("comments", 0L), lines);
    }

    private ImportStatus run(String shape) throws Exception {
        Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
        Path file = Files.copy(FILES.resolve(shape + ".xml"), directory.resolve(UUID.randomUUID() + ".xml"));
        ImportId id = Identities.onSite(
                TestData.MAIN,
                Identities.user(importer),
                () -> imports.start(
                        TestData.MAIN,
                        new ImportSource.Upload(file, shape + ".xml"),
                        new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).as(shape).isIn("DONE", "FAILED");
        return Identities.onSite(TestData.MAIN, Identities.user(importer), () -> imports.status(id))
                .orElseThrow();
    }

    private Map<Long, String> posts() {
        Map<Long, String> posts = new TreeMap<>();
        ItemWorld.posts(dataSource, TestData.MAIN).forEach((id, post) -> posts.put(id, post.title()));
        return posts;
    }

    /** The meta keys of every post, as WordPress's runs list them: the keys of rows, in order. */
    private Map<Long, List<String>> meta() {
        Map<Long, List<String>> meta = new TreeMap<>();
        ItemWorld.posts(dataSource, TestData.MAIN).forEach((id, post) -> {
            if (post.meta() == null) {
                return;
            }
            Iterator<Map.Entry<String, JsonNode>> fields = post.meta().fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                for (int i = 0; i < field.getValue().size(); i++) {
                    meta.computeIfAbsent(id, any -> new ArrayList<>()).add(field.getKey());
                }
            }
        });
        meta.values().forEach(keys -> keys.sort(null));
        return meta;
    }

    private List<String> terms() {
        return Jdbc.strings(
                dataSource,
                "select concat(taxonomy, '/', slug) from qw_term where site_id = 1 and slug <> 'uncategorized'"
                        + " order by 1");
    }
}
