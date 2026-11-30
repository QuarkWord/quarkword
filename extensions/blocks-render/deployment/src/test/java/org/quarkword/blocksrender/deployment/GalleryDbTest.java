package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The gallery shortcode over attachments stored through the media module (CC-G28, CC-G37, CC-G42 on real uploads):
 * the children of the rendered post in menu order and id order, an {@code ids} list in its order, and a
 * password-protected parent that gives nothing; old markup (the theme declares no HTML5 galleries); on both
 * databases. The images are the media module's {@code wp_get_attachment_image} without loading attributes, as inside
 * {@code the_content}; the frame around them is WordPress's, pinned.
 */
class GalleryDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(GalleryDbTest.class)
            .overrideConfigKey("quarkword.blocks-render.theme.html5", "comment-form");

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    RenderMedia renderMedia;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    /** The rendered post, outside the main loop (as REST renders it). */
    record Rendering(Optional<RenderPost> post) implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    @Test
    void storedAttachmentsMakeTheGallery() throws Exception {
        PostSnapshot parent = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Gallery three")
                .content("[gallery]")
                .build()));
        MediaSnapshot g1 = upload("g1.jpg", 640, 480, parent, "G one", "First \"cap\" -- ok");
        MediaSnapshot g2 = upload("g2.jpg", 480, 640, parent, "G two", "");
        MediaSnapshot g3 = upload("g3.jpg", 500, 500, parent, "G three", "Third");
        PostSnapshot locked = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Locked")
                .password("pw")
                .content("x")
                .build()));
        MediaSnapshot g4 = upload("g4.jpg", 640, 480, locked, "G four", "");
        Rendering rendering = new Rendering(Optional.of(parent.renderPost()));

        // CC-G28: every child, the style block, one row of three
        String all = inRequest(() -> render("[gallery]", rendering));
        assertThat(all)
                .isEqualTo(STYLE.replace("N", "1").replace("W", "33") + "<div id='gallery-1' class='gallery galleryid-"
                        + parent.id().value() + " gallery-columns-3 gallery-size-thumbnail'>"
                        + item(1, g1, "landscape", "First &#8220;cap&#8221; &#8212; ok")
                        + item(1, g2, "portrait", null)
                        + item(1, g3, "landscape", "Third") + "<br style=\"clear: both\" />\n\t\t</div>\n");

        // CC-G37: an ids list in its own order; the last row is not full
        String listed = inRequest(() -> render(
                "[gallery ids=\"" + g3.post().id().value() + ","
                        + g1.post().id().value() + "\"]",
                rendering));
        assertThat(listed)
                .isEqualTo(STYLE.replace("N", "1").replace("W", "33") + "<div id='gallery-1' class='gallery galleryid-"
                        + parent.id().value() + " gallery-columns-3 gallery-size-thumbnail'>"
                        + item(1, g3, "landscape", "Third")
                        + item(1, g1, "landscape", "First &#8220;cap&#8221; &#8212; ok")
                        + "\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");

        // CC-G42: another post's gallery whose parent has a password shows nothing; the counter still moved
        assertThat(inRequest(() -> render(
                        "[gallery id=\"" + locked.id().value() + "\"]" + "[gallery ids=\""
                                + g2.post().id().value() + "\"]",
                        rendering)))
                .isEqualTo(STYLE.replace("N", "2").replace("W", "33") + "<div id='gallery-2' class='gallery galleryid-"
                        + parent.id().value() + " gallery-columns-3 gallery-size-thumbnail'>"
                        + item(2, g2, "portrait", null) + "\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");

        // a password of "0" counts as none, as PHP's empty() reads it (WordPress shows that post's gallery)
        PostSnapshot zero = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Zero")
                .password("0")
                .content("x")
                .build()));
        MediaSnapshot g5 = upload("g5.jpg", 640, 480, zero, "G five", "");
        assertThat(inRequest(() -> render("[gallery id=\"" + zero.id().value() + "\" columns=\"0\"]", rendering)))
                .contains("attachment_id=" + g5.post().id().value() + "'");

        // about 40,000 listed ids, beyond PostgreSQL's 32,767 two-bind ids: read in chunks, in the list's order
        // (descending ids here), and reversed for a descending post__in among other keys
        StringBuilder ids = new StringBuilder();
        for (int id = 40_000; id >= 1; id--) {
            ids.append(id).append(id > 1 ? "," : "");
        }
        List<Long> expected = List.of(
                g5.post().id().value(),
                g4.post().id().value(),
                g3.post().id().value(),
                g2.post().id().value(),
                g1.post().id().value());
        long started = System.nanoTime();
        String listedAll = inRequest(() -> render("[gallery ids=\"" + ids + "\" columns=\"0\"]", rendering));
        assertThat(System.nanoTime() - started).isLessThan(20_000_000_000L);
        // other test applications may have stored images in the same database: only this test's are compared
        assertThat(linked(listedAll).stream().filter(expected::contains).toList())
                .containsExactlyElementsOf(expected);
        String reversed = inRequest(() -> render(
                "[gallery ids=\"" + ids + "\" columns=\"0\" orderby=\"post__in ID\" order=\"DESC\"]", rendering));
        assertThat(linked(reversed).stream().filter(expected::contains).toList())
                .containsExactlyElementsOf(expected.reversed());
    }

    /** The attachment ids a gallery links to, in order. */
    private static List<Long> linked(String html) {
        List<Long> ids = new ArrayList<>();
        String marker = "?attachment_id=";
        for (int at = html.indexOf(marker); at >= 0; at = html.indexOf(marker, at + 1)) {
            int end = html.indexOf('\'', at);
            ids.add(Long.parseLong(html.substring(at + marker.length(), end)));
        }
        return ids;
    }

    /** WordPress's old-markup style block for gallery N with item width W%. */
    private static final String STYLE = "\n\t\t<style>\n\t\t\t#gallery-N {\n\t\t\t\tmargin: auto;\n\t\t\t}\n"
            + "\t\t\t#gallery-N .gallery-item {\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n"
            + "\t\t\t\ttext-align: center;\n\t\t\t\twidth: W%;\n\t\t\t}\n\t\t\t#gallery-N img {\n"
            + "\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-N .gallery-caption {\n"
            + "\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/media.php */\n"
            + "\t\t</style>\n\t\t";

    /** One item of gallery N: the linked thumbnail, then the texturized caption when there is one. */
    private String item(int instance, MediaSnapshot attachment, String orientation, String caption) throws Exception {
        long id = attachment.post().id().value();
        Map<String, String> attr =
                caption == null ? Map.of() : Map.of("aria-describedby", "gallery-" + instance + "-" + id);
        String image =
                inRequest(() -> renderMedia.attachmentImage(id, new RenderMedia.Named("thumbnail"), attr, Map.of()));
        String link = inRequest(() -> renderMedia.attachmentPageLink(id).orElseThrow());
        assertThat(link).endsWith("/?attachment_id=" + id);
        String out = "<dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon " + orientation + "'>\n\t\t\t\t<a href='"
                + link + "'>" + image + "</a>\n\t\t\t</dt>";
        if (caption != null) {
            out += "\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-" + instance + "-" + id
                    + "'>\n\t\t\t\t" + caption + "\n\t\t\t\t</dd>";
        }
        return out + "</dl>";
    }

    /** The content chain's do_shortcode step alone, for the rendered post. */
    private String render(String content, Rendering rendering) {
        ContentFilter doShortcode = Filters.ordered(handles).stream()
                .filter(filter -> filter.getClass().getSimpleName().startsWith("DoShortcodeFilter"))
                .findFirst()
                .orElseThrow();
        return doShortcode.apply(content, rendering);
    }

    private MediaSnapshot upload(String name, int width, int height, PostSnapshot parent, String title, String caption)
            throws Exception {
        return system.call(() -> media.upload(Upload.builder(name, jpeg(width, height))
                .declaredType("image/jpeg")
                .parent(parent.id())
                .title(title)
                .caption(caption)
                .build()));
    }

    private static Path jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "gallery", ".jpg");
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
