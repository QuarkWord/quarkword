package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.PostThumbnails;
import org.quarkword.blocksrender.runtime.ContentPass;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The post thumbnails the core renderers read, over posts and uploads stored on the database: WordPress 7.1.3's
 * {@code get_the_post_thumbnail} markup for the same rows outside the loop, in the loop of the main query and inside
 * {@code the_content}, and nothing for a post without a usable thumbnail or one the visitor may not read. The uploads
 * have no generated sizes, so no srcset is written.
 */
class PostThumbnailsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(PostThumbnailsDbTest.class, Jdbc.class);

    @Inject
    PostThumbnails thumbnails;

    @Inject
    BlockRenders renders;

    @Inject
    Posts posts;

    @Inject
    Media media;

    @Inject
    FeaturedImages featured;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void htmlOutsideTheLoopIsLazy() throws Exception {
        MediaSnapshot image = upload("cover.jpg", 1200, 800, "Alt 7");
        PostSnapshot page = withThumbnail("page", "publish", image);
        Map<String, String> attr = new LinkedHashMap<>();
        attr.put("class", "wp-block-cover__image-background");
        attr.put("data-object-fit", "cover");

        assertThat(inRequest(() -> thumbnails.html(page.id(), "post-thumbnail", attr)))
                .isEqualTo("<img width=\"1200\" height=\"800\" src=\"" + image.url()
                        + "\" class=\"wp-block-cover__image-background wp-post-image\" alt=\"Alt 7\""
                        + " data-object-fit=\"cover\" decoding=\"async\" loading=\"lazy\" />");
        // without a class: the size's classes, then wp-post-image; an empty class is replaced as well
        assertThat(inRequest(() -> thumbnails.html(page.id(), "post-thumbnail", Map.of())))
                .isEqualTo("<img width=\"1200\" height=\"800\" src=\"" + image.url()
                        + "\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"Alt 7\""
                        + " decoding=\"async\" loading=\"lazy\" />");
        assertThat(inRequest(() -> thumbnails.html(page.id(), "post-thumbnail", Map.of("class", ""))))
                .contains(" class=\" wp-post-image\" ");
        assertThat(inRequest(() -> thumbnails.thumbnailId(page.id())))
                .isEqualTo(image.post().id().value());
        assertThat(inRequest(() -> thumbnails.url(page.id(), "post-thumbnail"))).hasValue(image.url());
        assertThat(inRequest(() -> thumbnails.alt(page.id()))).isEqualTo("Alt 7");
    }

    @Test
    void htmlInTheLoopTakesPartInTheRequestsCount() throws Exception {
        MediaSnapshot large = upload("large.jpg", 1200, 800, "Alt 7");
        MediaSnapshot small = upload("small.jpg", 150, 150, "");
        PostSnapshot first = withThumbnail("post", "publish", small);
        PostSnapshot second = withThumbnail("post", "publish", large);
        Map<String, String> attr = new LinkedHashMap<>();
        attr.put("class", "c");
        attr.put("data-x", "y");

        // WordPress 7.1.3 in the loop of the main query: the small image counts without the priority, the first
        // large one gets it, the third is still in the viewport and the fourth is lazy
        List<String> html = inRequest(() -> List.of(
                renders.withLoopPost(first.renderPost(), () -> thumbnails.html(first.id(), "post-thumbnail", Map.of())),
                renders.withLoopPost(second.renderPost(), () -> thumbnails.html(second.id(), "post-thumbnail", attr)),
                renders.withLoopPost(
                        second.renderPost(), () -> thumbnails.html(second.id(), "post-thumbnail", Map.of())),
                renders.withLoopPost(
                        second.renderPost(), () -> thumbnails.html(second.id(), "post-thumbnail", Map.of()))));
        String plain = " class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\"";
        assertThat(html)
                .containsExactly(
                        "<img width=\"150\" height=\"150\" src=\"" + small.url() + "\"" + plain
                                + " alt=\"\" decoding=\"async\" />",
                        "<img width=\"1200\" height=\"800\" src=\"" + large.url()
                                + "\" class=\"c wp-post-image\" alt=\"Alt 7\" data-x=\"y\" decoding=\"async\""
                                + " fetchpriority=\"high\" />",
                        "<img width=\"1200\" height=\"800\" src=\"" + large.url() + "\"" + plain
                                + " alt=\"Alt 7\" decoding=\"async\" />",
                        "<img width=\"1200\" height=\"800\" src=\"" + large.url() + "\"" + plain
                                + " alt=\"Alt 7\" decoding=\"async\" loading=\"lazy\" />");
    }

    @Test
    void htmlInsideTheContentLeavesTheLoadingAttributesToItsContentTags() throws Exception {
        MediaSnapshot image = upload("inside.jpg", 1200, 800, "Alt 7");
        PostSnapshot post = withThumbnail("post", "publish", image);
        // WordPress 7.1.3 gives no loading attributes while the_content runs; its content tags add them later
        assertThat(inRequest(
                        () -> ContentPass.inTheContent(() -> thumbnails.html(post.id(), "post-thumbnail", Map.of()))))
                .isEqualTo("<img width=\"1200\" height=\"800\" src=\"" + image.url()
                        + "\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"Alt 7\" />");
    }

    @Test
    void noThumbnailGivesNothing() throws Exception {
        PostSnapshot post = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("No thumbnail")
                .build()));
        assertThat(inRequest(() -> thumbnails.html(post.id(), "post-thumbnail", Map.of())))
                .isEmpty();
        assertThat(inRequest(() -> thumbnails.url(post.id(), "full"))).isEmpty();
        assertThat(inRequest(() -> thumbnails.alt(post.id()))).isEmpty();
        assertThat(inRequest(() -> thumbnails.thumbnailId(post.id()))).isZero();
    }

    @Test
    void deletedThumbnailIsForgotten() throws Exception {
        MediaSnapshot image = upload("gone.jpg", 640, 480, "Gone");
        PostSnapshot post = withThumbnail("post", "publish", image);
        system.call(() -> media.delete(image.post().id()));
        assertThat(inRequest(() -> thumbnails.thumbnailId(post.id()))).isZero();
        assertThat(inRequest(() -> thumbnails.html(post.id(), "post-thumbnail", Map.of())))
                .isEmpty();
        assertThat(inRequest(() -> thumbnails.url(post.id(), "full"))).isEmpty();
        assertThat(inRequest(() -> thumbnails.alt(post.id()))).isEmpty();
    }

    @Test
    void danglingThumbnailIdGivesNothing() throws Exception {
        // WordPress 7.1.3: a _thumbnail_id naming no post gives "" and no URL, the id itself is still read
        PostSnapshot post = plainPost();
        long missing = 2_000_000_000L;
        storeThumbnailId(post, missing);
        assertThat(inRequest(() -> thumbnails.thumbnailId(post.id()))).isEqualTo(missing);
        assertThat(inRequest(() -> thumbnails.html(post.id(), "post-thumbnail", Map.of())))
                .isEmpty();
        assertThat(inRequest(() -> thumbnails.url(post.id(), "full"))).isEmpty();
        assertThat(inRequest(() -> thumbnails.alt(post.id()))).isEmpty();
    }

    @Test
    void thumbnailThatIsNoImageGivesNothing() throws Exception {
        // WordPress 7.1.3: a _thumbnail_id naming an audio file gives "" and no URL
        Path file = mp3();
        MediaSnapshot song;
        try {
            song = system.call(() -> media.upload(Upload.builder("song.mp3", file)
                    .declaredType("audio/mpeg")
                    .altText("Song alt")
                    .build()));
        } finally {
            Files.deleteIfExists(file);
        }
        PostSnapshot post = plainPost();
        storeThumbnailId(post, song.post().id().value());
        assertThat(inRequest(() -> thumbnails.thumbnailId(post.id())))
                .isEqualTo(song.post().id().value());
        assertThat(inRequest(() -> thumbnails.html(post.id(), "post-thumbnail", Map.of())))
                .isEmpty();
        assertThat(inRequest(() -> thumbnails.url(post.id(), "full"))).isEmpty();
    }

    @Test
    void numericCallerDimensionsReplaceTheWrittenOnes() throws Exception {
        MediaSnapshot image = upload("sized.jpg", 1200, 800, "Alt 7");
        PostSnapshot page = withThumbnail("page", "publish", image);
        Map<String, String> attr = new LinkedHashMap<>();
        attr.put("width", "10");
        attr.put("height", "20");
        attr.put("class", "c");
        // WordPress 7.1.3: numeric values are written (absint) and never as attributes, others are dropped
        assertThat(inRequest(() -> thumbnails.html(page.id(), "post-thumbnail", attr)))
                .isEqualTo("<img width=\"10\" height=\"20\" src=\"" + image.url()
                        + "\" class=\"c wp-post-image\" alt=\"Alt 7\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(inRequest(
                        () -> thumbnails.html(page.id(), "post-thumbnail", Map.of("width", "x", "height", "-30.7"))))
                .isEqualTo("<img width=\"1200\" height=\"30\" src=\"" + image.url()
                        + "\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"Alt 7\""
                        + " decoding=\"async\" loading=\"lazy\" />");
        // in the loop the given dimensions decide the priority: 100x100 is too small, the next image takes it
        String plain = " class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"Alt 7\"";
        assertThat(inRequest(() -> List.of(
                        renders.withLoopPost(
                                page.renderPost(),
                                () -> thumbnails.html(
                                        page.id(), "post-thumbnail", Map.of("width", "100", "height", "100"))),
                        renders.withLoopPost(
                                page.renderPost(), () -> thumbnails.html(page.id(), "post-thumbnail", Map.of())))))
                .containsExactly(
                        "<img width=\"100\" height=\"100\" src=\"" + image.url() + "\"" + plain
                                + " decoding=\"async\" />",
                        "<img width=\"1200\" height=\"800\" src=\"" + image.url() + "\"" + plain
                                + " decoding=\"async\" fetchpriority=\"high\" />");
    }

    @Test
    void thumbnailOfAnUnreadablePostIsNotRead() throws Exception {
        MediaSnapshot image = upload("draft.jpg", 640, 480, "Draft");
        PostSnapshot draft = withThumbnail("post", "draft", image);
        assertThat(inRequest(() -> thumbnails.thumbnailId(draft.id()))).isZero();
        assertThat(inRequest(() -> thumbnails.html(draft.id(), "post-thumbnail", Map.of())))
                .isEmpty();
        assertThat(inRequest(() -> thumbnails.url(draft.id(), "full"))).isEmpty();
        assertThat(inRequest(() -> thumbnails.alt(draft.id()))).isEmpty();
        // the system identity reads it
        assertThat(inRequest(() -> system.call(() -> thumbnails.thumbnailId(draft.id()))))
                .isEqualTo(image.post().id().value());
    }

    private PostSnapshot plainPost() throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Raw thumbnail id")
                .build()));
    }

    /** Stores {@code _thumbnail_id} as given, past the featured-image checks, as an imported or edited row may hold it. */
    private void storeThumbnailId(PostSnapshot post, long id) {
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set meta = " + json + " where id = ?",
                        "{\"_thumbnail_id\":[" + id + "]}",
                        post.id().value()))
                .isEqualTo(1);
    }

    /** A short MPEG-1 Layer III stream: an ID3v2 header and silent 128 kbit/s, 44.1 kHz frames. */
    private static Path mp3() throws IOException {
        byte[] id3 = {'I', 'D', '3', 3, 0, 0, 0, 0, 0, 0};
        byte[] frame = new byte[417];
        frame[0] = (byte) 0xFF;
        frame[1] = (byte) 0xFB;
        frame[2] = (byte) 0x90;
        frame[3] = (byte) 0x00;
        byte[] data = new byte[id3.length + frame.length * 20];
        System.arraycopy(id3, 0, data, 0, id3.length);
        for (int i = 0; i < 20; i++) {
            System.arraycopy(frame, 0, data, id3.length + i * frame.length, frame.length);
        }
        Path file = Files.createTempFile(Path.of("target"), "thumbnail", ".mp3");
        Files.write(file, data);
        return file;
    }

    private PostSnapshot withThumbnail(String type, String status, MediaSnapshot image) throws Exception {
        PostSnapshot post = system.call(() -> posts.create(PostChanges.builder()
                .type(type)
                .status(status)
                .title("With thumbnail")
                .build()));
        assertThat(system.call(() -> featured.set(post.id(), image.post().id().value())))
                .isTrue();
        return post;
    }

    private MediaSnapshot upload(String name, int width, int height, String alt) throws Exception {
        Path file = jpeg(width, height);
        try {
            return system.call(() -> media.upload(Upload.builder(name, file)
                    .declaredType("image/jpeg")
                    .altText(alt)
                    .generateSubSizes(false)
                    .build()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static Path jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "thumbnail", ".jpg");
        ImageIO.write(image, "jpg", file.toFile());
        return file;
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
