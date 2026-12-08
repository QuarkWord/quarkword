package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.GalleryAttachment;
import org.quarkword.blocksrender.RenderMedia.GalleryQuery;
import org.quarkword.media.Media;
import org.quarkword.media.Upload;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The renderer's attachment reads on the media module: a list of ids is read as WordPress primes its post cache (two
 * statements, in the order given, missing ids left out), and a post's attached images as the gallery block's attached
 * media lists them (image children, newest first or by title, at most 100), on both databases.
 */
class RenderMediaBatchDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(RenderMediaBatchDbTest.class);

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    RenderMedia renderMedia;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @Test
    void attachmentsAreReadTogetherAndTheGalleryShowsAtMostAHundredChildren() throws Exception {
        PostSnapshot parent = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Gallery parent")
                .content("x")
                .build()));
        // 102 images an hour apart, titled backwards ("Img 102" first), and a document, which no gallery shows
        List<Long> children = new ArrayList<>();
        for (int i = 1; i <= 102; i++) {
            int n = i;
            children.add(system.call(() -> media.upload(Upload.builder("g" + n + ".jpg", jpeg())
                            .declaredType("image/jpeg")
                            .parent(parent.id())
                            .title("Img %03d".formatted(103 - n))
                            .dateGmt(Instant.parse("2025-01-01T00:00:00Z").plusSeconds(3600L * n))
                            .generateSubSizes(false)
                            .build()))
                    .post()
                    .id()
                    .value());
        }
        system.call(() -> media.store(Upload.builder("doc.pdf", pdf())
                .declaredType("application/pdf")
                .parent(parent.id())
                .build()));

        // the batch read: [b, missing, a] gives b and a, in two statements; fifty ids take two as well
        long a = children.get(0);
        long b = children.get(1);
        Statistics statistics = statistics();
        inRequest(() -> renderMedia.attachments(List.of(a)));
        long one = statistics.getPrepareStatementCount();
        statistics.clear();
        List<Long> read = inRequest(() -> List.copyOf(
                renderMedia.attachments(List.of(b, Long.MAX_VALUE, a)).keySet()));
        // one read of the posts and one of their media rows; the rest is the request's own (its site and options)
        assertThat(rowReads(statistics)).isEqualTo(2);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(one);
        assertThat(read).containsExactly(b, a);
        List<Long> fifty = children.subList(10, 60).reversed();
        statistics.clear();
        List<Long> readFifty =
                inRequest(() -> List.copyOf(renderMedia.attachments(fifty).keySet()));
        assertThat(rowReads(statistics)).isEqualTo(2);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(one);
        assertThat(readFifty).containsExactlyElementsOf(fifty);

        // the gallery block's attached media: newest first, at most 100 (WordPress drops the two oldest)
        statistics.clear();
        List<Long> newest = gallery(parent, new PostOrder(OrderKey.DATE, false));
        long galleryReads = rowReads(statistics);
        assertThat(newest).hasSize(100);
        assertThat(newest.get(0)).isEqualTo(children.get(101));
        assertThat(newest.get(99)).isEqualTo(children.get(2));
        assertThat(newest).isEqualTo(children.subList(2, 102).reversed());
        // the children and their media rows, and at most a count: WordPress's ids query and its two priming queries
        assertThat(galleryReads).isLessThanOrEqualTo(3);

        // by title ascending: "Img 001" (the newest) first, "Img 100" last
        List<Long> byTitle = gallery(parent, new PostOrder(OrderKey.TITLE, true));
        assertThat(byTitle).hasSize(100);
        assertThat(byTitle.get(0)).isEqualTo(children.get(101));
        assertThat(byTitle.get(99)).isEqualTo(children.get(2));

        // without a limit every child is shown, as the gallery shortcode lists them
        assertThat(inRequest(() -> renderMedia.galleryAttachments(new GalleryQuery(
                        Optional.empty(),
                        parent.id().value(),
                        List.of(),
                        List.of(new PostOrder(OrderKey.DATE, false)),
                        false,
                        false))))
                .hasSize(102);
        // a limit applies after the excluded ids are left out
        assertThat(inRequest(() -> renderMedia
                        .galleryAttachments(new GalleryQuery(
                                Optional.empty(),
                                parent.id().value(),
                                List.of(children.get(101)),
                                List.of(new PostOrder(OrderKey.DATE, false)),
                                false,
                                false,
                                OptionalInt.of(100)))
                        .stream()
                        .map(GalleryAttachment::id)
                        .toList()))
                .isEqualTo(children.subList(1, 101).reversed());
    }

    private List<Long> gallery(PostSnapshot parent, PostOrder order) throws Exception {
        return inRequest(() -> renderMedia
                .galleryAttachments(new GalleryQuery(
                        Optional.empty(),
                        parent.id().value(),
                        List.of(),
                        List.of(order),
                        false,
                        false,
                        OptionalInt.of(100)))
                .stream()
                .map(GalleryAttachment::id)
                .toList());
    }

    /** The executions of reads of post rows and media rows. */
    private static long rowReads(Statistics statistics) {
        long count = 0;
        for (String query : statistics.getQueries()) {
            if (query.contains("PostEntity") || query.contains("MediaEntity")) {
                count += statistics.getQueryStatistics(query).getExecutionCount();
            }
        }
        return count;
    }

    /** The persistence unit's statistics, switched on and cleared. */
    private Statistics statistics() {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        return statistics;
    }

    private static Path jpeg() throws IOException {
        BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "batch", ".jpg");
        ImageIO.write(image, "jpg", file.toFile());
        return file;
    }

    private static Path pdf() throws IOException {
        return Files.write(
                Files.createTempFile(Path.of("target"), "batch", ".pdf"),
                "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n"
                        .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.call());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
