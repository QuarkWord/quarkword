package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.BufferedInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.hibernate.Session;
import org.hibernate.engine.spi.SessionImplementor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.AttachmentUrlRemap;
import org.quarkword.importwxr.runtime.BaseUrlRewriter;
import org.quarkword.importwxr.runtime.BlockIdRemap;
import org.quarkword.importwxr.runtime.IdMapping;
import org.quarkword.importwxr.runtime.ImportMap;
import org.quarkword.importwxr.runtime.ImportMapEntity;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrProblem;
import org.quarkword.lib.wxr.WxrReadOptions;
import org.quarkword.lib.wxr.WxrReader;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermCounting;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * An import from its first phase to its last: what the fix-ups, the recount and the report leave. The fixture export
 * is imported with its files fetched from the {@link FixtureServer} and its links rewritten, into a site set up as
 * WordPress's was for its recorded imports (a post that holds the id 10, a post titled Dup, the tag t1, a file
 * {@code 2019/03/photo.png}), and compared with those. Batches hold seven entries.
 */
class FixupsDbTest {

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    @Taxonomy(
            key = "shelf",
            objectTypes = {"post", "attachment"})
    static class Shelf {}

    static final FixtureServer SERVER = FixtureServer.get();

    private static final Duration WAIT = Duration.ofSeconds(120);

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
                    FixupsDbTest.class,
                    Genre.class,
                    Shelf.class,
                    PostProbe.class,
                    TextProbe.class,
                    FixupWorld.class,
                    FixupWorld.SeedPost.class,
                    FixupWorld.SeedRow.class,
                    FixtureServer.class,
                    AttachmentWorld.class,
                    AttachmentWorld.Media.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.batch-size", "7")
            .overrideConfigKey("quarkword.import.fetch.allowed-hosts", SERVER.allowedHosts());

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
    PostProbe probe;

    @Inject
    Posts posts;

    @Inject
    Terms terms;

    @Inject
    PostImports postImports;

    @Inject
    ImportMap map;

    @Inject
    TermCounting counting;

    SiteId site;

    /** The importing user: an administrator of every site of these tests. */
    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws Exception {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        probe.reset();
        TextProbe.reset();
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        site = site();
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        probe.reset();
        TextProbe.reset();
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void fixtureMainEndState() throws Exception {
        String old = AttachmentWorld.source(SERVER);
        String oldPhoto = old + "/wp-content/uploads/2019/03/photo.png";
        asWordPressFoundIt(site, "pre-existing post 10 <img src=\"" + oldPhoto + "\">");

        ImportId id = run(site, AttachmentWorld.fixture(SERVER), options(true, true));

        JsonNode wordpress = AuthorWorld.wordpressRun();
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(wordpress);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        long photo = rows.get("10").post();
        assertThat(photo).isNotEqualTo(10);

        // post parents: a page whose parent came later has it, as in WordPress, and so has the photo
        assertThat(stored.get(104L).parent()).isEqualTo(105L);
        assertThat(theirs.get(104L).path("post_parent").asLong()).isEqualTo(105);
        assertThat(stored.get(photo).parent()).isEqualTo(100L);
        assertThat(theirs.get(12L).path("post_parent").asLong()).isEqualTo(100);
        // a parent the export does not hold stays none, as in WordPress
        assertThat(stored.get(20L).parent()).isNull();
        assertThat(theirs.get(20L).path("post_parent").asLong()).isZero();

        // term parents: a term whose parent came later has it too; WordPress leaves both at the top level
        Map<String, TermWorld.Term> storedTerms = TermWorld.terms(dataSource, site);
        Map<String, JsonNode> theirTerms = TermWorld.wordpressTerms(wordpress);
        assertThat(TermWorld.parentSlug(storedTerms, storedTerms.get("category/news")))
                .isEqualTo("parent-cat");
        assertThat(theirTerms.get("category/news").path("parent").asLong()).isZero();
        assertThat(TermWorld.parentSlug(storedTerms, storedTerms.get("genre/rock-sub")))
                .isEqualTo("rock");
        assertThat(theirTerms.get("genre/rock-sub").path("parent").asLong()).isZero();
        // one whose parent came first had it at once, there as here
        assertThat(TermWorld.parentSlug(storedTerms, storedTerms.get("category/kid")))
                .isEqualTo("parent-cat");
        assertThat(TermWorld.wordpressParentSlug(wordpress, theirTerms.get("category/kid")))
                .isEqualTo("parent-cat");
        // no mark is left
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();

        // the featured image is the photo under its new id, as in WordPress (12 there)
        assertThat(stored.get(100L).meta().path("_thumbnail_id")).isEqualTo(TermWorld.json("[" + photo + "]"));
        assertThat(ItemWorld.wordpressMeta(wordpress, 100)).contains(Map.entry("_thumbnail_id", "12"));

        // the content: links moved to this site, the photo's URLs to its new file, the ids to the ids given
        String siteUrl = ItemWorld.siteUrl(dataSource, site);
        String uploads = siteUrl + "/wp-content/uploads/sites/" + site.value() + "/";
        // the photo's name was taken: its file is photo-1.png, as in WordPress
        String expected = FixupWorld.post100(siteUrl, uploads, "photo-1", photo, 20, 113);
        assertThat(stored.get(100L).content()).isEqualTo(expected);
        // which is what the three rewriters make of the export's text, one after the other
        assertThat(expected).isEqualTo(rewritten(old, siteUrl, oldPhoto, uploads + "2019/03/photo-1.png", photo));
        // next to WordPress's recorded import of the same export with the same options, on its own address and with
        // the id it gave the photo's block (it follows no id): the text and the two blocks below the image are the
        // same, and so is the image's srcset
        String[] theirLines = ItemWorld.wordpress("r2").path("posts").findValuesAsText("post_content").stream()
                .filter(content -> content.contains("[gallery ids=\"10,20\"]"))
                .findFirst()
                .orElseThrow()
                .split("\n");
        String wordpressUrl = "http://127.0.0.1:8099";
        String[] ourLines = FixupWorld.post100(
                        wordpressUrl, wordpressUrl + "/wp-content/uploads/", "photo-1", 10, 20, 113)
                .split("\n");
        assertThat(ourLines).hasSize(7).hasSameSizeAs(theirLines);
        for (int line = 2; line < 7; line++) {
            assertThat(ourLines[line]).as("line %d", line + 1).isEqualTo(theirLines[line]);
        }
        // WordPress's block keeps the name the photo had, with escaped slashes; here it follows the file
        assertThat(theirLines[0])
                .isEqualTo("<!-- wp:image {\"id\":10,\"sizeSlug\":\"medium\",\"url\":\"http:\\/\\/127.0.0.1:8099"
                        + "\\/wp-content\\/uploads\\/2019\\/03\\/photo.png\"} -->");
        assertThat(ourLines[0]).isEqualTo(theirLines[0].replace("\\/", "/").replace("photo.png", "photo-1.png"));
        // and its image keeps the old name of the generated size, which its srcset does not
        assertThat(theirLines[1])
                .contains("<img src=\"" + wordpressUrl + "/wp-content/uploads/2019/03/photo-300x200.png\"");
        assertThat(ourLines[1])
                .isEqualTo(theirLines[1].replace(
                        "src=\"" + wordpressUrl + "/wp-content/uploads/2019/03/photo-300x200.png\"",
                        "src=\"" + wordpressUrl + "/wp-content/uploads/2019/03/photo-1-300x200.png\""));
        // the excerpt names no attachment and stays
        assertThat(stored.get(100L).excerpt()).isEqualTo("Exc <script>x</script>");
        // the enclosure points at the new file, as in WordPress
        assertThat(stored.get(100L).meta().path("enclosure"))
                .isEqualTo(TermWorld.json("[\"" + uploads + "2019/03/photo-1.png\\n123\\nimage/png\\n\"]"));
        assertThat(ItemWorld.wordpressMeta(wordpress, 100))
                .contains(Map.entry(
                        "enclosure", "http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1.png\n123\nimage/png\n"));

        // posts the site had keep their text, also the one the import took for one of its own: WordPress's replace
        // goes through every post of the site
        assertThat(stored.get(10L).content()).isEqualTo("pre-existing post 10 <img src=\"" + oldPhoto + "\">");
        assertThat(ItemWorld.post(dataSource, site, "Dup").content()).isEqualTo("pre-existing dup " + oldPhoto);
        assertThat(rows.values().stream().filter(row -> !row.created()).map(ItemWorld.Row::post))
                .containsExactly(ItemWorld.post(dataSource, site, "Dup").id());

        // the counts of the terms, as WordPress's recorded import left them
        Map<String, Long> counts = FixupWorld.counts(dataSource, site);
        Map<String, Long> wordpressCounts = new LinkedHashMap<>();
        theirTerms.forEach(
                (key, term) -> wordpressCounts.put(key, term.path("count").asLong()));
        // the menu is not imported
        assertThat(wordpressCounts.remove("nav_menu/main")).isEqualTo(6);
        assertThat(counts).containsExactlyInAnyOrderEntriesOf(wordpressCounts);
        assertThat(counts)
                .containsEntry("category/news", 1L)
                .containsEntry("genre/rock", 1L)
                .containsEntry("category/brand-new", 1L)
                .containsEntry("post_tag/t1", 1L)
                .containsEntry("post_tag/t3", 1L)
                .containsEntry("post_tag/dup-tag", 1L)
                .containsEntry("post_format/post-format-gallery", 1L)
                // the two posts the site had and the five published posts imported without a category
                .containsEntry("category/uncategorized", 7L);
        assertThat(counts).isEqualTo(FixupWorld.published(dataSource, site));

        ImportStatus status = status(site, id);
        assertThat(status.counts())
                .containsEntry("post_parents_set", 2L)
                .containsEntry("term_parents_set", 2L)
                // post 100 alone holds something to follow
                .containsEntry("posts_rewritten", 1L)
                .containsEntry("terms_recounted", (long) counts.size());
        assertThat(status.counts()).doesNotContainKey("featured_images_set");
        assertThat(status.problems())
                .noneMatch(problem -> problem.code().startsWith("post_parent")
                        || problem.code().startsWith("term_parent")
                        || problem.code().equals("attachment_url_refused")
                        || problem.code().equals("post_rewrite_failed")
                        || problem.code().equals("fixup_failed"));
    }

    @Test
    void secondSiteGetsNewIdsAndEveryReferenceFollows() throws Exception {
        asWordPressFoundIt(site, "pre-existing post 10");
        run(site, AttachmentWorld.fixture(SERVER), options(true, true));
        Map<String, ItemWorld.Row> first = ItemWorld.rows(dataSource, site);
        List<String> before = FixupWorld.everything(dataSource, site);

        SiteId second = site();
        ImportId id = run(second, AttachmentWorld.fixture(SERVER), options(true, true));

        // the ids of the export are taken by the first site: each post of the second has an id of its own, a new
        // one wherever the first site kept the export's
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, second);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, second);
        assertThat(rows.keySet()).containsExactlyElementsOf(first.keySet());
        Set<Long> firstIds = ItemWorld.posts(dataSource, site).keySet();
        int kept = 0;
        for (ItemWorld.Row row : rows.values()) {
            assertThat(row.created()).as("the row of %s", row.key()).isTrue();
            assertThat(firstIds).as("the post of %s", row.key()).doesNotContain(row.post());
            if (first.get(row.key()).post() == row.post()) {
                throw new AssertionError("both sites have the post " + row.post());
            }
            if (Long.toString(first.get(row.key()).post()).equals(row.key())) {
                kept++;
                assertThat(Long.toString(row.post()))
                        .as("the post of %s", row.key())
                        .isNotEqualTo(row.key());
            }
        }
        // on the first site every attachment but the photo and every post but Dup and the two without an id
        assertThat(kept).isEqualTo(10 + 14);
        // Dup was a post the first site had: its id in the export was free, and the second site's post has it
        assertThat(rows.get("108").post()).isEqualTo(108);
        long hello = rows.get("100").post();
        long photo = rows.get("10").post();
        long attachment20 = rows.get("20").post();
        long block = rows.get("113").post();
        assertThat(stored.get(hello).title()).isEqualTo("Hello <em>World</em>");
        assertThat(stored.get(photo).type()).isEqualTo("attachment");
        assertThat(stored.get(block).type()).isEqualTo("wp_block");

        // the block's id, the image's class, the gallery's ids and the reusable block's ref name the second site's
        // posts, and the photo's URLs its file
        String siteUrl = ItemWorld.siteUrl(dataSource, second);
        String uploads = siteUrl + "/wp-content/uploads/sites/" + second.value() + "/";
        // there the photo's name is free
        assertThat(AttachmentWorld.files(second)).contains("2019/03/photo.png");
        assertThat(stored.get(hello).content())
                .isEqualTo(FixupWorld.post100(siteUrl, uploads, "photo", photo, attachment20, block))
                .contains("{\"id\":" + photo + ",")
                .contains("class=\"wp-image-" + photo + "\"")
                .contains("[gallery ids=\"" + photo + "," + attachment20 + "\"]")
                .contains("<!-- wp:block {\"ref\":" + block + "} /-->");
        assertThat(stored.get(hello).meta().path("_thumbnail_id")).isEqualTo(TermWorld.json("[" + photo + "]"));
        assertThat(stored.get(hello).meta().path("enclosure").path(0).asText())
                .isEqualTo(uploads + "2019/03/photo.png\n123\nimage/png\n");
        // the navigation's link names the second site's post
        assertThat(stored.get(rows.get("114").post()).content())
                .isEqualTo("<!-- wp:navigation-link {\"label\":\"Hello\",\"type\":\"post\",\"id\":" + hello
                        + ",\"url\":\"" + siteUrl + "/?p=100\",\"kind\":\"post-type\"} /-->");
        // parents are the second site's posts
        assertThat(stored.get(rows.get("104").post()).parent())
                .isEqualTo(rows.get("105").post());
        assertThat(stored.get(photo).parent()).isEqualTo(hello);
        assertThat(FixupWorld.pending(dataSource, second)).isEmpty();
        // and its terms are counted on their own
        assertThat(FixupWorld.counts(dataSource, second))
                .containsEntry("category/news", 1L)
                // the five published posts imported without a category, and Dup, which this site did not have
                .containsEntry("category/uncategorized", 6L)
                .isEqualTo(FixupWorld.published(dataSource, second));
        assertThat(status(second, id).counts())
                .containsEntry("post_parents_set", 2L)
                // post 100 and the navigation
                .containsEntry("posts_rewritten", 2L);

        // nothing of the first site changed: no row, no file
        assertThat(FixupWorld.everything(dataSource, site)).isEqualTo(before);
    }

    @Test
    void reportCounts() throws Exception {
        asWordPressFoundIt(site, "pre-existing post 10");

        ImportId id = run(site, AttachmentWorld.fixture(SERVER), options(true, true));

        ImportStatus status = status(site, id);
        JsonNode wordpress = AuthorWorld.wordpressRun();
        // WordPress prints no counts: its hooks fired as often
        assertThat(wordpress.path("hooks").path("wp_import_insert_post").asInt())
                .isEqualTo(16);
        assertThat(AttachmentWorld.wordpressFailed(wordpress)).hasSize(5);
        assertThat(status.counts())
                .containsOnly(
                        // on a single site its administrator creates users; one login cannot be a user's
                        Map.entry("authors_created", 7L),
                        Map.entry("authors_unmapped", 1L),
                        Map.entry("terms_created", 10L),
                        Map.entry("terms_reused", 2L),
                        Map.entry("posts_created", 16L),
                        Map.entry("posts_existing", 1L),
                        Map.entry("attachments_created", 6L),
                        Map.entry("attachments_without_file", 5L),
                        Map.entry("post_parents_set", 2L),
                        Map.entry("term_parents_set", 2L),
                        Map.entry("posts_rewritten", 1L),
                        Map.entry("terms_recounted", 12L));
        assertThat(status.authors()).hasSize(8);
        assertThat(status.skipped())
                .containsOnly(
                        Map.entry("nav_menu", 2L),
                        Map.entry("unknown_taxonomy:mystery", 2L),
                        Map.entry("comments", 7L),
                        Map.entry("unknown_type:product", 1L),
                        Map.entry("auto_draft", 1L),
                        Map.entry("duplicate_id", 1L),
                        Map.entry("nav_menu_item", 10L));
        // the lines WordPress printed are among the problems, in its order
        List<String> lines = new ArrayList<>(ItemWorld.wordpressLines(wordpress));
        lines.removeIf(line -> line.startsWith("Failed to create new user")
                || line.startsWith("Menu item skipped")
                || line.startsWith("<p>All done."));
        assertThat(status.problems().stream()
                        .map(ImportProblem::message)
                        .map(message -> message.startsWith("Failed to import Media")
                                ? message.substring(0, message.indexOf('”') + 1)
                                : message)
                        .filter(lines::contains))
                .containsExactlyElementsOf(lines);
        // the export is well formed: the reader had nothing to repair
        assertThat(status.problems()).noneMatch(problem -> problem.code().startsWith("wxr:"));
        assertThat(status.state().name()).isEqualTo("DONE");
        assertThat(status.phase().name()).isEqualTo("REPORT");
    }

    @Test
    void whatTheReaderRepairedIsReportedWithItsPlace() throws Exception {
        // a bare ampersand in a title, and a file that ends inside its second item
        String export = "<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n"
                + "<rss version=\"2.0\" xmlns:excerpt=\"http://wordpress.org/export/1.2/excerpt/\""
                + " xmlns:content=\"http://purl.org/rss/1.0/modules/content/\""
                + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n"
                + "<channel>\n<title>Cut</title>\n<wp:wxr_version>1.2</wp:wxr_version>\n"
                + "<wp:base_site_url>http://cut.example.test</wp:base_site_url>\n"
                + "<item>\n<title>Fish & chips</title>\n<wp:post_id>7001</wp:post_id>\n"
                + "<wp:post_date><![CDATA[2020-01-02 03:04:05]]></wp:post_date>\n"
                + "<wp:status><![CDATA[publish]]></wp:status>\n<wp:post_type><![CDATA[post]]></wp:post_type>\n"
                + "</item>\n"
                + "<item>\n<title>Cut off</title>\n<wp:post_id>7002</wp:post_id>\n<wp:post_date><![CDATA[2020-01-";
        Path file = Files.createDirectories(Path.of("target", "import-uploads")).resolve(UUID.randomUUID() + ".xml");
        Files.writeString(file, export, StandardCharsets.UTF_8);
        List<WxrProblem> read = new ArrayList<>();
        try (WxrReader reader =
                WxrReader.open(new BufferedInputStream(Files.newInputStream(file)), WxrReadOptions.LENIENT)) {
            while (reader.hasNext()) {
                reader.next();
            }
            read.addAll(reader.problems());
        }

        ImportId id = run(site, new ImportSource.Upload(file, "cut.xml"), options(false, false));

        ImportStatus status = status(site, id);
        assertThat(ItemWorld.post(dataSource, site, "Fish & chips").id()).isEqualTo(7001);
        // each repair of the reader, in its order, under its kind and with its line and column
        assertThat(status.problems().stream().filter(problem -> problem.code().startsWith("wxr:")))
                .containsExactlyElementsOf(read.stream()
                        .map(problem -> new ImportProblem(
                                "wxr:" + problem.kind().name().toLowerCase(java.util.Locale.ROOT),
                                problem.line(),
                                problem.column(),
                                Optional.empty(),
                                problem.detail()))
                        .toList());
        assertThat(status.problems().stream()
                        .filter(problem -> problem.code().startsWith("wxr:"))
                        .map(problem -> problem.code() + " " + problem.line() + ":" + problem.column()))
                .containsExactly("wxr:bare_ampersand 8:13", "wxr:truncated 17:32");
    }

    @Test
    void theEdgeExportsParentsAndImagesNextToWordPress() throws Exception {
        ImportId id = run(site, ItemWorld.edge(), options(false, false));

        JsonNode wordpress = ItemWorld.wordpress("items-edge");
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(wordpress);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);

        // two pages that name each other: the second got the first at once, and the first stays at the top, since
        // the second above it would close the ring. WordPress stores the ring.
        assertThat(stored.get(542L).parent()).isEqualTo(541L);
        assertThat(stored.get(541L).parent()).isNull();
        assertThat(theirs.get(541L).path("post_parent").asLong()).isEqualTo(542);
        assertThat(theirs.get(542L).path("post_parent").asLong()).isEqualTo(541);
        // a parent the export does not hold: none, as in WordPress
        assertThat(stored.get(544L).parent()).isNull();
        assertThat(theirs.get(544L).path("post_parent").asLong()).isZero();
        // a parent of another type, set when the item came
        assertThat(stored.get(545L).parent())
                .isEqualTo(544L)
                .isEqualTo(theirs.get(545L).path("post_parent").asLong());

        // a featured image that came later is set, whatever it is: here a post, as in WordPress
        assertThat(stored.get(605L).meta().path("_thumbnail_id")).isEqualTo(TermWorld.json("[606]"));
        assertThat(ItemWorld.wordpressMeta(wordpress, 605)).containsExactly(Map.entry("_thumbnail_id", "606"));
        assertThat(theirs.get(606L).path("post_type").asText()).isNotEqualTo("attachment");
        // a post that is its own featured image, as in WordPress
        assertThat(stored.get(604L).meta().path("_thumbnail_id")).isEqualTo(TermWorld.json("[604]"));
        assertThat(ItemWorld.wordpressMeta(wordpress, 604)).containsExactly(Map.entry("_thumbnail_id", "604"));
        // an image the export does not hold stays unset; WordPress keeps the export's id
        assertThat(stored.get(603L).meta().has("_thumbnail_id")).isFalse();
        assertThat(ItemWorld.wordpressMeta(wordpress, 603)).containsExactly(Map.entry("_thumbnail_id", "88888"));

        // every mark is cleared, also those nothing could be done for
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
        ImportStatus status = status(site, id);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("post_parent_loop"))
                .containsExactly(ImportProblem.about(
                        "post_parent_loop",
                        "Cycle a",
                        "The parent of “Cycle a” was not set: the post would be its own ancestor."));
        assertThat(status.counts()).containsEntry("featured_images_set", 2L);
        assertThat(status.counts()).doesNotContainKey("post_parents_set");
    }

    @Test
    void aResumedJobRewritesNoTextTwice() throws Exception {
        // the new URL of the first attachment is an old URL of the second: the first's name is taken on this site,
        // and the second's guid is the name the first then gets
        String uploads =
                ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/" + site.value() + "/2020/01/";
        AttachmentWorld.place(site, "2020/01/a.png", FixtureServer.image());
        String oldA = SERVER.url("/wp-content/uploads/x/a.png");
        String oldB = SERVER.url("/wp-content/uploads/x/b.png");
        List<CharSequence> items = new ArrayList<>();
        items.add(AttachmentWorld.attachment(9001L, "A", oldA, null, ""));
        items.add(AttachmentWorld.attachment(9002L, "B", oldB, uploads + "a-1.png", ""));
        for (int i = 1; i <= 10; i++) {
            items.add(ItemWorld.item(9100L + i, "post", "publish", "Shows a " + i, "<img src=\"" + oldA + "\">", ""));
        }
        items.add(ItemWorld.item(
                9200L, "post", "publish", "Shows b", "<img src=\"" + uploads + "a-1.png\"> " + oldB, ""));
        // a post that names the first attachment in its excerpt and in two enclosures, next to one that is no text
        items.add(ItemWorld.item(
                        9300L,
                        "Plain",
                        ItemWorld.meta("enclosure", oldA + "\n10\nimage/png\n")
                                + ItemWorld.meta("enclosure", "http://elsewhere.test/a.png\n10\nimage/png\n")
                                + ItemWorld.meta(
                                        "enclosure", oldA.replace(".png", "-150x150.png") + "\n10\nimage/png\n")
                                + ItemWorld.meta("other", oldA))
                .replace(
                        "<excerpt:encoded><![CDATA[]]></excerpt:encoded>",
                        "<excerpt:encoded>" + ItemWorld.cdata("See " + oldA + ".") + "</excerpt:encoded>"));
        // the batch of the seventh post dies before it commits: another worker's claim stands for the crash
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean died = new AtomicBoolean();
        AtomicInteger replaced = new AtomicInteger();
        List<String> stood = new ArrayList<>();
        TextProbe.whenTextReplaced(post -> {
            replaced.incrementAndGet();
            if (post.value() == 9107 && died.compareAndSet(false, true)) {
                stood.add(FixupWorld.stands(dataSource, running.get().value()));
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId id = start(
                site,
                ItemWorld.export("http://resume.example.test", items.toArray(CharSequence[]::new)),
                options(true, false));
        running.set(id);
        worker.startForTest();
        await(died, id);
        awaitText(9107, "<img src=\"" + oldA + "\">");
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        // the first batch of seven rows (the two attachments and five posts) is done, and its marks are cleared with
        // it; the marks of the batch that died are there again
        assertThat(stood).containsExactly("FIXUPS 0");
        assertThat(FixupWorld.pending(dataSource, site))
                .containsExactly(
                        "post 9106 {\"text\":true}",
                        "post 9107 {\"text\":true}",
                        "post 9108 {\"text\":true}",
                        "post 9109 {\"text\":true}",
                        "post 9110 {\"text\":true}",
                        "post 9200 {\"text\":true}",
                        "post 9300 {\"text\":true}");
        Map<Long, ItemWorld.Post> half = ItemWorld.posts(dataSource, site);
        assertThat(half.get(9105L).content()).isEqualTo("<img src=\"" + uploads + "a-1.png\">");
        assertThat(half.get(9106L).content()).isEqualTo("<img src=\"" + oldA + "\">");

        // the job's heartbeat grows old and it is taken up again
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(AttachmentWorld.files(site)).containsExactly("2020/01/a-1.png", "2020/01/a.png", "2020/01/b.png");
        assertThat(rows.get("9001").post()).isEqualTo(9001);
        for (long post = 9101; post <= 9110; post++) {
            // the first attachment's new file: a second pass would have made it the second's
            assertThat(stored.get(post).content())
                    .as("the post %d", post)
                    .isEqualTo("<img src=\"" + uploads + "a-1.png\">");
        }
        // what the export itself calls the second attachment is the second's file
        assertThat(stored.get(9200L).content()).isEqualTo("<img src=\"" + uploads + "b.png\"> " + uploads + "b.png");
        // the excerpt and the enclosures follow too; any other meta keeps what the export wrote
        assertThat(stored.get(9300L).content()).isEqualTo("content of Plain");
        assertThat(stored.get(9300L).excerpt()).isEqualTo("See " + uploads + "a-1.png.");
        assertThat(stored.get(9300L).meta())
                .isEqualTo(TermWorld.json("{\"enclosure\":[\"" + uploads + "a-1.png\\n10\\nimage/png\\n\","
                        + "\"http://elsewhere.test/a.png\\n10\\nimage/png\\n\",\"" + uploads
                        + "a-1-150x150.png\\n10\\nimage/png\\n\"],\"other\":[\"" + oldA + "\"]}"));
        // each of the twelve texts was written once, and the seven of the batch that died once more
        assertThat(replaced).hasValue(12 + 7);
        assertThat(status(site, id).counts()).containsEntry("posts_rewritten", 12L);
    }

    @Test
    void aPostWhoseTextCannotBeWrittenIsReportedAndLeft() throws Exception {
        // something of the application fails whenever the text of one post is written
        String oldA = SERVER.url("/wp-content/uploads/x/one.png");
        List<CharSequence> items = new ArrayList<>();
        items.add(AttachmentWorld.attachment(9501L, "One", oldA, null, ""));
        for (int i = 1; i <= 9; i++) {
            items.add(ItemWorld.item(9510L + i, "post", "publish", "Shows " + i, "<img src=\"" + oldA + "\">", ""));
        }
        TextProbe.whenTextReplaced(post -> {
            if (post.value() == 9513) {
                throw new IllegalStateException("an observer fails");
            }
        });

        ImportId id = run(
                site,
                ItemWorld.export("http://left.example.test", items.toArray(CharSequence[]::new)),
                options(true, false));

        String uploads =
                ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/" + site.value() + "/2020/01/";
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        for (long post = 9511; post <= 9519; post++) {
            assertThat(stored.get(post).content())
                    .as("the post %d", post)
                    .isEqualTo("<img src=\"" + (post == 9513 ? oldA : uploads + "one.png") + "\">");
        }
        ImportStatus status = status(site, id);
        assertThat(status.problems())
                .containsExactly(
                        ImportProblem.about("fixup_failed", "9513", "The fix-ups of the post 9513 could not be made."));
        assertThat(status.counts()).containsEntry("posts_rewritten", 8L);
    }

    @Test
    void postAfterPostWhoseTextCannotBeWrittenStopsTheImport() throws Exception {
        String oldA = SERVER.url("/wp-content/uploads/x/two.png");
        List<CharSequence> items = new ArrayList<>();
        items.add(AttachmentWorld.attachment(9601L, "Two", oldA, null, ""));
        for (int i = 1; i <= 9; i++) {
            items.add(ItemWorld.item(9610L + i, "post", "publish", "Shows " + i, "<img src=\"" + oldA + "\">", ""));
        }
        TextProbe.whenTextReplaced(post -> {
            if (post.value() >= 9613) {
                throw new IllegalStateException("an observer fails");
            }
        });

        ImportId id = start(
                site,
                ItemWorld.export("http://stops.example.test", items.toArray(CharSequence[]::new)),
                options(true, false));

        // five rows in a row failed on their own: the import stops rather than leave post after post
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("FAILED");
        TextProbe.reset();
        String uploads =
                ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/" + site.value() + "/2020/01/";
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.get(9611L).content()).isEqualTo("<img src=\"" + uploads + "two.png\">");
        assertThat(stored.get(9612L).content()).isEqualTo("<img src=\"" + uploads + "two.png\">");
        assertThat(stored.get(9613L).content()).isEqualTo("<img src=\"" + oldA + "\">");
        ImportStatus status = status(site, id);
        assertThat(status.problems())
                .extracting(ImportProblem::code)
                .containsExactly(
                        "fixup_failed", "fixup_failed", "fixup_failed", "fixup_failed", "quarkword_import_failed");
        // what it did is counted all the same
        assertThat(FixupWorld.counts(dataSource, site))
                .containsEntry("category/uncategorized", 9L)
                .isEqualTo(FixupWorld.published(dataSource, site));
    }

    @Test
    void anAttachmentWithoutANewFileKeepsItsNames() throws Exception {
        // three uploads that WordPress scaled. The first two stand beside the upload whose name their sizes would
        // be taken for: one whose file cannot be fetched, and one the import leaves out (an auto-draft has no row at
        // all). The guids are the URLs the old site's content names them by.
        String old = "http://owners.example.test/wp-content/uploads/2020/01/";
        String content = "<img src=\"" + old + "shot-300x200.png\"><img src=\"" + old + "shot-scaled.png\">"
                + "<img src=\"" + old + "view-300x200.png\"><img src=\"" + old + "view-scaled.png\">"
                + "<img src=\"" + old + "lone-300x200.png\"><img src=\"" + old + "lone-scaled.png\">";
        ImportSource export = ItemWorld.export(
                "http://owners.example.test",
                AttachmentWorld.attachment(
                        9401L, "Shot", SERVER.url("/wp-content/uploads/missing/shot.png"), old + "shot.png", ""),
                AttachmentWorld.attachment(
                        9402L, "Shot scaled", SERVER.url("/wp-content/uploads/y/s1.png"), old + "shot-scaled.png", ""),
                AttachmentWorld.attachment(
                                9403L, "View", SERVER.url("/wp-content/uploads/y/v0.png"), old + "view.png", "")
                        .replace("<![CDATA[inherit]]>", "<![CDATA[auto-draft]]>"),
                AttachmentWorld.attachment(
                        9404L, "View scaled", SERVER.url("/wp-content/uploads/y/v1.png"), old + "view-scaled.png", ""),
                AttachmentWorld.attachment(
                        9405L, "Lone scaled", SERVER.url("/wp-content/uploads/y/l1.png"), old + "lone-scaled.png", ""),
                ItemWorld.item(9410L, "post", "publish", "Shows", content, ""));

        ImportId id = run(site, export, options(true, false));

        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        assertThat(rows.keySet()).containsExactly("9401", "9402", "9404", "9405", "9410");
        assertThat(AttachmentWorld.files(site)).containsExactly("2020/01/l1.png", "2020/01/s1.png", "2020/01/v1.png");
        String uploads =
                ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/" + site.value() + "/2020/01/";
        // a scaled upload's sizes are named after the file it was made from: followed where no attachment of the
        // export has that name, and left where one has, with a new file or without
        assertThat(ItemWorld.post(dataSource, site, "Shows").content())
                .isEqualTo("<img src=\"" + old + "shot-300x200.png\"><img src=\"" + uploads + "s1.png\">"
                        + "<img src=\"" + old + "view-300x200.png\"><img src=\"" + uploads + "v1.png\">"
                        + "<img src=\"" + uploads + "l1-300x200.png\"><img src=\"" + uploads + "l1.png\">");
        assertThat(status(site, id).counts()).containsEntry("posts_rewritten", 1L);
    }

    @Test
    void aCancelledImportRecountsAndTheNextOneFollowsItsMarks() throws Exception {
        TermSnapshot local = asImporter(
                site,
                () -> terms.create(
                        "post_tag",
                        TermChanges.builder().name("Local").slug("local").build()));
        // a page whose parent comes later, and posts with a tag; the import is cancelled before the parent comes
        List<CharSequence> items = new ArrayList<>();
        items.add(ItemWorld.item(8001L, "page", "publish", "Child", "child", ItemWorld.parent(8050)));
        for (int i = 2; i <= 9; i++) {
            items.add(ItemWorld.item(8000L + i, "Tagged " + i, ItemWorld.term("post_tag", "seen", "Seen")));
        }
        for (int i = 10; i <= 30; i++) {
            items.add(ItemWorld.item(8000L + i, "Later " + i, ItemWorld.term("post_tag", "seen", "Seen")));
        }
        items.add(ItemWorld.item(8050L, "page", "publish", "Parent", "parent", ""));
        ImportSource export = ItemWorld.export("http://cancel.example.test", items.toArray(CharSequence[]::new));
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean asked = new AtomicBoolean();
        probe.whenCreated(created -> {
            if (created.post().title().equals("Later 10") && asked.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set cancel_requested = true where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId first = start(site, export, options(false, false));
        running.set(first);
        worker.startForTest();
        assertThat(TermWorld.awaitEnd(dataSource, first, WAIT)).isEqualTo("CANCELLED");
        probe.reset();

        // the batches that committed stay: the child, without parent and with its mark, and the first tagged posts
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.keySet()).contains(8001L, 8002L, 8009L).doesNotContain(8050L);
        assertThat(stored.get(8001L).parent()).isNull();
        // the posts it created keep their marks: the child its parent, and every one the rewrite of its texts
        List<String> marks = FixupWorld.pending(dataSource, site);
        assertThat(marks).first().isEqualTo("post 8001 {\"parent\":8050,\"text\":true}");
        assertThat(marks.subList(1, marks.size()))
                .hasSize(stored.size() - 1)
                .allMatch(mark -> mark.matches("post 80\\d\\d \\{\"text\":true}"));
        // and their terms are counted, though the job never reached its recount
        Map<String, Long> counts = FixupWorld.counts(dataSource, site);
        long tagged = stored.values().stream()
                .filter(post ->
                        post.title().startsWith("Tagged") || post.title().startsWith("Later"))
                .count();
        assertThat(tagged).isBetween(8L, 20L);
        assertThat(counts)
                .containsEntry("post_tag/seen", tagged)
                .containsEntry("category/uncategorized", tagged)
                .containsEntry("post_tag/local", 0L)
                .isEqualTo(FixupWorld.published(dataSource, site));
        assertThat(local.id().value()).isPositive();

        // the same export again: what the first import made is known, the rest is made, and the mark is followed
        ImportId second = run(site, export, options(false, false));

        stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.get(8001L).parent()).isEqualTo(8050L);
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
        assertThat(FixupWorld.counts(dataSource, site))
                .containsEntry("post_tag/seen", 29L)
                .containsEntry("category/uncategorized", 29L)
                .isEqualTo(FixupWorld.published(dataSource, site));
        ImportStatus status = status(site, second);
        assertThat(status.counts())
                .containsEntry("posts_mapped", tagged + 1)
                .containsEntry("posts_created", 31 - (tagged + 1))
                .containsEntry("post_parents_set", 1L);
    }

    @Test
    void aJobResumedInItsItemsRecountsWhatAllItsRunsDid() throws Exception {
        // twenty posts with a tag; the batch of the tenth dies before it commits (another worker's claim stands for
        // the crash), and the job is taken up again
        List<CharSequence> items = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            items.add(ItemWorld.item(4000L + i, "Run " + i, ItemWorld.term("post_tag", "both", "Both")));
        }
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean died = new AtomicBoolean();
        probe.whenCreated(created -> {
            if (created.post().title().equals("Run 10") && died.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId id = start(
                site,
                ItemWorld.export("http://tworuns.example.test", items.toArray(CharSequence[]::new)),
                options(false, false));
        running.set(id);
        worker.startForTest();
        await(died, id);
        Thread.sleep(1_000);
        // the first batch of seven is there, uncounted: counting is put off while a batch runs
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        assertThat(ItemWorld.posts(dataSource, site)).hasSize(7);
        assertThat(FixupWorld.counts(dataSource, site)).containsEntry("post_tag/both", 0L);

        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        // the posts of the first run are counted with those of the second
        assertThat(ItemWorld.posts(dataSource, site)).hasSize(20);
        assertThat(FixupWorld.counts(dataSource, site))
                .containsEntry("post_tag/both", 20L)
                .containsEntry("category/uncategorized", 20L)
                .isEqualTo(FixupWorld.published(dataSource, site));
        assertThat(status(site, id).counts())
                .containsEntry("posts_created", 20L)
                .containsEntry("terms_recounted", 2L);
    }

    @Test
    void aFailedImportRecounts() throws Exception {
        // five items in a row that cannot be stored stop the import, failed; the posts before them stay
        List<CharSequence> items = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            items.add(ItemWorld.item(6000L + i, "Kept " + i, ItemWorld.term("category", "kept", "Kept")));
        }
        for (int i = 1; i <= 6; i++) {
            items.add(ItemWorld.item(6100L + i, "Broken " + i, ""));
        }
        probe.whenCreated(created -> {
            if (created.post().title().startsWith("Broken")) {
                throw new IllegalStateException("an observer fails");
            }
        });

        ImportId id = start(
                site,
                ItemWorld.export("http://failed.example.test", items.toArray(CharSequence[]::new)),
                options(false, false));

        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("FAILED");
        probe.reset();
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.keySet()).contains(6001L, 6009L).doesNotContain(6101L);
        assertThat(FixupWorld.counts(dataSource, site))
                .containsEntry("category/kept", 9L)
                .containsEntry("category/uncategorized", 0L)
                .isEqualTo(FixupWorld.published(dataSource, site));
    }

    @Test
    void termsAPostOfTheSiteLosesAreRecounted() throws Exception {
        // a post the site has, in two tags of its own and a category; the export's item of that title and date
        // names another tag, which replaces the two
        TermSnapshot one = asImporter(
                site,
                () -> terms.create(
                        "post_tag",
                        TermChanges.builder().name("One").slug("one").build()));
        TermSnapshot two = asImporter(
                site,
                () -> terms.create(
                        "post_tag",
                        TermChanges.builder().name("Two").slug("two").build()));
        PostId known = asImporter(
                        site,
                        () -> posts.create(PostChanges.builder()
                                .title("Known")
                                .status("publish")
                                .content("the site's own")
                                .date(LocalDateTime.of(2020, 1, 2, 3, 4, 5))
                                .build()))
                .id();
        asImporter(
                site,
                () -> terms.setPostTerms(
                        known, "post_tag", List.of(TermRef.id(one.id()), TermRef.id(two.id())), false));
        assertThat(FixupWorld.counts(dataSource, site))
                .containsEntry("post_tag/one", 1L)
                .containsEntry("post_tag/two", 1L);

        ImportId id = run(
                site,
                ItemWorld.export(
                        "http://loses.example.test",
                        ItemWorld.item(5001L, "Known", ItemWorld.term("post_tag", "three", "Three"))),
                options(false, false));

        assertThat(status(site, id).counts()).containsEntry("posts_existing", 1L);
        assertThat(ItemWorld.terms(dataSource, known.value()))
                .containsExactly("category/uncategorized", "post_tag/three");
        // WordPress recounts a term a post loses; no row of the import leads to these two
        assertThat(FixupWorld.counts(dataSource, site))
                .containsEntry("post_tag/one", 0L)
                .containsEntry("post_tag/two", 0L)
                .containsEntry("post_tag/three", 1L)
                .containsEntry("category/uncategorized", 1L)
                .isEqualTo(FixupWorld.published(dataSource, site));
    }

    @Test
    void termsThatNameEachOtherAreNoLoop() throws Exception {
        // the first category's parent comes later and is marked; the second got the first at once
        ImportId id = run(
                site,
                ItemWorld.export(
                        "http://ring.example.test",
                        TermWorld.category(71L, "ring-a", "ring-b", "Ring A"),
                        TermWorld.category(72L, "ring-b", "ring-a", "Ring B"),
                        TermWorld.category(73L, "orphan", "never-there", "Orphan"),
                        TermWorld.term(74L, "genre", "late-child", "late-parent", "Late Child"),
                        TermWorld.term(75L, "genre", "late-parent", "", "Late Parent")),
                options(false, false));

        Map<String, TermWorld.Term> stored = TermWorld.terms(dataSource, site);
        assertThat(TermWorld.parentSlug(stored, stored.get("category/ring-b"))).isEqualTo("ring-a");
        assertThat(stored.get("category/ring-a").parent()).isNull();
        assertThat(stored.get("category/orphan").parent()).isNull();
        assertThat(TermWorld.parentSlug(stored, stored.get("genre/late-child"))).isEqualTo("late-parent");
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
        ImportStatus status = status(site, id);
        assertThat(status.state().name()).isEqualTo("DONE");
        assertThat(status.problems())
                .containsExactly(ImportProblem.about(
                        "term_parent_loop",
                        "Ring A",
                        "The parent ring-b of the category term Ring A was not set: the term would be its own"
                                + " ancestor."));
        assertThat(status.counts()).containsEntry("term_parents_set", 1L);
    }

    @Test
    void theTextsOfAFailedImportAreRewrittenByTheNextOneExactlyOnce() throws Exception {
        // the new URL of the first attachment is the guid of the second, so a text rewritten twice would name the
        // second's file; the site holds a post with the first attachment's id, so its id changes too
        String uploads =
                ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/" + site.value() + "/2020/01/";
        AttachmentWorld.place(site, "2020/01/a.png", FixtureServer.image());
        PostId taken = asImporter(
                        site,
                        () -> posts.create(PostChanges.builder()
                                .title("Holds 9001")
                                .status("publish")
                                .importId(9001)
                                .build()))
                .id();
        assertThat(taken.value()).isEqualTo(9001);
        String oldA = SERVER.url("/wp-content/uploads/y/a.png");
        String oldB = SERVER.url("/wp-content/uploads/y/b.png");
        String shows = "<img class=\"wp-image-9001\" src=\"" + oldA + "\">";
        List<CharSequence> items = new ArrayList<>();
        items.add(AttachmentWorld.attachment(9001L, "A", oldA, null, ""));
        items.add(AttachmentWorld.attachment(9002L, "B", oldB, uploads + "a-1.png", ""));
        for (int i = 1; i <= 8; i++) {
            items.add(ItemWorld.item(9400L + i, "post", "publish", "Before " + i, shows, ""));
        }
        for (int i = 1; i <= 6; i++) {
            items.add(ItemWorld.item(9500L + i, "post", "publish", "Broken " + i, shows, ""));
        }
        for (int i = 1; i <= 3; i++) {
            items.add(ItemWorld.item(9600L + i, "post", "publish", "After " + i, shows, ""));
        }
        ImportSource export = ItemWorld.export("http://failed-texts.example.test", items.toArray(CharSequence[]::new));
        // five items in a row that cannot be stored stop the first import, failed, in the middle of its items
        probe.whenCreated(created -> {
            if (created.post().title().startsWith("Broken")) {
                throw new IllegalStateException("an observer fails");
            }
        });
        ImportId first = start(site, export, options(true, false));
        assertThat(TermWorld.awaitEnd(dataSource, first, WAIT)).isEqualTo("FAILED");
        probe.reset();
        Map<Long, ItemWorld.Post> before = ItemWorld.posts(dataSource, site);
        assertThat(before.keySet()).contains(9401L, 9408L).doesNotContain(9501L, 9601L);
        assertThat(before.get(9401L).content()).isEqualTo(shows);
        assertThat(FixupWorld.pending(dataSource, site))
                .hasSize(10)
                .allMatch(mark -> mark.endsWith(" {\"text\":true}"));

        // the same export again: it rewrites the texts of the posts the first created, and of its own, once each
        Map<Long, Integer> written = new java.util.concurrent.ConcurrentSkipListMap<>();
        TextProbe.whenTextReplaced(post -> written.merge(post.value(), 1, Integer::sum));
        ImportId second = run(site, export, options(true, false));

        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        long a = rows.get("9001").post();
        assertThat(a).isNotEqualTo(9001);
        String moved = "<img class=\"wp-image-" + a + "\" src=\"" + uploads + "a-1.png\">";
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        List<Long> texts = new ArrayList<>();
        for (String key : rows.keySet()) {
            long post = rows.get(key).post();
            if (!key.equals("9001") && !key.equals("9002")) {
                texts.add(post);
                assertThat(stored.get(post).content()).as("the post %d", post).isEqualTo(moved);
            }
        }
        assertThat(texts).hasSize(17);
        assertThat(written)
                .containsOnlyKeys(texts)
                .allSatisfy((post, times) ->
                        assertThat(times).as("the post %d", post).isEqualTo(1));
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
        assertThat(status(site, second).counts())
                .containsEntry("posts_mapped", 10L)
                .containsEntry("posts_created", 9L)
                .containsEntry("posts_rewritten", 17L);
        // a third import finds nothing left to rewrite
        written.clear();
        ImportId third = run(site, export, options(true, false));
        assertThat(written).isEmpty();
        assertThat(status(site, third).counts().getOrDefault("posts_rewritten", 0L))
                .isZero();
        assertThat(ItemWorld.posts(dataSource, site).get(9401L).content()).isEqualTo(moved);
    }

    @Test
    void anEarlierImportsAttachmentIsCountedUnderTheParentTheNextOneGivesIt() throws Exception {
        // the site has a term of its own; the export names it on an attachment whose parent comes last, and has no
        // term definitions. The first import is cancelled before the parent comes; the second follows the mark the
        // first left. No map row leads to the term: only the attachment does.
        TermSnapshot own = asImporter(
                site,
                () -> terms.create(
                        "shelf",
                        TermChanges.builder().name("S Own").slug("s-own").build()));
        List<CharSequence> items = new ArrayList<>();
        items.add(AttachmentWorld.attachment(
                9701L, "Shelved", null, null, ItemWorld.term("shelf", "s-own", "S Own") + ItemWorld.parent(9790)));
        for (int i = 1; i <= 20; i++) {
            items.add(ItemWorld.item(9710L + i, "Filler " + i, ""));
        }
        items.add(ItemWorld.item(9790L, "post", "publish", "Shelf parent", "parent", ""));
        ImportSource export = ItemWorld.export("http://shelf.example.test", items.toArray(CharSequence[]::new));
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean asked = new AtomicBoolean();
        probe.whenCreated(created -> {
            if (created.post().title().equals("Filler 10") && asked.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set cancel_requested = true where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId first = start(site, export, options(false, false));
        running.set(first);
        worker.startForTest();
        assertThat(TermWorld.awaitEnd(dataSource, first, WAIT)).isEqualTo("CANCELLED");
        probe.reset();
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        long shelved = rows.get("9701").post();
        assertThat(rows).doesNotContainKey("9790");
        assertThat(ItemWorld.posts(dataSource, site).get(shelved).parent()).isNull();
        assertThat(FixupWorld.counts(dataSource, site)).containsEntry("shelf/s-own", 0L);

        ImportId second = run(site, export, options(false, false));

        rows = ItemWorld.rows(dataSource, site);
        assertThat(ItemWorld.posts(dataSource, site).get(shelved).parent())
                .isEqualTo(rows.get("9790").post());
        assertThat(ItemWorld.terms(dataSource, shelved)).containsExactly("shelf/s-own");
        // the attachment is in the term under its published parent now: counted, as a recount by hand counts it
        assertThat(FixupWorld.counts(dataSource, site)).containsEntry("shelf/s-own", 1L);
        Identities.onSite(site, Identities.system(), () -> {
            counting.recount(site, List.of(own.id()));
            return null;
        });
        assertThat(FixupWorld.counts(dataSource, site)).containsEntry("shelf/s-own", 1L);
        // the row whose marks the second import followed is the second import's now
        assertThat(rows.get("9701").job()).isEqualTo(second.value());
        assertThat(status(site, second).counts()).containsEntry("post_parents_set", 1L);
    }

    @Test
    void whatTheReaderRepairedIsReportedThoughTheItemsFilledTheProblems() throws Exception {
        // more items the site cannot take than a job keeps problems for, then a file that ends inside an item
        int max = 1_000;
        List<CharSequence> items = new ArrayList<>();
        for (int i = 1; i <= max + 3; i++) {
            items.add(ItemWorld.item(20_000L + i, "nonesuch", "publish", "Odd " + i, "", ""));
        }
        items.add(ItemWorld.item(30_000L, "Cut off", ""));
        ImportSource.Upload export =
                (ImportSource.Upload) ItemWorld.export("http://many.example.test", items.toArray(CharSequence[]::new));
        String text = Files.readString(export.file(), StandardCharsets.UTF_8);
        Files.writeString(
                export.file(),
                text.substring(0, text.indexOf("<title><![CDATA[Cut off]]>") + 20),
                StandardCharsets.UTF_8);

        ImportId id = run(site, export, options(false, false));

        List<ImportProblem> problems = status(site, id).problems();
        assertThat(problems).hasSize(max + 1);
        assertThat(problems.get(max).code()).isEqualTo("quarkword_import_too_many_problems");
        List<ImportProblem> kept = problems.subList(0, max);
        // the reader's repair has the slot kept for it, after the items' problems that fitted beside it
        assertThat(kept.get(max - 1).code()).isEqualTo("wxr:truncated");
        assertThat(kept.subList(0, max - 1)).allMatch(problem -> problem.code().equals("post_invalid_type"));
        assertThat(problems.get(max).message()).endsWith(" more problems were not kept.");
    }

    /**
     * The import gives post meta numbers as longs, which a JSON column reads back as ints: a post must not be taken
     * for changed after such a write, or every later flush of the batch would write it again. A map row that holds
     * such a node is, which shows the check sees it.
     */
    @Test
    void aMetaNumberIsNotWrittenAgainAtEveryFlush() throws Exception {
        PostId post = asImporter(
                        site,
                        () -> posts.create(PostChanges.builder()
                                .title("Meta")
                                .status("publish")
                                .build()))
                .id();
        List<Boolean> dirty = asImporter(
                site,
                () -> QuarkusTransaction.requiringNew().call(() -> {
                    Session session = map.getEntityManager().unwrap(Session.class);
                    List<Boolean> seen = new ArrayList<>();
                    postImports.addMeta(
                            post,
                            List.of(
                                    new PostImports.MetaEntry("_edit_last", LongNode.valueOf(1)),
                                    new PostImports.MetaEntry("_thumbnail_id", LongNode.valueOf(2))),
                            false);
                    seen.add(session.unwrap(SessionImplementor.class)
                                    .getPersistenceContextInternal()
                                    .getNumberOfManagedEntities()
                            > 0);
                    seen.add(session.isDirty());
                    postImports.replaceMeta(post, "_thumbnail_id", List.of(LongNode.valueOf(3)));
                    seen.add(session.isDirty());
                    ImportMapEntity row = map.record(
                            site,
                            "http://meta.example.test",
                            ImportMap.Kind.POST,
                            "1",
                            post.value(),
                            null,
                            true,
                            null,
                            null);
                    row.pending = JsonNodeFactory.instance.objectNode().put("parent", 5L);
                    map.flush();
                    seen.add(session.isDirty());
                    return seen;
                }));
        assertThat(dirty).containsExactly(true, false, false, true);
    }

    /**
     * The export's text of post 100 after the three rewriters, in the order an import runs them: the base URL
     * rewrite, the attachment map with the photo under its URL as written and as rewritten, and the id remap with
     * the photo's new id (every other id of the text is kept).
     */
    private static String rewritten(String old, String siteUrl, String oldPhoto, String newPhoto, long photo)
            throws Exception {
        String content = null;
        try (WxrReader reader = WxrReader.open(new BufferedInputStream(Files.newInputStream(AuthorWorld.FIXTURE)))) {
            while (reader.hasNext()) {
                if (reader.next() instanceof WxrItem item && Long.valueOf(100).equals(item.postId())) {
                    content = SERVER.here(item.content());
                }
            }
        }
        assertThat(content).isNotNull();
        String moved = BaseUrlRewriter.rewrite(content, old, siteUrl);
        String mapped = AttachmentUrlRemap.of(List.of(
                        new AttachmentUrlRemap.Entry(oldPhoto, newPhoto),
                        new AttachmentUrlRemap.Entry(BaseUrlRewriter.rewriteUrl(oldPhoto, old, siteUrl), newPhoto)))
                .remap(moved);
        return BlockIdRemap.remap(mapped, new IdMapping() {
            @Override
            public OptionalLong post(long oldId) {
                return oldId == 10 ? OptionalLong.of(photo) : OptionalLong.of(oldId);
            }

            @Override
            public OptionalLong term(long oldId) {
                return OptionalLong.empty();
            }
        });
    }

    /**
     * Makes {@code target} the site WordPress's recorded imports found: a post that holds the id 10, with
     * {@code content}, a post titled Dup that names the photo's old URL, the tag t1, and a file under the photo's
     * name.
     */
    private void asWordPressFoundIt(SiteId target, String content) throws Exception {
        PostId ten = asImporter(
                        target,
                        () -> posts.create(PostChanges.builder()
                                .title("Existing ten")
                                .status("publish")
                                .content(content)
                                .importId(10)
                                .build()))
                .id();
        assertThat(ten.value()).isEqualTo(10);
        asImporter(
                target,
                () -> posts.create(PostChanges.builder()
                        .title("Dup")
                        .status("publish")
                        .content("pre-existing dup " + AttachmentWorld.source(SERVER)
                                + "/wp-content/uploads/2019/03/photo.png")
                        .date(LocalDateTime.of(2015, 5, 5, 10, 0))
                        .build()));
        asImporter(
                target,
                () -> terms.create(
                        "post_tag",
                        TermChanges.builder().name("T1 original").slug("t1").build()));
        AttachmentWorld.place(target, "2019/03/photo.png", FixtureServer.image());
    }

    /** A new site with the importer as its administrator, its default category, and no stored file. */
    private SiteId site() throws Exception {
        SiteId created = TestData.site(dataSource);
        TestData.member(dataSource, created, importer, "[\"administrator\"]");
        TermSnapshot uncategorized = asImporter(
                created,
                () -> terms.create(
                        "category",
                        TermChanges.builder()
                                .name("Uncategorized")
                                .slug("uncategorized")
                                .build()));
        TestData.siteOption(
                dataSource,
                created,
                "default_category",
                Long.toString(uncategorized.id().value()));
        AttachmentWorld.clear(created);
        return created;
    }

    /** Waits until the probe has done what it waits for. */
    private void await(AtomicBoolean flag, ImportId id) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && !flag.get()) {
            Thread.sleep(20);
        }
        assertThat(flag)
                .as("the probe of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isTrue();
    }

    /** Waits a moment, then checks that the post has this content: the batch that was changing it has rolled back. */
    private void awaitText(long post, String content) throws InterruptedException {
        Thread.sleep(1_000);
        assertThat(ItemWorld.posts(dataSource, site).get(post).content()).isEqualTo(content);
    }

    private static ImportOptions options(boolean fetch, boolean rewriteUrls) {
        return new ImportOptions(fetch, rewriteUrls, true, Map.of(), Optional.empty(), Optional.empty());
    }

    private <T> T asImporter(SiteId target, java.util.concurrent.Callable<T> work) throws Exception {
        return Identities.onSite(target, Identities.user(importer), work);
    }

    private ImportId start(SiteId target, ImportSource export, ImportOptions options) throws Exception {
        return asImporter(target, () -> imports.start(target, export, options));
    }

    private ImportId run(SiteId target, ImportSource export, ImportOptions options) throws Exception {
        ImportId id = start(target, export, options);
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
        return id;
    }

    private ImportStatus status(SiteId target, ImportId id) throws Exception {
        Optional<ImportStatus> status = asImporter(target, () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
