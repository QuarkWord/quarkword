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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.runtime.ContentTags;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSize;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Processing;
import org.quarkword.media.Upload;
import org.quarkword.security.SystemIdentity;

/**
 * {@code wp_filter_content_tags} over attachments stored through the media module with the file-system storage
 * (CC-G161, CC-G165 on a real upload): the image's sizes as the module generated them, in their stored order, their
 * URLs under the storage's uploads folder; on both databases.
 */
class ContentTagsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(ContentTagsDbTest.class);

    @Inject
    Media media;

    @Inject
    SystemIdentity system;

    @Inject
    RenderMedia renderMedia;

    @Inject
    ContentTags tags;

    record InTheLoop() implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }

        @Override
        public boolean mainLoop() {
            return true;
        }
    }

    @Test
    void storedAttachmentsGetTheirSrcsetSizesAndDimensions() throws Exception {
        assertThat(inRequest(() -> renderMedia.present())).isTrue();
        MediaSnapshot photo = system.call(() -> media.upload(Upload.builder("photo.jpg", jpeg(2560, 1707))
                .declaredType("image/jpeg")
                .build()));
        assertThat(photo.processing()).isEqualTo(Processing.DONE);
        long id = photo.post().id().value();
        String medium = photo.url("medium");
        String large = photo.url("large");
        assertThat(medium).endsWith("/photo-300x200.jpg");
        assertThat(large).endsWith("/photo-1024x683.jpg");

        // CC-G161: the medium size with its dimensions, in the loop
        String g161 =
                "<img src=\"" + medium + "\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-" + id + "\" />";
        assertThat(inRequest(() -> tags.filter(g161, "the_content", new InTheLoop())))
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" src=\"" + medium
                        + "\" alt=\"\" width=\"300\" height=\"200\" class=\"wp-image-" + id + "\" srcset=\""
                        + srcset(photo, "medium") + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");

        // CC-G165: the large size without dimensions: they come from the file name
        String g165 = "<img src=\"" + large + "\" alt=\"\" class=\"wp-image-" + id + "\" />";
        assertThat(inRequest(() -> tags.filter(g165, "the_content", new InTheLoop())))
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" width=\"1024\" height=\"683\" src=\"" + large
                        + "\" alt=\"\" class=\"wp-image-" + id + "\" srcset=\"" + srcset(photo, "large")
                        + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");

        // the attachment image of the same upload, outside the loop
        assertThat(inRequest(() -> renderMedia.attachmentImage(id, new RenderMedia.Named("medium"), Map.of(), lazy())))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + medium
                        + "\" class=\"attachment-medium size-medium\" alt=\"\" decoding=\"async\" loading=\"lazy\""
                        + " srcset=\"" + srcset(photo, "medium")
                        + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(inRequest(() -> renderMedia.attachment(id))).isPresent();
        assertThat(inRequest(() -> renderMedia.attachment(id + 1000))).isEmpty();
    }

    /**
     * WordPress's srcset of a 2560x1707 upload shown at {@code shown}: the shown size first, then every other stored
     * size of the same aspect ratio up to 2048 pixels wide, in stored order (the thumbnail is a square crop and the
     * 2560-pixel main file is over the limit).
     */
    private static String srcset(MediaSnapshot photo, String shown) {
        List<String> entries = new ArrayList<>();
        entries.add(photo.url(shown) + " " + photo.sizes().get(shown).width() + "w");
        for (Map.Entry<String, MediaSize> size : photo.sizes().entrySet()) {
            String name = size.getKey();
            if (!name.equals(shown)
                    && !name.equals("thumbnail")
                    && size.getValue().width() <= 2048) {
                entries.add(photo.url(name) + " " + size.getValue().width() + "w");
            }
        }
        return String.join(", ", entries);
    }

    /** The loading attributes WordPress computes for an image outside the loop, in its order. */
    private static Map<String, String> lazy() {
        Map<String, String> loading = new LinkedHashMap<>();
        loading.put("decoding", "async");
        loading.put("loading", "lazy");
        return loading;
    }

    private static Path jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "content-tags", ".jpg");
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
