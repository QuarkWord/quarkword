package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.RenderMedia.GalleryQuery;
import org.quarkword.blocksrender.RenderMedia.ImageSource;
import org.quarkword.blocksrender.RenderMedia.MediaTrack;
import org.quarkword.blocksrender.RenderMedia.Named;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.chain.DoBlocksFilter;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Processing;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The attachment facts, image sources and playlist tracks renderers read, over the fixture attachments and over a
 * stored attachment as the media module gives it; the values are WordPress 7.1.3's for the same rows.
 */
class RenderMediaFactsTest {

    private static final String UPLOADS = FixtureRenderMedia.UPLOADS;

    @Test
    void attachmentFactsAsStored() {
        FixtureRenderMedia media = FixtureRenderMedia.standard();
        AttachmentView clip = media.attachment(14).orElseThrow();
        assertThat(clip.width()).hasValue(1920);
        assertThat(clip.height()).hasValue(1080);
        assertThat(clip.mimeType()).isEqualTo("video/mp4");
        assertThat(clip.fileUrl()).hasValue(UPLOADS + "/2026/11/clip.mp4");
        assertThat(clip.alt()).isEmpty();

        // a string width in the metadata is no PHP int: no width, the height still counts
        AttachmentView stringWidth = media.withMetadata(Map.of(14L, json("{\"width\":\"1920\",\"height\":1080}")))
                .attachment(14)
                .orElseThrow();
        assertThat(stringWidth.width()).isEmpty();
        assertThat(stringWidth.height()).hasValue(1080);

        // an audio file stores no dimensions
        AttachmentView song = media.attachment(13).orElseThrow();
        assertThat(song.width()).isEmpty();
        assertThat(song.mimeType()).isEqualTo("audio/mpeg");
    }

    @Test
    void storedVideoDimensionsComeFromItsMetadata() {
        AttachmentView clip = MediaRenderMedia.view(video(OracleJson.MAPPER
                .createObjectNode()
                .put("width", 1920)
                .put("height", 1080)
                .put("length_formatted", "0:30")));
        assertThat(clip.width()).hasValue(1920);
        assertThat(clip.height()).hasValue(1080);
        assertThat(clip.mimeType()).isEqualTo("video/mp4");
        assertThat(clip.fileUrl()).hasValue("http://example.org/wp-content/uploads/2026/11/clip.mp4");
        assertThat(clip.alt()).isEqualTo("Clip alt");

        AttachmentView stringWidth = MediaRenderMedia.view(
                video(OracleJson.MAPPER.createObjectNode().put("width", "1920").put("height", 1080)));
        assertThat(stringWidth.width()).isEmpty();
        assertThat(stringWidth.height()).hasValue(1080);
    }

    @Test
    void imageSrcFallsBackToFull() {
        FixtureRenderMedia media = FixtureRenderMedia.standard();
        // no large file: the main file at its own dimensions
        assertThat(media.imageSrc(16, new Named("large")))
                .hasValue(new ImageSource(UPLOADS + "/2026/11/tiny.jpg", 100, 80));
        // a stored size
        assertThat(media.imageSrc(9, new Named("medium")))
                .hasValue(new ImageSource(UPLOADS + "/2026/11/photo-300x200.jpg", 300, 200));
        // a size nobody registered: the main file
        assertThat(media.imageSrc(9, new Named("nope")))
                .hasValue(new ImageSource(UPLOADS + "/2026/11/photo-scaled.jpg", 2560, 1707));
        // no image: an audio file, a document without a preview, no attachment
        assertThat(media.imageSrc(13, new Named("full"))).isEmpty();
        assertThat(media.imageSrc(17, new Named("full"))).isEmpty();
        assertThat(media.imageSrc(999, new Named("full"))).isEmpty();
        assertThat(new NoRenderMedia().imageSrc(9, new Named("full"))).isEmpty();
    }

    @Test
    void mediaTracksCarryTheirFacts() {
        FixtureRenderMedia media = FixtureRenderMedia.standard();
        GalleryQuery children = new GalleryQuery(
                Optional.empty(),
                5,
                List.of(),
                List.of(new PostOrder(OrderKey.MENU_ORDER, true), new PostOrder(OrderKey.ID, true)),
                false,
                false);
        List<MediaTrack> tracks = media.mediaTracks(children, "audio");
        assertThat(tracks).hasSize(1);
        MediaTrack song = tracks.get(0);
        assertThat(song.id()).isEqualTo(13);
        assertThat(song.title()).isEqualTo("Song");
        assertThat(song.fileUrl()).isEqualTo(UPLOADS + "/2026/11/song.mp3");
        assertThat(song.mimeType()).isEqualTo("audio/mpeg");
        assertThat(song.meta()).isEqualTo(json("{\"length_formatted\":\"3:20\"}"));
        assertThat(song.hasMetadata()).isTrue();
        assertThat(song.width()).isEmpty();
        assertThat(song.image()).isEmpty();
        assertThat(song.thumb()).isEmpty();
        assertThat(song.link()).isEqualTo("<a href='" + UPLOADS + "/2026/11/song.mp3'>Song</a>");
        // a video is no audio track; listed by id it is a video track with its dimensions
        assertThat(media.mediaTracks(children, "video")).isEmpty();
        GalleryQuery listed = new GalleryQuery(
                Optional.of(List.of(14L, 13L)),
                0,
                List.of(),
                List.of(new PostOrder(OrderKey.POST_IN, true)),
                false,
                false);
        List<MediaTrack> videos = media.mediaTracks(listed, "video");
        assertThat(videos).extracting(MediaTrack::id).containsExactly(14L);
        assertThat(videos.get(0).width()).hasValue(1920);
        assertThat(videos.get(0).height()).hasValue(1080);
        assertThat(new NoRenderMedia().mediaTracks(listed, "video")).isEmpty();
        assertThat(song.thumbnailId()).isZero();
    }

    @Test
    void aTrackWhoseFeaturedImageHasNoImageKeepsItsId() {
        // WordPress 7.1.3: a track whose _thumbnail_id names a document or a missing post writes no image and no
        // thumb; only a track without one gets the type's icon
        GalleryQuery song = new GalleryQuery(
                Optional.of(List.of(13L)), 0, List.of(), List.of(new PostOrder(OrderKey.POST_IN, true)), false, false);
        MediaTrack document = FixtureRenderMedia.standard()
                .withThumbnails(Map.of(13L, 17L))
                .mediaTracks(song, "audio")
                .get(0);
        assertThat(document.thumbnailId()).isEqualTo(17);
        assertThat(document.image()).isEmpty();
        assertThat(document.thumb()).isEmpty();
        MediaTrack missing = FixtureRenderMedia.standard()
                .withThumbnails(Map.of(13L, 999L))
                .mediaTracks(song, "audio")
                .get(0);
        assertThat(missing.thumbnailId()).isEqualTo(999);
        assertThat(missing.image()).isEmpty();
        MediaTrack pictured = FixtureRenderMedia.standard()
                .withThumbnails(Map.of(13L, 16L))
                .mediaTracks(song, "audio")
                .get(0);
        assertThat(pictured.thumbnailId()).isEqualTo(16);
        assertThat(pictured.image()).hasValue(new ImageSource(UPLOADS + "/2026/11/tiny.jpg", 100, 80));
    }

    @Test
    void trackMetaKeepsTheDisplayKeysThatAreNotEmpty() {
        // WordPress 7.1.3: stored {year:"0", genre:"", album, artist, length_formatted, bitrate} gives
        // {"artist":"Art","album":"Alb","length_formatted":"3:01"}, in its key order
        ObjectNode meta = TrackFacts.meta(json("{\"year\":\"0\",\"genre\":\"\",\"album\":\"Alb\",\"artist\":\"Art\","
                + "\"length_formatted\":\"3:01\",\"bitrate\":128,\"length\":181}"));
        assertThat(meta.toString()).isEqualTo("{\"artist\":\"Art\",\"album\":\"Alb\",\"length_formatted\":\"3:01\"}");
        // values as stored: a numeric year stays a number; empty values of every kind are left out
        assertThat(TrackFacts.meta(json("{\"year\":2020,\"genre\":[],\"artist\":false,\"album\":0.0}"))
                        .toString())
                .isEqualTo("{\"year\":2020}");
        assertThat(TrackFacts.meta(json("{}"))).isEmpty();
        assertThat(TrackFacts.meta(null)).isEmpty();
    }

    @Test
    void trackLinksAsWordPressWritesThem() {
        // WordPress 7.1.3: a blank title links the file's name; the URL goes through esc_url, the title is raw
        assertThat(TrackFacts.link("http://example.org/wp-content/uploads/2026/01/s1.mp3", "  ", "s1.mp3"))
                .isEqualTo("<a href='http://example.org/wp-content/uploads/2026/01/s1.mp3'>s1</a>");
        assertThat(TrackFacts.link(
                        "http://example.org/wp-content/uploads/2026/01/it's a.mp3", "T'<i>x</i>", "it's a.mp3"))
                .isEqualTo("<a href='http://example.org/wp-content/uploads/2026/01/it&#039;s%20a.mp3'>T'<i>x</i></a>");
        assertThat(TrackFacts.link("http://example.org/g.mp3", "", ""))
                .isEqualTo("<a href='http://example.org/g.mp3'></a>");
        assertThat(TrackFacts.link("", "No file", "")).isEqualTo("Missing Attachment");
    }

    @Test
    void theContentsBlocksAreMarkedWhileTheyRender() {
        List<Boolean> seen = new ArrayList<>();
        BlockOutputFilter recorder = new BlockOutputFilter() {
            @Override
            public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
                seen.add(ContentPass.inTheContent());
                return content;
            }
        };
        Pipeline pipeline = new Pipeline(
                TestBlocks.types(),
                new Pipeline.FilterSet(
                        List.of(), List.of(), List.of(), List.of(), Map.of("core/paragraph", List.of(recorder))));
        String paragraph = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->";
        RenderContext ctx = () -> SiteId.of(1);
        ScopeAccess.run(() -> new DoBlocksFilter(pipeline).apply(paragraph, ctx));
        ScopeAccess.run(() -> pipeline.doBlocks(paragraph, ctx));
        assertThat(seen).containsExactly(true, false);
        assertThat(ContentPass.inTheContent()).isFalse();
    }

    @Test
    void theMarkIsRemovedWhenTheWorkFails() {
        assertThatThrownBy(() -> ContentPass.inTheContent(() -> {
                    throw new IllegalStateException("fails");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ContentPass.inTheContent()).isFalse();

        BlockOutputFilter failing = new BlockOutputFilter() {
            @Override
            public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
                throw new IllegalStateException("renderer fails");
            }
        };
        Pipeline pipeline = new Pipeline(
                TestBlocks.types(),
                new Pipeline.FilterSet(
                        List.of(), List.of(), List.of(), List.of(), Map.of("core/paragraph", List.of(failing))));
        RenderContext ctx = () -> SiteId.of(1);
        assertThatThrownBy(() -> ScopeAccess.run(() ->
                        new DoBlocksFilter(pipeline).apply("<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->", ctx)))
                .isInstanceOf(RuntimeException.class);
        assertThat(ContentPass.inTheContent()).isFalse();
    }

    @Test
    void mediaARendererMakesInsideTheContentGetNoLoadingAttributes() {
        LoadingOptimization optimization = new LoadingOptimization(true);
        Map<String, String> image = Map.of("width", "1200", "height", "800");
        ScopeAccess.run(() -> {
            assertThat(optimization.attributes("img", image, "the_post_thumbnail", false))
                    .isEqualTo(Map.of("decoding", "async", "loading", "lazy"));
            ContentPass.inTheContent(() -> {
                assertThat(optimization.attributes("img", image, "the_post_thumbnail", false))
                        .isEmpty();
                assertThat(optimization.attributes("img", image, "the_content", false))
                        .isEqualTo(Map.of("decoding", "async", "loading", "lazy"));
                return null;
            });
            return null;
        });
    }

    private static JsonNode json(String text) {
        try {
            return OracleJson.MAPPER.readTree(text);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** A stored video attachment with these metadata keys, as the media module reads it. */
    private static MediaSnapshot video(ObjectNode extra) {
        Instant at = Instant.parse("2026-11-01T00:00:00Z");
        PostSnapshot post = new PostSnapshot(
                PostId.of(14),
                SiteId.of(1),
                "attachment",
                "inherit",
                "clip",
                "Clip",
                "",
                "",
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.of(at),
                at,
                at,
                "closed",
                "closed",
                "",
                false,
                "http://example.org/wp-content/uploads/2026/11/clip.mp4",
                Map.of(),
                1);
        return new MediaSnapshot(
                post,
                "video/mp4",
                "2026/11/clip.mp4",
                "2026/11/clip.mp4",
                Optional.empty(),
                9_000_000,
                OptionalInt.empty(),
                OptionalInt.empty(),
                Map.of(),
                Optional.empty(),
                extra,
                "Clip alt",
                Processing.NONE,
                "http://example.org/wp-content/uploads/2026/11/clip.mp4",
                Map.of());
    }
}
