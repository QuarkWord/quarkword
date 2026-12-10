package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.OptionStore;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wprestparity.MediaFixtures;

/**
 * The {@code [playlist]} shortcode under a theme whose {@code $content_width} is 600: the player is 22 pixels
 * narrower, and each video track with both dimensions resizes the height, which later tracks without them keep. The
 * values are WordPress 7.1.3's for the same content width and stored metadata.
 */
class PlaylistContentWidthDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    PlaylistContentWidthDbTest.class,
                    PlaylistDbTest.class,
                    CoreRenders.class,
                    Bounded.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.blocks-render.theme.content-width", "600");

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    OptionStore options;

    @Inject
    SiteScope sites;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    @Test
    void videoWithContentWidth() throws Exception {
        PostSnapshot host = system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title("Wide Host")
                .build()));
        MediaSnapshot clip = upload("clip.mp4", MediaFixtures.mp4(640, 480, 1), "video/mp4", host.id(), "Clip");
        // a WebM's metadata holds no dimensions (only its size and type)
        MediaSnapshot web = upload("web.webm", MediaFixtures.webm(), "video/webm", host.id(), "Web");
        long c = clip.post().id().value();
        long w = web.post().id().value();
        String icon = icon("video");
        String json = PlaylistDbTest.data(
                "video",
                true,
                PlaylistDbTest.track(clip, "video/mp4", "Clip", "{\"length_formatted\":\"0:01\"}")
                        + ",\"dimensions\":{\"original\":{\"width\":640,\"height\":480},\"resized\":{\"width\":578,"
                        + "\"height\":434}}" + icon + "},"
                        + PlaylistDbTest.track(web, "video/webm", "Web", "[]")
                        + ",\"dimensions\":{\"original\":{\"width\":640,\"height\":360},\"resized\":{\"width\":578,"
                        + "\"height\":434}}" + icon + "}");
        assertThat(render("[playlist type=\"video\" ids=\"" + c + "," + w + "\"]", host))
                .isEqualTo(PlaylistDbTest.video(
                                578,
                                434,
                                PlaylistDbTest.link(clip.url(), "Clip") + PlaylistDbTest.link(web.url(), "Web"),
                                json)
                        + "\n");
        // without a track that has both, the player keeps 360 x 578 / 640, rounded
        assertThat(render("[playlist type=\"video\" ids=\"" + w + "\"]", host))
                .contains("width=\"578\"\n\t\t height=\"325\"\t>")
                .contains("\"resized\":{\"width\":578,\"height\":325}");
        // an audio player is as wide
        MediaSnapshot tone = upload("tone.wav", MediaFixtures.wav(1), "audio/wav", host.id(), "Tone");
        assertThat(render("[playlist ids=\"" + tone.post().id().value() + "\"]", host))
                .contains("<audio controls=\"controls\" preload=\"none\" width=\"578\"\n\t\t\t></audio>");
    }

    private String icon(String kind) {
        String siteurl;
        try {
            siteurl = sites.call(SiteId.of(1), () -> options.find(SiteId.of(1), "siteurl"))
                    .orElseThrow()
                    .textValue();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        String source = "{\"src\":\"" + siteurl.replaceAll("/+$", "") + "/wp-includes/images/media/" + kind
                + ".svg\",\"width\":48,\"height\":64}";
        return ",\"image\":" + source + ",\"thumb\":" + source;
    }

    private MediaSnapshot upload(String name, byte[] content, String type, PostId parent, String title)
            throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "playlist", name.substring(name.lastIndexOf('.')));
        try {
            Files.write(file, content);
            return system.call(() -> media.upload(Upload.builder(name, file)
                    .declaredType(type)
                    .generateSubSizes(false)
                    .parent(parent)
                    .title(title)
                    .build()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private String render(String markup, PostSnapshot post) {
        List<ContentFilter> chain = Filters.ordered(handles);
        RenderContext context = post::site;
        return CoreRenders.inRequest(scope -> scope.withPost(
                        Optional.of(post.renderPost()),
                        () -> Filters.apply(chain, markup, (filter, value) -> filter.apply(value, context))))
                .html();
    }
}
