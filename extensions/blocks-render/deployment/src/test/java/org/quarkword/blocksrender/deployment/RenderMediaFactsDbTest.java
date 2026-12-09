package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.RenderMedia.GalleryQuery;
import org.quarkword.blocksrender.RenderMedia.ImageSource;
import org.quarkword.blocksrender.RenderMedia.MediaTrack;
import org.quarkword.blocksrender.RenderMedia.Named;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The attachment facts, image sources and playlist tracks the renderer reads from stored uploads, on both databases:
 * an image's dimensions, alternative text and file, an audio file's track with its own featured image, and the
 * attachments of another type left out.
 */
class RenderMediaFactsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(RenderMediaFactsDbTest.class);

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    FeaturedImages featured;

    @Inject
    SystemIdentity system;

    @Inject
    RenderMedia renderMedia;

    @Test
    void storedAttachmentsGiveTheirFactsAndTracks() throws Exception {
        PostSnapshot parent = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Playlist parent")
                .content("x")
                .build()));
        MediaSnapshot cover = system.call(() -> media.upload(Upload.builder("cover.jpg", jpeg(640, 480))
                .declaredType("image/jpeg")
                .altText("Cover alt")
                .generateSubSizes(false)
                .build()));
        MediaSnapshot song = system.call(() -> media.upload(Upload.builder("song.mp3", mp3())
                .declaredType("audio/mpeg")
                .parent(parent.id())
                .title("Song <b>1</b>")
                .caption("cap")
                .description("desc")
                .build()));
        MediaSnapshot untitled = system.call(() -> media.upload(Upload.builder("plain.mp3", mp3())
                .declaredType("audio/mpeg")
                .parent(parent.id())
                .title(" ")
                .build()));
        // an image child is no track
        system.call(() -> media.upload(Upload.builder("child.jpg", jpeg(64, 64))
                .declaredType("image/jpeg")
                .parent(parent.id())
                .generateSubSizes(false)
                .build()));
        assertThat(system.call(
                        () -> featured.set(song.post().id(), cover.post().id().value())))
                .isTrue();
        long coverId = cover.post().id().value();

        AttachmentView image = inRequest(() -> renderMedia.attachment(coverId).orElseThrow());
        assertThat(image.width()).hasValue(640);
        assertThat(image.height()).hasValue(480);
        assertThat(image.alt()).isEqualTo("Cover alt");
        assertThat(image.mimeType()).isEqualTo("image/jpeg");
        assertThat(image.fileUrl()).hasValue(cover.url());
        assertThat(inRequest(() -> renderMedia.imageSrc(coverId, new Named("large"))))
                .hasValue(new ImageSource(cover.url(), 640, 480));
        assertThat(inRequest(() -> renderMedia.imageSrc(song.post().id().value(), new Named("full"))))
                .isEmpty();
        AttachmentView audio =
                inRequest(() -> renderMedia.attachment(song.post().id().value()).orElseThrow());
        assertThat(audio.width()).isEmpty();
        assertThat(audio.mimeType()).isEqualTo("audio/mpeg");

        GalleryQuery children = new GalleryQuery(
                Optional.empty(),
                parent.id().value(),
                List.of(),
                List.of(new PostOrder(OrderKey.MENU_ORDER, true), new PostOrder(OrderKey.ID, true)),
                false,
                false);
        List<MediaTrack> tracks = inRequest(() -> renderMedia.mediaTracks(children, "audio"));
        assertThat(tracks)
                .extracting(MediaTrack::id)
                .containsExactly(song.post().id().value(), untitled.post().id().value());
        MediaTrack first = tracks.get(0);
        assertThat(first.title()).isEqualTo("Song <b>1</b>");
        assertThat(first.caption()).isEqualTo("cap");
        assertThat(first.description()).isEqualTo("desc");
        assertThat(first.fileUrl()).isEqualTo(song.url());
        assertThat(first.mimeType()).isEqualTo("audio/mpeg");
        assertThat(first.image()).hasValue(new ImageSource(cover.url(), 640, 480));
        assertThat(first.thumb())
                .isEqualTo(inRequest(() -> renderMedia.imageSrc(coverId, new Named("thumbnail"))))
                .isPresent();
        assertThat(first.link()).isEqualTo("<a href='" + song.url() + "'>Song <b>1</b></a>");
        // only the display keys of WordPress's id3 list, in its order, none of them empty
        List<String> keys = new ArrayList<>();
        first.meta().fieldNames().forEachRemaining(keys::add);
        assertThat(keys).isSubsetOf("artist", "album", "genre", "year", "length_formatted");
        assertThat(List.of("artist", "album", "genre", "year", "length_formatted").stream()
                        .filter(keys::contains)
                        .toList())
                .isEqualTo(keys);
        MediaTrack second = tracks.get(1);
        assertThat(second.image()).isEmpty();
        String name = untitled.attachedFile().substring(untitled.attachedFile().lastIndexOf('/') + 1);
        assertThat(second.link())
                .isEqualTo("<a href='" + untitled.url() + "'>" + name.substring(0, name.lastIndexOf('.')) + "</a>");
        assertThat(inRequest(() -> renderMedia.mediaTracks(children, "video"))).isEmpty();
    }

    private static Path jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "facts", ".jpg");
        ImageIO.write(image, "jpg", file.toFile());
        return file;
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
        Path file = Files.createTempFile(Path.of("target"), "facts", ".mp3");
        Files.write(file, data);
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
