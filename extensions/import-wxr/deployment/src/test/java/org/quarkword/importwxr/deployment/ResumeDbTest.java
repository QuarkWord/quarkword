package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;

/**
 * Whole imports, every phase, stopped as a crash stops them and taken up again by another worker once their heartbeat
 * is old: in the middle of the items, and between storing an attachment's file and committing its batch. Batches
 * hold five items. A process that is killed and an application that starts again are the integration tests' (the
 * import-wxr integration-test module); here the worker stops the way a dead node's would, and the database and the
 * storage stay as it left them.
 */
class ResumeDbTest {

    static final FixtureServer SERVER = FixtureServer.get();

    private static final Duration WAIT = Duration.ofSeconds(120);

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
                    ResumeDbTest.class,
                    AttachmentProbe.class,
                    FixtureServer.class,
                    AttachmentWorld.class,
                    AttachmentWorld.Media.class,
                    ItemWorld.class,
                    TermWorld.class,
                    FixupWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.batch-size", "5")
            .overrideConfigKey("quarkword.import.fetch.allowed-hosts", SERVER.allowedHosts());

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    AttachmentProbe probe;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        worker.startForTest();
        probe.reset();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        site = TestData.site(dataSource);
        AttachmentWorld.clear(site);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        // on a single site the main site's roles count
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        probe.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void killedMidItemsResumesWithoutDoubles() throws Exception {
        ImportSource big = big(300);
        ImportId id = start(big, false);
        // the third checkpoint of the items is written: the worker stops as a dead node's does
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && !(phase(id).equals("ITEMS") && position(id) >= 15)) {
            Thread.sleep(5);
        }
        worker.stopForTest();
        long stoppedAt = position(id);
        assertThat(phase(id)).isEqualTo("ITEMS");
        assertThat(stoppedAt).isBetween(15L, 299L);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        // every committed batch holds its posts and its rows; nothing of the next one
        assertThat(ItemWorld.posts(dataSource, site)).hasSize((int) stoppedAt);
        assertThat(postRows()).isEqualTo(stoppedAt);

        // the heartbeat grows old; another worker takes the job over from its checkpoint
        ageHeartbeat(id);
        worker.startForTest();
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        Map<Long, ItemWorld.Post> posts = ItemWorld.posts(dataSource, site);
        assertThat(posts).hasSize(300);
        assertThat(postRows()).isEqualTo(300);
        for (int i = 0; i < 300; i++) {
            ItemWorld.Post post = posts.get(1_000L + i);
            assertThat(post).as("post %d", 1_000 + i).isNotNull();
            assertThat(post.title()).isEqualTo("Big " + i);
            // one meta row each, never a second from the batch done again
            JsonNode values = post.meta().path("k");
            assertThat(values.size()).as("values of k on post %d", post.id()).isEqualTo(1);
            assertThat(values.get(0).asText()).isEqualTo("v" + i);
            assertThat(ItemWorld.terms(dataSource, post.id())).containsExactly("category/c" + (i % 20));
        }
        Map<String, Long> counts = FixupWorld.counts(dataSource, site);
        for (int c = 0; c < 20; c++) {
            assertThat(counts).containsEntry("category/c" + c, 15L);
        }
        ImportStatus status = status(id);
        assertThat(status.counts()).containsEntry("posts_created", 300L);
        assertThat(status.total()).isEqualTo(300);
    }

    @Test
    void killedDuringAnAttachmentResumesWithTheSameFileName() throws Exception {
        // the attachment's file is stored and its post written; the node dies before the batch commits. Here another
        // worker's claim makes the batch fail in its place, so the file stays as a dead process leaves it.
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean claimed = new AtomicBoolean();
        AtomicBoolean died = new AtomicBoolean();
        List<String> filesWhenItDied = new ArrayList<>();
        probe.whenAdded(created -> {
            if (created.post().title().equals("Att 20") && claimed.compareAndSet(false, true)) {
                filesWhenItDied.addAll(AttachmentWorld.files(site));
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get().value());
                // set last, so the test thread sees the file list once it sees the flag
                died.set(true);
            }
        });
        List<String> temporaryBefore = temporaryFiles();
        String old = "http://resume.example.test";
        String blob = SERVER.url("/noext/blob");
        worker.stopForTest();
        ImportId id = start(
                ItemWorld.export(
                        old,
                        ItemWorld.item(4001L, "Uses", ItemWorld.meta("_thumbnail_id", "20")),
                        AttachmentWorld.attachmentOn("2021-06-06 06:06:06", 20L, "Att 20", blob, null, ""),
                        ItemWorld.item(
                                4002L,
                                "post",
                                "publish",
                                "Shows",
                                "<img src=\"" + blob + "\" class=\"wp-image-20\">",
                                "")),
                true);
        running.set(id);
        worker.startForTest();
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && !died.get()) {
            Thread.sleep(20);
        }
        assertThat(died.get()).isTrue();
        // the batch rolled back: no post, no media row; the file is there, and the job named it first
        deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline
                && !AttachmentWorld.media(dataSource, site).isEmpty()) {
            Thread.sleep(20);
        }
        String key = "sites/" + site.value() + "/2021/06/blob.png";
        assertThat(filesWhenItDied).containsExactly("2021/06/blob.png");
        assertThat(AttachmentWorld.files(site)).containsExactly("2021/06/blob.png");
        assertThat(AttachmentWorld.media(dataSource, site)).isEmpty();
        assertThat(Jdbc.strings(dataSource, "select pending_storage_key from qw_import_job where id = ?", id.value()))
                .singleElement(org.assertj.core.api.InstanceOfAssertFactories.STRING)
                .endsWith(key);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");

        ageHeartbeat(id);
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        // the same name, one file, one media row, one post; every phase ran over them
        assertThat(AttachmentWorld.files(site)).containsExactly("2021/06/blob.png");
        Map<Long, AttachmentWorld.Media> media = AttachmentWorld.media(dataSource, site);
        assertThat(media.keySet()).containsExactly(20L);
        assertThat(media.get(20L).key()).isEqualTo(key);
        assertThat(ItemWorld.posts(dataSource, site).values())
                .filteredOn(post -> post.title().equals("Att 20"))
                .hasSize(1);
        assertThat(Jdbc.strings(dataSource, "select pending_storage_key from qw_import_job where id = ?", id.value()))
                .containsExactly((String) null);
        assertThat(temporaryFiles()).isEqualTo(temporaryBefore);
        // the featured image and the content name the attachment and its new file
        Map<Long, ItemWorld.Post> posts = ItemWorld.posts(dataSource, site);
        assertThat(posts.get(4001L).meta().path("_thumbnail_id").path(0).asLong())
                .isEqualTo(20L);
        assertThat(posts.get(4002L).content())
                .isEqualTo("<img src=\"" + ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/"
                        + site.value() + "/2021/06/blob.png\" class=\"wp-image-20\">");
        ImportStatus status = status(id);
        assertThat(status.counts()).containsEntry("attachments_created", 1L).containsEntry("posts_created", 2L);
    }

    // ---- helpers

    /**
     * An export of {@code count} published posts with the ids 1000 and up, made as the recorded large WordPress runs
     * were: one paragraph block of about two kilobytes, one of twenty categories and one meta row each.
     */
    private static ImportSource big(int count) throws IOException {
        Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
        Path file = directory.resolve(UUID.randomUUID() + ".xml");
        String body =
                "<!-- wp:paragraph --><p>" + "lorem ipsum dolor sit amet ".repeat(75) + "</p><!-- /wp:paragraph -->";
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            out.write("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n<rss version=\"2.0\""
                    + " xmlns:excerpt=\"http://wordpress.org/export/1.2/excerpt/\""
                    + " xmlns:content=\"http://purl.org/rss/1.0/modules/content/\""
                    + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n"
                    + "<channel>\n<wp:wxr_version>1.2</wp:wxr_version>\n"
                    + "<wp:base_site_url>http://127.0.0.1:8099/old</wp:base_site_url>\n");
            for (int i = 0; i < count; i++) {
                long id = 1_000L + i;
                out.write("<item><title><![CDATA[Big " + i + "]]></title><dc:creator><![CDATA[admin]]></dc:creator>"
                        + "<guid isPermaLink=\"false\">http://127.0.0.1:8099/old/?p=" + id + "</guid>"
                        + "<content:encoded><![CDATA[" + body + "]]></content:encoded>"
                        + "<excerpt:encoded><![CDATA[]]></excerpt:encoded><wp:post_id>" + id + "</wp:post_id>"
                        + "<wp:post_date><![CDATA[2020-01-01 00:00:00]]></wp:post_date>"
                        + "<wp:post_date_gmt><![CDATA[2020-01-01 00:00:00]]></wp:post_date_gmt>"
                        + "<wp:comment_status>open</wp:comment_status><wp:ping_status>open</wp:ping_status>"
                        + "<wp:post_name>big-" + i + "</wp:post_name><wp:status>publish</wp:status>"
                        + "<wp:post_parent>0</wp:post_parent><wp:menu_order>0</wp:menu_order>"
                        + "<wp:post_type>post</wp:post_type><wp:post_password></wp:post_password>"
                        + "<wp:is_sticky>0</wp:is_sticky><category domain=\"category\" nicename=\"c" + (i % 20)
                        + "\"><![CDATA[C" + (i % 20) + "]]></category><wp:postmeta><wp:meta_key>k</wp:meta_key>"
                        + "<wp:meta_value><![CDATA[v" + i + "]]></wp:meta_value></wp:postmeta></item>\n");
            }
            out.write("</channel></rss>\n");
        }
        return new ImportSource.Upload(file, "big.xml");
    }

    private ImportId start(ImportSource source, boolean fetch) throws Exception {
        return Identities.onSite(
                site,
                Identities.user(importer),
                () -> imports.start(
                        site,
                        source,
                        new ImportOptions(fetch, true, true, Map.of(), Optional.empty(), Optional.empty())));
    }

    private ImportStatus status(ImportId id) throws Exception {
        return Identities.onSite(site, Identities.user(importer), () -> imports.status(id))
                .orElseThrow();
    }

    private String phase(ImportId id) {
        return Jdbc.strings(dataSource, "select phase from qw_import_job where id = ?", id.value())
                .get(0);
    }

    private long position(ImportId id) {
        return Jdbc.count(dataSource, "select position from qw_import_job where id = ?", id.value());
    }

    private long postRows() {
        return Jdbc.count(
                dataSource, "select count(*) from qw_import_map where site_id = ? and kind = 'post'", site.value());
    }

    private void ageHeartbeat(ImportId id) {
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
    }

    /** The files in the storage's temporary folder. */
    private static List<String> temporaryFiles() throws IOException {
        Path folder = AttachmentWorld.MEDIA.resolve(".tmp");
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }
}
