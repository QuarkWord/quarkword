package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.groups.Tuple;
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
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.media.Media;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;

/**
 * The attachments of an export: fetched from the {@link FixtureServer}, which this application may reach on its
 * loopback address, and stored through the media library. The fixture export is compared with WordPress's recorded
 * imports of it, into a site set up as WordPress's was: a post holds the id 10, and the uploads folder already has
 * {@code 2019/03/photo.png}. Later phases are left out, so the tests see what the items phase left. Batches hold
 * seven items.
 */
class AttachmentStepDbTest {

    static final FixtureServer SERVER = FixtureServer.get();

    private static final Duration WAIT = Duration.ofSeconds(90);

    private static final String FAILED = "attachment_fetch_failed";

    private static final String REFUSED_URL =
            "Request failed due to an error: A valid URL was not provided. (http_request_failed)";

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
                    AttachmentStepDbTest.class,
                    ItemPhaseSteps.class,
                    AttachmentProbe.class,
                    FixtureServer.class,
                    AttachmentWorld.class,
                    AttachmentWorld.Media.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.batch-size", "7")
            // the metadata address is listed too: a listed host never reaches a link-local address
            .overrideConfigKey("quarkword.import.fetch.allowed-hosts", SERVER.allowedHosts() + ",169.254.169.254");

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
    AttachmentProbe probe;

    @Inject
    Posts posts;

    @Inject
    Media media;

    SiteId site;

    /** The importing user: an administrator of the site. */
    UserId importer;

    PostId existingTen;

    @BeforeEach
    void theSiteAsWordPressFoundIt() throws Exception {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        probe.reset();
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        site = TestData.site(dataSource);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
        existingTen = asImporter(() -> posts.create(PostChanges.builder()
                        .title("Existing ten")
                        .status("publish")
                        .content("pre-existing post 10")
                        .importId(10)
                        .build()))
                .id();
        assertThat(existingTen.value()).isEqualTo(10);
        AttachmentWorld.clear(site);
        AttachmentWorld.place(site, "2019/03/photo.png", FixtureServer.image());
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        probe.reset();
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void fixtureFiles() throws Exception {
        ImportId id = run(AttachmentWorld.fixture(SERVER), options(true));

        // the files WordPress's recorded import left in its uploads folder
        JsonNode wordpress = AuthorWorld.wordpressRun();
        List<String> theirs = new ArrayList<>();
        wordpress.path("files").forEach(file -> theirs.add(file.asText().substring("uploads/".length())));
        assertThat(theirs)
                .containsExactly(
                        "2018/07/rel.png",
                        "2019/03/photo-1.png",
                        "2019/03/photo.png",
                        "2021/06/blob.png",
                        "2021/06/named-file.png",
                        "2021/06/redirect.png",
                        "2021/06/wrongext.png");
        assertThat(AttachmentWorld.files(site)).containsExactlyElementsOf(theirs);

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        Map<Long, AttachmentWorld.Media> media = AttachmentWorld.media(dataSource, site);
        Map<Long, JsonNode> theirPosts = ItemWorld.wordpressPosts(wordpress);

        // the id 10 is taken: the photo gets a new one, here and in WordPress (12 there); every other id is kept
        long photo = rows.get("10").post();
        assertThat(photo).isNotEqualTo(10);
        assertThat(theirPosts.get(12L).path("post_title").asText()).isEqualTo("Photo");
        Map<Long, Long> ours = Map.of(12L, photo, 20L, 20L, 21L, 21L, 23L, 23L, 26L, 26L, 27L, 27L);
        assertThat(media.keySet()).containsExactlyInAnyOrderElementsOf(ours.values());
        String uploads = ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/" + site.value() + "/";
        for (Map.Entry<Long, Long> pair : ours.entrySet()) {
            JsonNode theirPost = theirPosts.get(pair.getKey());
            ItemWorld.Post post = stored.get(pair.getValue());
            String file =
                    theirPost.path("guid").asText().substring("http://127.0.0.1:8099/wp-content/uploads/".length());
            assertThat(post)
                    .as("the attachment of WordPress's %d", pair.getKey())
                    .satisfies(found -> {
                        assertThat(found.type()).isEqualTo("attachment");
                        assertThat(found.title())
                                .isEqualTo(theirPost.path("post_title").asText());
                        assertThat(found.slug())
                                .isEqualTo(theirPost.path("post_name").asText());
                        assertThat(found.status())
                                .isEqualTo(theirPost.path("post_status").asText());
                        assertThat(found.publishedAt())
                                .isEqualTo(theirPost.path("post_date_gmt").asText());
                        assertThat(found.content())
                                .isEqualTo(theirPost.path("post_content").asText());
                        assertThat(found.excerpt())
                                .isEqualTo(theirPost.path("post_excerpt").asText());
                        assertThat(found.commentStatus())
                                .isEqualTo(theirPost.path("comment_status").asText());
                        assertThat(found.pingStatus())
                                .isEqualTo(theirPost.path("ping_status").asText());
                        // the guid is the new file's URL, as in WordPress
                        assertThat(found.guid()).isEqualTo(uploads + file);
                    });
            assertThat(media.get(pair.getValue())).satisfies(row -> {
                assertThat(AttachmentWorld.path(site, row.key())).isEqualTo(file);
                assertThat(row.mimeType())
                        .isEqualTo(theirPost.path("post_mime_type").asText());
                assertThat(row.processing()).isEqualTo("done");
            });
        }
        // WordPress keeps the alternative text as post meta; here it is the media row's
        assertThat(ItemWorld.wordpressMeta(wordpress, 12)).contains(Map.entry("_wp_attachment_image_alt", "alt text"));
        assertThat(media.get(photo).altText()).isEqualTo("alt text");
        assertThat(stored.get(photo).meta().has("_wp_attachment_image_alt")).isFalse();
        // the meta the file gives again is not imported
        assertThat(stored.get(photo).meta().has("_wp_attached_file")).isFalse();
        assertThat(stored.get(photo).meta().has("_wp_attachment_metadata")).isFalse();
        // its parent comes later in the export: noted for the fix-ups
        assertThat(rows.get("10").pending()).isEqualTo(TermWorld.json("{\"parent\":100,\"text\":true}"));
        // the featured image of post 100 is the photo under its new id, as in WordPress
        assertThat(ItemWorld.wordpressMeta(wordpress, 100)).contains(Map.entry("_thumbnail_id", "12"));
        assertThat(stored.get(100L).meta().path("_thumbnail_id").path(0).asLong())
                .isEqualTo(photo);

        // what the fix-ups need: the URLs WordPress maps to the new file, and the new file's URL
        Map<String, JsonNode> data = AttachmentWorld.data(dataSource, site);
        String old = AttachmentWorld.source(SERVER);
        assertThat(AttachmentWorld.texts(data.get("10").path("urls")))
                .containsExactly(old + "/wp-content/uploads/2019/03/photo.png");
        assertThat(data.get("10").path("url").asText()).isEqualTo(uploads + "2019/03/photo-1.png");
        assertThat(AttachmentWorld.texts(data.get("20").path("urls")))
                .containsExactly(old + "/noext/blob", old + "/?p=20");
        assertThat(AttachmentWorld.texts(data.get("23").path("urls")))
                .containsExactly(old + "/wp-content/uploads/2018/07/rel.png", old + "/?p=23");
        assertThat(AttachmentWorld.texts(data.get("27").path("urls")))
                .containsExactly(
                        old + "/redirect.png", old + "/?p=27", SERVER.url("/wp-content/uploads/2017/01/target.png"));
        assertThat(data.get("27").path("url").asText()).isEqualTo(uploads + "2021/06/redirect.png");

        ImportStatus status = status(id);
        assertThat(status.counts()).containsEntry("attachments_created", 6L);
        assertThat(status.counts()).containsEntry("attachments_without_file", 5L);
        assertThat(status.skipped()).doesNotContainKey("attachments");
        assertThat(pendingKey(id)).isNull();
    }

    @Test
    void failuresKeepThePost() throws Exception {
        // a post whose featured image is an attachment that cannot be fetched
        ImportId id = run(
                AttachmentWorld.fixture(
                        SERVER, ItemWorld.item(900L, "Featured", ItemWorld.meta("_thumbnail_id", "22"))),
                options(true));

        // WordPress imports none of the five: its recorded run has no such post
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(AuthorWorld.wordpressRun());
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<Long, AttachmentWorld.Media> media = AttachmentWorld.media(dataSource, site);
        Map<String, JsonNode> data = AttachmentWorld.data(dataSource, site);
        String old = AttachmentWorld.source(SERVER);
        for (long failed : List.of(22L, 24L, 25L, 28L, 29L)) {
            assertThat(theirs).doesNotContainKey(failed);
            assertThat(stored.get(failed)).as("the attachment %d", failed).satisfies(post -> {
                assertThat(post.type()).isEqualTo("attachment");
                assertThat(post.title()).isEqualTo("Att " + failed);
                assertThat(post.status()).isEqualTo("inherit");
                assertThat(post.slug()).isEqualTo("att-" + failed);
                assertThat(post.publishedAt()).isEqualTo("2021-06-06 06:06:06");
                // the export's guid, kept
                assertThat(post.guid()).isEqualTo(old + "/?p=" + failed);
            });
            assertThat(media).doesNotContainKey(failed);
            // its URLs are known, and have no new file
            assertThat(data.get(Long.toString(failed)).has("url")).isFalse();
        }
        assertThat(AttachmentWorld.texts(data.get("22").path("urls")))
                .containsExactly(old + "/wp-content/uploads/2019/03/missing.png", old + "/?p=22");

        // the lines WordPress prints for them, with the reasons its debug mode adds
        ImportStatus status = status(id);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .containsExactly(
                        failed("Att 22", "Remote server returned the following unexpected result: Not Found (404)"),
                        // the media library's refusal; WordPress words it otherwise
                        failed("Att 24", "Sorry, you are not allowed to upload this file type."),
                        failed("Att 25", "Zero size file downloaded"),
                        failed("Att 28", REFUSED_URL),
                        failed("Att 29", REFUSED_URL));
        assertThat(status.counts()).containsEntry("attachments_without_file", 5L);
        // a featured image that names such an attachment is that post
        assertThat(stored.get(900L).meta().path("_thumbnail_id").path(0).asLong())
                .isEqualTo(22);
        // nothing of them is stored
        assertThat(AttachmentWorld.files(site)).noneMatch(file -> file.contains("evil") || file.contains("missing"));
    }

    @Test
    void privateAddressRefusedWithoutAllowance() throws Exception {
        // the same server under a name the list does not hold, and the metadata address, which the list does hold
        String unlisted = "http://localhost:" + SERVER.port();
        long before = SERVER.log().size();
        ImportId id = run(
                ItemWorld.export(
                        "http://refused.example.test",
                        AttachmentWorld.attachment(
                                3001L, "Unlisted", unlisted + "/wp-content/uploads/2019/03/a.png", null, ""),
                        AttachmentWorld.attachment(3002L, "Unlisted too", unlisted + "/noext/blob", null, ""),
                        AttachmentWorld.attachment(
                                3003L, "Metadata", "http://169.254.169.254/latest/meta-data/a.png", null, ""),
                        AttachmentWorld.attachment(3004L, "Redirected", SERVER.url("/to-metadata"), null, "")),
                options(true));

        ImportStatus status = status(id);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .containsExactly(
                        failed("Unlisted", REFUSED_URL),
                        failed("Unlisted too", REFUSED_URL),
                        failed("Metadata", REFUSED_URL),
                        failed("Redirected", REFUSED_URL));
        assertThat(AttachmentWorld.media(dataSource, site)).isEmpty();
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png");
        // nothing was asked of the unlisted host; the redirect was asked for and not followed
        assertThat(SERVER.log().subList((int) before, SERVER.log().size())).containsExactly("GET /to-metadata");
        assertThat(ItemWorld.posts(dataSource, site).keySet()).contains(3001L, 3002L, 3003L, 3004L);
    }

    @Test
    void fetchOffSkipsDownloadsButKeepsPosts() throws Exception {
        long before = SERVER.log().size();
        ImportId id = run(AttachmentWorld.fixture(SERVER), options(false));

        assertThat(SERVER.log()).hasSize((int) before);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        List<Long> attachments = new ArrayList<>(List.of(20L, 21L, 22L, 23L, 24L, 25L, 26L, 27L, 28L, 29L));
        attachments.add(rows.get("10").post());
        for (long attachment : attachments) {
            assertThat(stored.get(attachment).type()).isEqualTo("attachment");
        }
        assertThat(AttachmentWorld.media(dataSource, site)).isEmpty();
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png");
        ImportStatus status = status(id);
        assertThat(status.counts()).containsEntry("attachments_without_file", 11L);
        assertThat(status.counts()).doesNotContainKey("attachments_created");
        // not fetching was asked for: no line per attachment
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .isEmpty();
    }

    @Test
    void orphanFileFromACrashedStoreIsReusedOnResume() throws Exception {
        // the file of the attachment is stored and its post written; then the application dies before the batch
        // commits. Here another worker's claim makes the batch fail in its place.
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean died = new AtomicBoolean();
        List<Object> seen = new ArrayList<>();
        probe.whenAdded(created -> {
            if (created.post().title().equals("Att 20") && died.compareAndSet(false, true)) {
                seen.add(AttachmentWorld.files(site));
                seen.add(pendingKey(running.get()));
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId id = start(
                ItemWorld.export(
                        "http://crash.example.test",
                        ItemWorld.item(4001L, "Before", ""),
                        AttachmentWorld.attachmentOn(
                                "2021-06-06 06:06:06", 20L, "Att 20", SERVER.url("/noext/blob"), null, ""),
                        ItemWorld.item(4002L, "After", "")),
                options(true));
        running.set(id);
        worker.startForTest();
        await(died, id);
        awaitNoPost("Att 20");
        String key = "sites/" + site.value() + "/2021/06/blob.png";
        // the file was there under its final name, and the job had noted that name before the write
        assertThat(seen).containsExactly(List.of("2019/03/photo.png", "2021/06/blob.png"), key);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        assertThat(pendingKey(id)).isEqualTo(key);
        // with the key, the size and the SHA-256 of the file that was to be there
        byte[] image = FixtureServer.image();
        assertThat(note(id)).isEqualTo(image.length + ":" + sha256(image) + ":" + key);
        // the batch did not commit; its file stays, as a process that dies leaves it
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2021/06/blob.png");
        assertThat(AttachmentWorld.media(dataSource, site)).isEmpty();

        // the job's heartbeat grows old and it is taken up again
        long fetched = SERVER.requests("/noext/blob");
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        // the same name, one file, one post
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2021/06/blob.png");
        Map<Long, AttachmentWorld.Media> media = AttachmentWorld.media(dataSource, site);
        assertThat(media.keySet()).containsExactly(20L);
        assertThat(media.get(20L).key()).isEqualTo(key);
        assertThat(ItemWorld.posts(dataSource, site).values())
                .filteredOn(post -> post.title().equals("Att 20"))
                .hasSize(1);
        assertThat(pendingKey(id)).isNull();
        assertThat(SERVER.requests("/noext/blob")).isEqualTo(fetched + 1);
        ImportStatus status = status(id);
        assertThat(status.counts()).containsEntry("attachments_created", 1L);
        assertThat(status.counts()).containsEntry("posts_created", 2L);
    }

    @Test
    void generatedSizesFollowTheResumedName() throws Exception {
        // as above, with an image large enough for generated sizes: none exists before the rows are committed, so
        // the resumed store finds its name free of them too
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean died = new AtomicBoolean();
        List<Object> seen = new ArrayList<>();
        probe.whenAdded(created -> {
            if (created.post().title().equals("Big") && died.compareAndSet(false, true)) {
                seen.add(AttachmentWorld.files(site));
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId id = start(
                ItemWorld.export(
                        "http://sizes.example.test",
                        AttachmentWorld.attachmentOn(
                                "2021-06-06 06:06:06", 4101L, "Big", SERVER.url("/big/wide.png"), null, "")),
                options(true));
        running.set(id);
        worker.startForTest();
        await(died, id);
        awaitNoPost("Big");
        // the crashed store had written the main file alone, and it is still there
        assertThat(seen).containsExactly(List.of("2019/03/photo.png", "2021/06/wide.png"));
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2021/06/wide.png");

        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        AttachmentWorld.Media row = AttachmentWorld.media(dataSource, site).get(4101L);
        assertThat(AttachmentWorld.path(site, row.key())).isEqualTo("2021/06/wide.png");
        assertThat(row.processing()).isEqualTo("done");
        List<String> sizes = new ArrayList<>();
        row.sizes().forEach(size -> sizes.add("2021/06/" + size.path("file").asText()));
        assertThat(sizes).contains("2021/06/wide-150x150.png", "2021/06/wide-300x225.png");
        List<String> expected = new ArrayList<>(sizes);
        expected.add("2019/03/photo.png");
        expected.add("2021/06/wide.png");
        // the main file and its sizes, each once, and no second name
        assertThat(AttachmentWorld.files(site)).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void sizesLeftUnmadeByACrashAreMadeOnResume() throws Exception {
        // the batch that stores the image commits; the application dies before its sizes are made
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean died = new AtomicBoolean();
        probe.whenAdded(created -> {
            if (created.post().title().equals("Big") && died.compareAndSet(false, true)) {
                Arc.container()
                        .instance(TransactionSynchronizationRegistry.class)
                        .get()
                        .registerInterposedSynchronization(new Synchronization() {
                            @Override
                            public void beforeCompletion() {}

                            @Override
                            public void afterCompletion(int status) {
                                if (status == Status.STATUS_COMMITTED) {
                                    Jdbc.update(
                                            dataSource,
                                            "update qw_import_job set version = version + 1 where id = ?",
                                            running.get().value());
                                }
                            }
                        });
            }
        });
        worker.stopForTest();
        ImportId id = start(
                ItemWorld.export(
                        "http://unmade.example.test",
                        AttachmentWorld.attachmentOn(
                                "2021-06-06 06:06:06", 4201L, "Big", SERVER.url("/big/late.png"), null, ""),
                        ItemWorld.item(4202L, "After", "")),
                options(true));
        running.set(id);
        worker.startForTest();
        await(died, id);
        awaitPost("Big");
        Thread.sleep(1_000);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        assertThat(AttachmentWorld.media(dataSource, site).get(4201L).processing())
                .isEqualTo("pending");
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2021/06/late.png");

        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        assertThat(AttachmentWorld.media(dataSource, site).get(4201L).processing())
                .isEqualTo("done");
        assertThat(AttachmentWorld.files(site))
                .contains("2021/06/late.png", "2021/06/late-150x150.png", "2021/06/late-300x225.png");
        assertThat(SERVER.requests("/big/late.png")).isEqualTo(1);
    }

    @Test
    void aCancelledImportLeavesNoFileOfACrashedStore() throws Exception {
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean died = new AtomicBoolean();
        probe.whenAdded(created -> {
            if (created.post().title().equals("Gone") && died.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId id = start(
                ItemWorld.export(
                        "http://cancel.example.test",
                        AttachmentWorld.attachmentOn(
                                "2021-06-06 06:06:06",
                                4301L,
                                "Gone",
                                SERVER.url("/wp-content/uploads/x/gone.png"),
                                null,
                                "")),
                options(true));
        running.set(id);
        worker.startForTest();
        await(died, id);
        awaitNoPost("Gone");
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2021/06/gone.png");
        // the job still names the file it was writing
        assertThat(pendingKey(id)).isEqualTo("sites/" + site.value() + "/2021/06/gone.png");

        asImporter(() -> imports.cancel(id));
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("CANCELLED");

        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png");
        assertThat(pendingKey(id)).isNull();
    }

    @Test
    void everyStoredFileBeginsABatch() throws Exception {
        // a batch stores one file, before it writes anything else: when an attachment's file is stored, every item
        // before it is committed, so the job notes one file at a time and a crash leaves at most that one
        AtomicReference<ImportId> running = new AtomicReference<>();
        List<String> seen = new java.util.concurrent.CopyOnWriteArrayList<>();
        probe.whenAdded(added -> seen.add(added.post().title() + " after "
                + Jdbc.count(
                        dataSource,
                        "select position from qw_import_job where id = ?",
                        running.get().value())
                + ", noted " + pendingKey(running.get())));
        String folder = "/wp-content/uploads/b/";
        worker.stopForTest();
        ImportId id = start(
                ItemWorld.export(
                        "http://batches.example.test",
                        ItemWorld.item(7801L, "One", ""),
                        AttachmentWorld.attachment(7802L, "Two", SERVER.url(folder + "two.png"), null, ""),
                        AttachmentWorld.attachment(7803L, "Three", SERVER.url(folder + "three.png"), null, ""),
                        ItemWorld.item(7804L, "Four", ""),
                        // its file is missing: it starts no batch
                        AttachmentWorld.attachment(7805L, "Five", SERVER.url(folder + "missing.png"), null, ""),
                        AttachmentWorld.attachment(7806L, "Six", SERVER.url(folder + "six.png"), null, ""),
                        ItemWorld.item(7807L, "Seven", "")),
                options(true));
        running.set(id);
        worker.startForTest();
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        String keys = "sites/" + site.value() + "/2020/01/";
        assertThat(seen)
                .containsExactly(
                        "Two after 1, noted " + keys + "two.png",
                        "Three after 2, noted " + keys + "three.png",
                        // without a file of its own it goes with the batch of the file before it
                        "Five after 2, noted " + keys + "three.png",
                        "Six after 5, noted " + keys + "six.png");
        assertThat(pendingKey(id)).isNull();
        assertThat(status(id).counts())
                .containsEntry("posts_created", 3L)
                .containsEntry("attachments_created", 3L)
                .containsEntry("attachments_without_file", 1L);
    }

    @Test
    void pathTraversalInAttachedFileIsIgnored() throws Exception {
        String url = SERVER.url("/wp-content/uploads/1999/01/");
        run(
                ItemWorld.export(
                        "http://folders.example.test",
                        AttachmentWorld.attachment(
                                5001L,
                                "Kept",
                                url + "kept.png",
                                null,
                                ItemWorld.meta("_wp_attached_file", "2019/03/kept.png")),
                        AttachmentWorld.attachment(
                                5002L,
                                "Up",
                                url + "up.png",
                                null,
                                ItemWorld.meta("_wp_attached_file", "../../etc/up.png")),
                        AttachmentWorld.attachment(
                                5003L,
                                "Thirteen",
                                url + "thirteen.png",
                                null,
                                ItemWorld.meta("_wp_attached_file", "2019/13/thirteen.png")),
                        AttachmentWorld.attachment(
                                5004L,
                                "Zero",
                                url + "zero.png",
                                null,
                                ItemWorld.meta("_wp_attached_file", "2019/00/zero.png")),
                        AttachmentWorld.attachment(
                                5005L,
                                "Deep",
                                url + "deep.png",
                                null,
                                ItemWorld.meta("_wp_attached_file", "2019/03/../../../deep.png")),
                        AttachmentWorld.attachment(
                                5006L,
                                "Short",
                                url + "short.png",
                                null,
                                ItemWorld.meta("_wp_attached_file", "19/03/short.png")),
                        AttachmentWorld.attachment(5007L, "None", url + "none.png", null, "")),
                options(true));

        // the items are dated 2020-01-02: every folder that is not a year and a month of the calendar is that date's
        assertThat(AttachmentWorld.files(site))
                .containsExactly(
                        "2019/03/deep.png",
                        "2019/03/kept.png",
                        "2019/03/photo.png",
                        "2020/01/none.png",
                        "2020/01/short.png",
                        "2020/01/thirteen.png",
                        "2020/01/up.png",
                        "2020/01/zero.png");
        assertThat(AttachmentWorld.media(dataSource, site)).hasSize(7);
    }

    @Test
    void theUrlIsTheAttachmentUrlElseTheGuid() throws Exception {
        String folder = SERVER.url("/wp-content/uploads/2000/02/");
        long guidAsked = SERVER.requests("/wp-content/uploads/2000/02/never.png");
        long pathAsked = SERVER.requests("/old/wp-content/uploads/2000/02/path.png");
        ImportId id = run(
                ItemWorld.export(
                        SERVER.url("/old"),
                        // both: the attachment URL is fetched, the guid never
                        AttachmentWorld.attachment(6001L, "Both", folder + "both.png", folder + "never.png", ""),
                        // the guid alone
                        AttachmentWorld.attachment(6002L, "Guid", null, folder + "guid.png", ""),
                        // a path is read under the export's base URL
                        AttachmentWorld.attachment(6003L, "Path", "/wp-content/uploads/2000/02/path.png", null, ""),
                        // neither
                        AttachmentWorld.attachment(6004L, "Neither", null, null, ""),
                        // a slash alone is no path
                        AttachmentWorld.attachment(6005L, "Slash", "/", null, "")),
                options(true));

        assertThat(AttachmentWorld.files(site))
                .containsExactly("2019/03/photo.png", "2020/01/both.png", "2020/01/guid.png", "2020/01/path.png");
        assertThat(SERVER.requests("/wp-content/uploads/2000/02/never.png")).isEqualTo(guidAsked);
        assertThat(SERVER.requests("/old/wp-content/uploads/2000/02/path.png")).isEqualTo(pathAsked + 1);
        Map<String, JsonNode> data = AttachmentWorld.data(dataSource, site);
        assertThat(AttachmentWorld.texts(data.get("6001").path("urls")))
                .containsExactly(folder + "both.png", folder + "never.png");
        assertThat(AttachmentWorld.texts(data.get("6002").path("urls"))).containsExactly(folder + "guid.png");
        assertThat(AttachmentWorld.texts(data.get("6003").path("urls")))
                .containsExactly(SERVER.url("/old/wp-content/uploads/2000/02/path.png"));
        assertThat(status(id).problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .containsExactly(failed("Neither", REFUSED_URL), failed("Slash", REFUSED_URL));
    }

    @Test
    void aSecondImportFetchesNothing() throws Exception {
        String folder = "/wp-content/uploads/2001/03/";
        ImportSource export = ItemWorld.export(
                "http://again.example.test",
                AttachmentWorld.attachment(7001L, "Stored", SERVER.url(folder + "stored.png"), null, ""),
                AttachmentWorld.attachment(7002L, "Missing", SERVER.url(folder + "missing.png"), null, ""));
        ImportId first = run(export, options(true));
        assertThat(status(first).counts())
                .containsEntry("attachments_created", 1L)
                .containsEntry("attachments_without_file", 1L);
        assertThat(SERVER.requests(folder + "stored.png")).isEqualTo(1);
        assertThat(SERVER.requests(folder + "missing.png")).isEqualTo(1);
        // both are renamed since: only the map still knows them
        Jdbc.update(dataSource, "update qw_post set title = 'Renamed' where id in (7001, 7002)");

        ImportId second = run(export, options(true));

        // both are known: the stored one is not fetched again, and the failed download is not tried again
        assertThat(SERVER.requests(folder + "stored.png")).isEqualTo(1);
        assertThat(SERVER.requests(folder + "missing.png")).isEqualTo(1);
        ImportStatus status = status(second);
        assertThat(status.counts()).containsEntry("posts_mapped", 2L);
        assertThat(status.counts()).doesNotContainKeys("attachments_created", "attachments_without_file");
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2020/01/stored.png");
        assertThat(ItemWorld.posts(dataSource, site).values())
                .filteredOn(post -> post.type().equals("attachment"))
                .hasSize(2);
    }

    @Test
    void anAttachmentTheSiteHasIsUsedAndNotFetched() throws Exception {
        String folder = "/wp-content/uploads/2002/04/";
        run(
                ItemWorld.export(
                        "http://first.example.test",
                        AttachmentWorld.attachment(7101L, "Same", SERVER.url(folder + "same.png"), null, "")),
                options(true));
        long asked = SERVER.requests(folder + "same.png");

        // another export names an attachment with that title and date: WordPress's duplicate check finds it
        ImportId id = run(
                ItemWorld.export(
                        "http://second.example.test",
                        AttachmentWorld.attachment(7201L, "Same", SERVER.url(folder + "same.png"), null, "")),
                options(true));

        assertThat(SERVER.requests(folder + "same.png")).isEqualTo(asked);
        ImportStatus status = status(id);
        assertThat(status.problems())
                .contains(ImportProblem.about("post_exists", "Same", "Media “Same” already exists."));
        assertThat(status.counts()).containsEntry("posts_existing", 1L);
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2020/01/same.png");
        assertThat(ItemWorld.rows(dataSource, site).get("7201")).satisfies(row -> {
            assertThat(row.post()).isEqualTo(7101);
            assertThat(row.created()).isFalse();
        });
    }

    @Test
    void namesComeFromTheHeaderTheUrlAndTheType() throws Exception {
        // each name as WordPress's importer stored it in a recorded run against the same answers
        ImportId id = run(
                ItemWorld.export(
                        "http://names.example.test",
                        // the header's name wins over the URL's
                        AttachmentWorld.attachment(7301L, "Header", SERVER.url("/cd?name=From+Header.png"), null, ""),
                        // a name without extension gets the first extension of the type
                        AttachmentWorld.attachment(7302L, "Typed", SERVER.url("/typed?type=image%2Fpng"), null, ""),
                        // the type is compared as the header writes it: with a parameter it is no known type
                        AttachmentWorld.attachment(
                                7316L,
                                "Typed more",
                                SERVER.url("/typed?type=image%2Fpng%3B+charset%3Dbinary"),
                                null,
                                ""),
                        // the query is no part of the name
                        AttachmentWorld.attachment(
                                7303L, "Query", SERVER.url("/wp-content/uploads/a/query.png?x=1.gif#y.gif"), null, ""),
                        // a name the content corrects
                        AttachmentWorld.attachment(7304L, "Wrong", SERVER.url("/wrongext.jpg"), null, ""),
                        // slashes in a header's name are dropped, not followed
                        AttachmentWorld.attachment(
                                7305L, "Header up", SERVER.url("/cd?name=..%2F..%2Fup-header.png"), null, ""),
                        AttachmentWorld.attachment(
                                7306L, "Header dir", SERVER.url("/cd?name=a%2Fb%2Fdir-header.png"), null, ""),
                        AttachmentWorld.attachment(
                                7307L, "Header back", SERVER.url("/cd?name=..%5C..%5Cback-header.png"), null, ""),
                        // the header's name decides the type too
                        AttachmentWorld.attachment(7308L, "Header php", SERVER.url("/cd?name=header.php"), null, ""),
                        // an empty name in the header leaves the URL's
                        AttachmentWorld.attachment(7312L, "Header empty", SERVER.url("/cd?name="), null, ""),
                        // escapes stay as they are, and lose their percent sign when the name is cleaned
                        AttachmentWorld.attachment(
                                7313L, "Encoded", SERVER.url("/wp-content/uploads/a/my%20photo.png"), null, ""),
                        AttachmentWorld.attachment(
                                7315L, "Double", SERVER.url("/wp-content/uploads/a/double.php.png"), null, "")),
                options(true));

        assertThat(AttachmentWorld.files(site))
                .containsExactly(
                        "2019/03/photo.png",
                        "2020/01/From-Header.png",
                        "2020/01/abdir-header.png",
                        "2020/01/back-header.png",
                        "2020/01/cd.png",
                        "2020/01/double.php_.png",
                        "2020/01/my20photo.png",
                        "2020/01/query.png",
                        "2020/01/typed.png",
                        "2020/01/up-header.png",
                        "2020/01/wrongext.png");
        assertThat(status(id).problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .containsExactly(
                        failed("Typed more", "Sorry, you are not allowed to upload this file type."),
                        failed("Header php", "Sorry, you are not allowed to upload this file type."));
    }

    @Test
    void theEdgeExportAsWordPressImportedIt() throws Exception {
        // URL choices, folders, header and URL names, types and fields, as WordPress's importer was recorded with them
        ImportId id = run(AttachmentWorld.recorded(SERVER, "attachments-edge"), options(true));

        JsonNode wordpress = ItemWorld.wordpress("attachments-edge");
        List<String> expected = new ArrayList<>(AttachmentWorld.wordpressFiles(wordpress));
        // a month that is none: the folder of the date, where WordPress makes the folder as written
        assertThat(expected.remove("2019/13/thirteen.png")).isTrue();
        assertThat(expected.remove("2019/00/zero.png")).isTrue();
        expected.add("2020/01/thirteen.png");
        expected.add("2020/01/zero.png");
        // markup is never stored, where WordPress stores it for this user, who may upload it by hand
        assertThat(expected.remove("2020/01/page.html")).isTrue();
        assertThat(asImporter(() -> media.allowedTypes()))
                .anySatisfy(type -> assertThat(type.getValue()).isEqualTo("text/html"));
        // the file the site had
        expected.add("2019/03/photo.png");
        expected.sort(null);
        assertThat(AttachmentWorld.files(site)).containsExactlyElementsOf(expected);

        // the same attachments have no file, and the one whose markup is not stored
        List<String> failed = new ArrayList<>(AttachmentWorld.wordpressFailed(wordpress));
        assertThat(failed)
                .containsExactly(
                        "Neither",
                        "Slash",
                        "Header php",
                        "Header long",
                        "Typed",
                        "Long url",
                        "Script",
                        "Typed html",
                        "Html as png",
                        "Fake pdf");
        failed.add("Html");
        ImportStatus status = status(id);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .extracting(problem -> problem.item().orElse(""))
                .containsExactlyInAnyOrderElementsOf(failed);
        // the untitled attachment is taken for the first one of its date, as in WordPress
        assertThat(ItemWorld.wordpressLines(wordpress)).contains("Media “” already exists.");
        assertThat(status.problems()).contains(ImportProblem.about("post_exists", "", "Media “” already exists."));

        // the fields of an attachment with its file
        JsonNode theirs = ItemWorld.wordpressPosts(wordpress).get(7502L);
        ItemWorld.Post fields = ItemWorld.posts(dataSource, site).get(7502L);
        assertThat(fields.slug())
                .isEqualTo("given-slug")
                .isEqualTo(theirs.path("post_name").asText());
        assertThat(fields.content())
                .isEqualTo("A <b>description</b>")
                .isEqualTo(theirs.path("post_content").asText());
        assertThat(fields.excerpt())
                .isEqualTo("A caption")
                .isEqualTo(theirs.path("post_excerpt").asText());
        assertThat(fields.status()).isEqualTo(theirs.path("post_status").asText());
        assertThat(fields.pingStatus()).isEqualTo(theirs.path("ping_status").asText());
        // the menu order and the password, which an upload does not take, are set by a save right after it
        assertThat(fields.menuOrder())
                .isEqualTo(5)
                .isEqualTo(theirs.path("menu_order").asInt());
        assertThat(fields.password())
                .isEqualTo("secret")
                .isEqualTo(theirs.path("post_password").asText());
        // that second save dates the change now, where WordPress's one insert keeps the post's date
        assertThat(theirs.path("post_modified").asText()).isEqualTo("2020-01-02 03:04:05");
        assertThat(fields.modifiedAt()).isNotEqualTo("2020-01-02 03:04:05");
        assertThat(ItemWorld.posts(dataSource, site).get(7601L).modifiedAt()).isEqualTo("2020-01-02 03:04:05");
        assertThat(status.problems()).noneMatch(problem -> problem.code().equals("attachment_fields_refused"));
    }

    @Test
    void theNamesExportAsWordPressImportedIt() throws Exception {
        // Content-Disposition and Content-Type shapes, as WordPress's importer was recorded with them
        ImportId id = run(AttachmentWorld.recorded(SERVER, "attachments-names"), options(true));

        JsonNode wordpress = ItemWorld.wordpress("attachments-names");
        List<String> expected = new ArrayList<>(AttachmentWorld.wordpressFiles(wordpress));
        // a URL without a name is named by its hash, and the recorded run's URL had another port
        assertThat(expected.remove("2020/04/c34f6489004660399b5dec7aa7f29ff8.png"))
                .isTrue();
        expected.add("2020/04/" + md5(SERVER.url("/?img=1")) + ".png");
        expected.add("2019/03/photo.png");
        expected.sort(null);
        assertThat(AttachmentWorld.files(site)).containsExactlyElementsOf(expected);

        assertThat(status(id).problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .extracting(problem -> problem.item().orElse(""))
                .containsExactlyInAnyOrderElementsOf(AttachmentWorld.wordpressFailed(wordpress));
    }

    @Test
    void theFieldsExportAsWordPressImportedIt() throws Exception {
        // images that embed a title and a caption, and attachments without a title
        run(AttachmentWorld.recorded(SERVER, "attachments-fields"), options(true));

        JsonNode wordpress = ItemWorld.wordpress("attachments-fields");
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(wordpress);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<Long, AttachmentWorld.Media> rows = AttachmentWorld.media(dataSource, site);
        // the same main files; the recorded WordPress had no image editor, so it made no sizes of them
        List<String> expected = new ArrayList<>(AttachmentWorld.wordpressFiles(wordpress));
        expected.add("2019/03/photo.png");
        expected.sort(null);
        List<String> mainFiles = new ArrayList<>(AttachmentWorld.files(site));
        for (AttachmentWorld.Media row : rows.values()) {
            row.sizes()
                    .forEach(size ->
                            mainFiles.remove("2020/05/" + size.path("file").asText()));
        }
        assertThat(mainFiles).containsExactlyElementsOf(expected);
        // nothing embedded in the file becomes a field of the post: the item's fields are stored, empty too
        for (long same : List.of(8001L, 8004L)) {
            assertThat(stored.get(same)).satisfies(post -> {
                assertThat(post.title())
                        .isEqualTo(theirs.get(same).path("post_title").asText());
                assertThat(post.slug())
                        .isEqualTo(theirs.get(same).path("post_name").asText());
                assertThat(post.content())
                        .isEqualTo(theirs.get(same).path("post_content").asText());
                assertThat(post.excerpt())
                        .isEqualTo(theirs.get(same).path("post_excerpt").asText());
            });
            assertThat(rows.get(same).altText()).isEmpty();
        }
        assertThat(stored.get(8001L).content()).isEmpty();
        assertThat(stored.get(8004L).content()).isEqualTo("Given description");
        for (long untitled : List.of(8002L, 8003L, 8005L)) {
            assertThat(stored.get(untitled).content()).isEmpty();
            assertThat(stored.get(untitled).excerpt()).isEmpty();
        }
        // an attachment without a title, or titled 0, stays so, and is named by its id, as in WordPress: an upload
        // would title it after its file, so the title is set by a save right after it
        for (long untitled : List.of(8002L, 8003L, 8005L)) {
            assertThat(stored.get(untitled).title())
                    .as("the title of %d", untitled)
                    .isEqualTo(theirs.get(untitled).path("post_title").asText());
            assertThat(stored.get(untitled).slug())
                    .as("the slug of %d", untitled)
                    .isEqualTo(theirs.get(untitled).path("post_name").asText());
        }
        assertThat(List.of(stored.get(8002L), stored.get(8003L), stored.get(8005L)))
                .extracting(ItemWorld.Post::title, ItemWorld.Post::slug)
                .containsExactly(Tuple.tuple("", "8002"), Tuple.tuple("", "8003"), Tuple.tuple("0", "0"));
    }

    @Test
    void anAttachmentWithoutItsFileKeepsEveryField() throws Exception {
        run(
                ItemWorld.export(
                        "http://kept.example.test",
                        AttachmentWorld.attachment(
                                7701L,
                                "Kept",
                                SERVER.url("/wp-content/uploads/k/missing.png"),
                                "http://kept.example.test/?attachment_id=7701",
                                "<wp:menu_order>5</wp:menu_order><wp:post_password><![CDATA[secret]]>"
                                        + "</wp:post_password><wp:post_name><![CDATA[kept-slug]]></wp:post_name>"
                                        + ItemWorld.meta("_wp_attachment_image_alt", "kept alt")
                                        + ItemWorld.meta("_wp_attached_file", "2019/03/missing.png")
                                        + ItemWorld.meta("other", "value"))),
                options(true));

        ItemWorld.Post post = ItemWorld.posts(dataSource, site).get(7701L);
        assertThat(post.type()).isEqualTo("attachment");
        assertThat(post.slug()).isEqualTo("kept-slug");
        assertThat(post.menuOrder()).isEqualTo(5);
        assertThat(post.password()).isEqualTo("secret");
        assertThat(post.guid()).isEqualTo("http://kept.example.test/?attachment_id=7701");
        // its alternative text stays a meta row, which is where a post without a media row is read from
        assertThat(post.meta())
                .isEqualTo(TermWorld.json("{\"_wp_attachment_image_alt\":[\"kept alt\"],\"other\":[\"value\"]}"));
        assertThat(AttachmentWorld.media(dataSource, site)).isEmpty();
    }

    @Test
    void theOddUrlsExportAsWordPressImportedIt() throws Exception {
        // URLs that are no plain ASCII URLs: other scripts, blanks, brackets, a bad escape. WordPress's HTTP library
        // percent-encodes them and fetches them; the recorded run stored 18 of the 20.
        long before = SERVER.log().size();
        ImportId id = run(AttachmentWorld.recorded(SERVER, "attachments-urls"), options(true));

        JsonNode wordpress = ItemWorld.wordpress("attachments-urls");
        List<String> expected = new ArrayList<>(AttachmentWorld.wordpressFiles(wordpress));
        // a file the recorded site had
        assertThat(expected.remove("2020/07/pre.png")).isTrue();
        expected.add("2019/03/photo.png");
        expected.sort(null);
        assertThat(AttachmentWorld.files(site)).containsExactlyElementsOf(expected);
        assertThat(AttachmentWorld.wordpressFailed(wordpress)).containsExactly("Blanks around", "Protocol relative");
        ImportStatus status = status(id);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals(FAILED))
                .containsExactly(
                        failed("Blanks around", REFUSED_URL),
                        failed(
                                "Protocol relative",
                                "Remote server returned the following unexpected result: Not Found (404)"));

        // on the wire, each URL is what WordPress's recorded requests were
        List<String> asked =
                new ArrayList<>(SERVER.log().subList((int) before, SERVER.log().size()));
        assertThat(asked)
                .containsExactlyInAnyOrder(
                        "GET /kind/png/%D1%84%D0%BE%D1%82%D0%BE.png",
                        "GET /kind/png/caf%C3%A9.png",
                        "GET /kind/png/%E6%97%A5%E6%9C%AC%E8%AA%9E.png",
                        "GET /kind/png/a%5B1%5D.png",
                        "GET /kind/png/a%7Cb.png",
                        "GET /kind/png/a%7Bb%7D.png",
                        "GET /kind/png/a%5Eb.png",
                        "GET /kind/png/a%22b.png",
                        "GET /kind/png/a%25zz.png",
                        "GET /kind/png/upper-scheme.png",
                        "GET /kind/png/amp.png?a=1&amp;b=2",
                        "GET /old/kind/png/rel.png",
                        "GET /old//" + SERVER.host() + "/kind/png/protorel.png",
                        "GET /kind/png/%D1%84%D0%BE%D1%82%D0%BE2.png",
                        "GET /kind/png/one%20two.png",
                        "GET /kind/png/q2.png?n=%C3%A9",
                        "GET /kind/png/a%60b.png",
                        "GET /kind/png/a%3Cb%3E.png",
                        "GET /kind/png/plain-after.png");

        // the map keeps each URL as the export writes it, which is how content names the file
        Map<String, JsonNode> data = AttachmentWorld.data(dataSource, site);
        assertThat(AttachmentWorld.texts(data.get("8201").path("urls")))
                .containsExactly(
                        SERVER.url("/kind/png/\u0444\u043e\u0442\u043e.png"), SERVER.url("/old/?attachment_id=8201"));
        assertThat(AttachmentWorld.texts(data.get("8216").path("urls")))
                .containsExactly(SERVER.url("/kind/png/one two.png"), SERVER.url("/old/?attachment_id=8216"));
        assertThat(data.get("8216").has("redirect")).isFalse();
    }

    @Test
    void aWorkerThatLostItsJobRemovesNothing() throws Exception {
        // a node freezes inside the batch that stored a file; another node takes the job over, removes that file,
        // fetches and stores it again; then the first node wakes, finds its job gone and rolls its batch back
        CountDownLatch inBatch = new CountDownLatch(1);
        CountDownLatch wake = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean();
        probe.whenAdded(added -> {
            if (added.post().title().equals("Frozen") && first.compareAndSet(false, true)) {
                inBatch.countDown();
                try {
                    wake.await(120, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        String path = "/wp-content/uploads/z/frozen.png";
        long asked = SERVER.requests(path);
        ImportId id = start(
                ItemWorld.export(
                        "http://frozen.example.test",
                        AttachmentWorld.attachmentOn(
                                "2021-06-06 06:06:06", null, "Frozen", SERVER.url(path), null, "")),
                options(true));
        Thread other = null;
        try {
            assertThat(inBatch.await(60, TimeUnit.SECONDS)).isTrue();
            assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2021/06/frozen.png");

            // the first worker's heartbeat grows old; another node's worker takes the job
            Jdbc.update(
                    dataSource,
                    "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                    TestDb.instantText("2000-01-01T00:00:00Z"),
                    id.value());
            other = worker.startAnotherForTest();
            long deadline = System.nanoTime() + WAIT.toNanos();
            while (System.nanoTime() < deadline && SERVER.requests(path) < asked + 2) {
                Thread.sleep(20);
            }
            assertThat(SERVER.requests(path)).isEqualTo(asked + 2);
            // time for the second worker to write the file it fetched
            Thread.sleep(2_000);

            // the first worker wakes: its checkpoint is refused and its batch rolls back
            wake.countDown();
            assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");
            Thread.sleep(1_000);
        } finally {
            wake.countDown();
            worker.stopForTest();
            if (other != null) {
                other.join(30_000);
            }
            worker.startForTest();
        }

        // the new owner's file is there, with its row and its post, once
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2021/06/frozen.png");
        Map<Long, AttachmentWorld.Media> media = AttachmentWorld.media(dataSource, site);
        assertThat(media).hasSize(1);
        assertThat(media.values()).allSatisfy(row -> {
            assertThat(AttachmentWorld.path(site, row.key())).isEqualTo("2021/06/frozen.png");
            assertThat(row.processing()).isEqualTo("done");
        });
        assertThat(ItemWorld.posts(dataSource, site).values())
                .filteredOn(post -> post.title().equals("Frozen"))
                .hasSize(1);
        assertThat(status(id).problems()).isEmpty();
    }

    @Test
    void aFileOfAnotherUploadUnderTheNotedNameIsNotTouched() throws Exception {
        // the job stops with a note; before it comes back, an editor's upload has written a file under the noted
        // name and not committed its row yet: no row names the file, and it is not the import's
        AtomicReference<ImportId> running = new AtomicReference<>();
        AtomicBoolean died = new AtomicBoolean();
        probe.whenAdded(added -> {
            if (added.post().title().equals("Noted") && died.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get().value());
            }
        });
        worker.stopForTest();
        ImportId id = start(
                ItemWorld.export(
                        "http://noted.example.test",
                        AttachmentWorld.attachmentOn(
                                "2021-06-06 06:06:06",
                                4401L,
                                "Noted",
                                SERVER.url("/wp-content/uploads/x/noted.png"),
                                null,
                                "")),
                options(true));
        running.set(id);
        worker.startForTest();
        await(died, id);
        awaitNoPost("Noted");
        assertThat(pendingKey(id)).isEqualTo("sites/" + site.value() + "/2021/06/noted.png");
        byte[] editors = FixtureServer.bigImage();
        AttachmentWorld.place(site, "2021/06/noted.png", editors);

        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");

        // the editor's file is as it was, and the import stored its own beside it
        assertThat(AttachmentWorld.files(site))
                .containsExactly("2019/03/photo.png", "2021/06/noted-1.png", "2021/06/noted.png");
        assertThat(java.nio.file.Files.readAllBytes(AttachmentWorld.folder(site).resolve("2021/06/noted.png")))
                .isEqualTo(editors);
        assertThat(AttachmentWorld.path(
                        site, AttachmentWorld.media(dataSource, site).get(4401L).key()))
                .isEqualTo("2021/06/noted-1.png");
    }

    @Test
    void aBatchThatFailsRemovesItsFile() throws Exception {
        // an observer of the application fails the batch once, after the file was written: the worker, which still
        // has the job, removes the file, and the item is done again under the same name
        AtomicBoolean failed = new AtomicBoolean();
        List<Object> seen = new ArrayList<>();
        probe.whenAdded(added -> {
            if (added.post().title().equals("Again") && failed.compareAndSet(false, true)) {
                seen.add(AttachmentWorld.files(site));
                throw new IllegalStateException("an observer failed");
            }
        });
        ImportId id = run(
                ItemWorld.export(
                        "http://again.example.test",
                        AttachmentWorld.attachment(
                                4501L, "Again", SERVER.url("/wp-content/uploads/x/again.png"), null, ""),
                        ItemWorld.item(4502L, "After", "")),
                options(true));

        assertThat(seen).containsExactly(List.of("2019/03/photo.png", "2020/01/again.png"));
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", "2020/01/again.png");
        assertThat(AttachmentWorld.path(
                        site, AttachmentWorld.media(dataSource, site).get(4501L).key()))
                .isEqualTo("2020/01/again.png");
        ImportStatus status = status(id);
        assertThat(status.counts()).containsEntry("attachments_created", 1L).containsEntry("posts_created", 1L);
        assertThat(status.counts()).doesNotContainKey("posts_failed");
        assertThat(status.problems()).isEmpty();
    }

    @Test
    void anAttachmentRefusedAfterItsFileWasWrittenIsDoneAgainWithoutIt() throws Exception {
        // the ping status is longer than a post may have: the upload has written the file when the posts module
        // refuses the post. The item is done again without its file, and refused again, with the reason.
        ImportId id = run(
                ItemWorld.export(
                        "http://refused-post.example.test",
                        AttachmentWorld.attachment(
                                        4601L, "Refused", SERVER.url("/wp-content/uploads/x/refused.png"), null, "")
                                .replace(
                                        "<wp:ping_status><![CDATA[closed]]></wp:ping_status>",
                                        "<wp:ping_status><![CDATA[" + "s".repeat(25) + "]]></wp:ping_status>"),
                        ItemWorld.item(4602L, "After", "")),
                options(true));

        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png");
        assertThat(AttachmentWorld.media(dataSource, site)).isEmpty();
        assertThat(ItemWorld.posts(dataSource, site)).doesNotContainKey(4601L).containsKey(4602L);
        ImportStatus status = status(id);
        assertThat(status.problems())
                .filteredOn(problem ->
                        problem.code().startsWith("post_") || problem.code().startsWith("attachment_"))
                .containsExactly(ImportProblem.about(
                        "post_failed",
                        "Refused",
                        "Failed to import Media “Refused”: Could not insert post into the database."));
        assertThat(status.counts()).containsEntry("posts_failed", 1L).containsEntry("posts_created", 1L);
        // one download, two stores of its file: the batch, then the item alone; the third time it goes without
        assertThat(SERVER.requests("/wp-content/uploads/x/refused.png")).isEqualTo(1);
    }

    @Test
    void downloadsRunAsManyAtOnceAsConfigured() throws Exception {
        List<String> items = new ArrayList<>();
        for (long i = 1; i <= 12; i++) {
            items.add(AttachmentWorld.attachment(
                    4700 + i, "Held " + i, SERVER.url("/hold/held-" + i + ".png"), null, ""));
        }
        SERVER.mostHeld();

        ImportId id = run(ItemWorld.export("http://held.example.test", items.toArray(String[]::new)), options(true));

        // four at once, the number of downloads the configuration allows unless set: never more, and not one by one
        assertThat(SERVER.mostHeld()).isEqualTo(4);
        assertThat(status(id).counts()).containsEntry("attachments_created", 12L);
    }

    @Test
    void aZeroDateGoesToTodaysFolder() throws Exception {
        // an attachment dated zero, without an attached-file path: the post is dated now, and so is its folder;
        // WordPress writes the folder 0000/00
        run(
                ItemWorld.export(
                        "http://zero.example.test",
                        AttachmentWorld.attachmentOn(
                                "0000-00-00 00:00:00",
                                4801L,
                                "Zero",
                                SERVER.url("/wp-content/uploads/x/zero-date.png"),
                                null,
                                "")),
                options(true));

        java.time.YearMonth now = java.time.YearMonth.now(java.time.ZoneOffset.UTC);
        String folder = "%04d/%02d/".formatted(now.getYear(), now.getMonthValue());
        assertThat(AttachmentWorld.files(site)).containsExactly("2019/03/photo.png", folder + "zero-date.png");
    }

    private static String md5(String text) throws java.security.NoSuchAlgorithmException {
        return java.util.HexFormat.of()
                .formatHex(java.security.MessageDigest.getInstance("MD5")
                        .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private static ImportProblem failed(String title, String reason) {
        return ImportProblem.about(FAILED, title, "Failed to import Media “" + title + "”: " + reason);
    }

    /** What the job notes before a file is written: {@code <size>:<sha256>:<key>}, or null. */
    private String note(ImportId id) {
        return Jdbc.strings(dataSource, "select pending_storage_key from qw_import_job where id = ?", id.value())
                .get(0);
    }

    /** The storage key of the job's note, or null without one. */
    private String pendingKey(ImportId id) {
        String note = note(id);
        return note == null ? null : note.substring(note.indexOf(':', note.indexOf(':') + 1) + 1);
    }

    private static String sha256(byte[] bytes) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Waits until the probe saw the post it waits for. */
    private void await(AtomicBoolean flag, ImportId id) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && !flag.get()) {
            Thread.sleep(20);
        }
        assertThat(flag)
                .as("the probe of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isTrue();
    }

    /** Waits until no post has the title: the transaction that was writing it has rolled back. */
    private void awaitNoPost(String title) throws InterruptedException {
        Thread.sleep(1_000);
        assertThat(ItemWorld.posts(dataSource, site).values())
                .filteredOn(post -> post.title().equals(title))
                .isEmpty();
    }

    private void awaitPost(String title) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline
                && ItemWorld.posts(dataSource, site).values().stream()
                        .noneMatch(post -> post.title().equals(title))) {
            Thread.sleep(20);
        }
    }

    /** Options: every author mapped automatically, URLs not rewritten, ids kept. */
    private static ImportOptions options(boolean fetch) {
        return new ImportOptions(fetch, false, true, Map.of(), Optional.empty(), Optional.empty());
    }

    private <T> T asImporter(java.util.concurrent.Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.user(importer), work);
    }

    private ImportId start(ImportSource export, ImportOptions options) throws Exception {
        return asImporter(() -> imports.start(site, export, options));
    }

    private ImportId run(ImportSource export, ImportOptions options) throws Exception {
        ImportId id = start(export, options);
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT))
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
