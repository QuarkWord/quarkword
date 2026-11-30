package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.media.markup.PlayerCounters;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The audio and video shortcodes over attachments stored through the media module, on both databases: {@code [audio]}
 * without a source plays the rendered post's first attached audio file (CC-G66 on a real upload), the players number
 * from the request's {@link PlayerCounters} (the REST API's attachment fields share them), and a source of its own
 * plays without any attachment.
 */
class AvShortcodesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(AvShortcodesDbTest.class);

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    PlayerCounters counters;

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
    void storedAudioPlaysAndTheRequestCounts() throws Exception {
        PostSnapshot parent = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Audio post")
                .content("[audio]")
                .build()));
        MediaSnapshot song = upload("song.mp3", parent);
        upload("later.mp3", parent);
        long post = parent.id().value();
        String url = song.url();
        Rendering rendering = new Rendering(Optional.of(parent.renderPost()));

        String[] out = inRequest(() -> new String[] {
            render(
                    "[audio][audio src=\"http://example.org/a.ogg\"][video src=\"http://example.org/v.mp4\"]",
                    rendering),
            Integer.toString(counters.nextAudio())
        });
        assertThat(out[0])
                .isEqualTo("<audio class=\"wp-audio-shortcode\" id=\"audio-" + post
                        + "-1\" preload=\"none\" style=\"width:"
                        + " 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"" + url
                        + "?_=1\" /><a href=\""
                        + url + "\">" + url + "</a></audio>"
                        + "<audio class=\"wp-audio-shortcode\" id=\"audio-" + post
                        + "-2\" preload=\"none\" style=\"width:"
                        + " 100%;\" controls=\"controls\"><source type=\"audio/ogg\" src=\"http://example.org/a.ogg?_=2\" />"
                        + "<a href=\"http://example.org/a.ogg\">http://example.org/a.ogg</a></audio>"
                        + "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-"
                        + post
                        + "-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type="
                        + "\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">"
                        + "http://example.org/v.mp4</a></video></div>");
        // the request's counters are the ones the shortcodes used
        assertThat(out[1]).isEqualTo("3");
        // a new request starts again; a post without audio plays nothing
        PostSnapshot plain = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Plain")
                .content("x")
                .build()));
        assertThat(inRequest(() -> render("[audio][video]", new Rendering(Optional.of(plain.renderPost())))))
                .isEmpty();
    }

    /** The content chain's do_shortcode step alone, for the rendered post. */
    private String render(String content, Rendering rendering) {
        ContentFilter doShortcode = Filters.ordered(handles).stream()
                .filter(filter -> filter.getClass().getSimpleName().startsWith("DoShortcodeFilter"))
                .findFirst()
                .orElseThrow();
        return doShortcode.apply(content, rendering);
    }

    private MediaSnapshot upload(String name, PostSnapshot parent) throws Exception {
        return system.call(() -> media.upload(Upload.builder(name, mp3())
                .declaredType("audio/mpeg")
                .parent(parent.id())
                .title(name)
                .build()));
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
        Path file = Files.createTempFile(Path.of("target"), "song", ".mp3");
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
