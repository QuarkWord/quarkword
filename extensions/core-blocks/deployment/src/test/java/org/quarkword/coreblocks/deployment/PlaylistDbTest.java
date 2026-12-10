package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.GalleryQuery;
import org.quarkword.blocksrender.RenderMedia.MediaTrack;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.OptionStore;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.coreblocks.PlaylistTemplates;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wprestparity.MediaFixtures;

/**
 * The {@code [playlist]} shortcode over posts and attachments stored on the database, through the {@code the_content}
 * chain as a page renders it. The markup, its white space and the JSON are WordPress 7.1.3's for the same shortcodes
 * and attachments of the same kind (each render in a fresh process); the URLs are this site's.
 */
class PlaylistDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(PlaylistDbTest.class, CoreRenders.class, Bounded.class, Jdbc.class, Members.class);

    static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    FeaturedImages featured;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope sites;

    @Inject
    RenderMedia renderMedia;

    @Inject
    OptionStore options;

    @Inject
    PlaylistTemplates templates;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** A front-end request whose visitor's cookie gives the password of {@code given} only (0 for none). */
    record Visitor(SiteId site, long given) implements RenderContext {
        @Override
        public boolean passwordGiven(PostId post) {
            return post.value() == given;
        }
    }

    /** What a render gave: the html, the queued styles and scripts, and the footer markup. */
    record Out(String html, List<String> styles, List<String> scripts, List<String> footer) {}

    // ---- the markup, as WordPress prints it

    static String audio(String style, String links, String json) {
        return "<div class=\"wp-playlist wp-audio-playlist wp-playlist-" + style + "\">\n"
                + "\t\t\t<div class=\"wp-playlist-current-item\"></div>\n"
                + "\t\t<audio controls=\"controls\" preload=\"none\" width=\"640\"\n\t\t\t></audio>\n"
                + rest(links, json);
    }

    static String video(int width, long height, String links, String json) {
        return "<div class=\"wp-playlist wp-video-playlist wp-playlist-light\">\n"
                + "\t\t<video controls=\"controls\" preload=\"none\" width=\"" + width + "\"\n\t\t height=\"" + height
                + "\"\t></video>\n" + rest(links, json);
    }

    private static String rest(String links, String json) {
        return "\t<div class=\"wp-playlist-next\"></div>\n\t<div class=\"wp-playlist-prev\"></div>\n\t<noscript>\n"
                + "\t<ol>\n\t\t" + links + "\t</ol>\n\t</noscript>\n"
                + "\t<script type=\"application/json\" class=\"wp-playlist-script\">" + json + "</script>\n</div>\n\t";
    }

    static String link(String url, String text) {
        return "<li><a href='" + url + "'>" + text + "</a></li>";
    }

    static String data(String type, boolean flags, String tracks) {
        return "{\"type\":\"" + type + "\",\"tracklist\":" + flags + ",\"tracknumbers\":" + flags + ",\"images\":"
                + flags + ",\"artists\":" + flags + ",\"tracks\":[" + tracks + "]}";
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
        String src = siteurl.replaceAll("/+$", "") + "/wp-includes/images/media/" + kind + ".svg";
        String source = "{\"src\":\"" + src + "\",\"width\":48,\"height\":64}";
        return ",\"image\":" + source + ",\"thumb\":" + source;
    }

    static String track(MediaSnapshot file, String type, String title, String meta) {
        return "{\"src\":\"" + file.url() + "\",\"type\":\"" + type + "\",\"title\":\"" + title
                + "\",\"caption\":\"\",\"description\":\"\",\"meta\":" + meta;
    }

    // ---- the fixtures

    private PostSnapshot page(String title, String status, String password) throws Exception {
        PostChanges.Builder changes =
                PostChanges.builder().type("page").status(status).title(title);
        if (password != null) {
            changes.password(password);
        }
        return system.call(() -> posts.create(changes.build()));
    }

    private MediaSnapshot upload(String name, byte[] content, String type, PostId parent, String title, int day)
            throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "playlist", name.substring(name.lastIndexOf('.')));
        try {
            Files.write(file, content);
            Upload.Builder upload = Upload.builder(name, file)
                    .declaredType(type)
                    .generateSubSizes(false)
                    .title(title)
                    .date(LocalDateTime.of(2026, 4, day, 10, 0));
            if (parent != null) {
                upload.parent(parent);
            }
            return system.call(() -> media.upload(upload.build()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private MediaSnapshot wav(String name, PostId parent, String title, int day) throws Exception {
        return upload(name, MediaFixtures.wav(1), "audio/wav", parent, title, day);
    }

    private MediaSnapshot mp4(String name, int width, int height, PostId parent, String title, int day)
            throws Exception {
        return upload(name, MediaFixtures.mp4(width, height, 1), "video/mp4", parent, title, day);
    }

    private List<ContentFilter> chain() {
        return Filters.ordered(handles);
    }

    /** {@code apply_filters('the_content', markup)} for {@code post} as a front-end request of {@code context}. */
    private Out render(String markup, PostSnapshot post, RenderContext context, UserId user) {
        AtomicReference<List<String>> scripts = new AtomicReference<>();
        List<ContentFilter> chain = chain();
        Rendered rendered = CoreRenders.inRequest(scope -> {
            if (user != null) {
                Arc.container().instance(CurrentIdentityAssociation.class).get().setIdentity(Members.identity(user));
            }
            String html = scope.withPost(
                    Optional.of(post.renderPost()),
                    () -> Filters.apply(chain, markup, (filter, value) -> filter.apply(value, context)));
            scripts.set(List.copyOf(scope.assets().scripts()));
            return html;
        });
        return new Out(rendered.html(), rendered.styles(), scripts.get(), rendered.footer());
    }

    private Out anonymous(String markup, PostSnapshot post) {
        return render(markup, post, new Visitor(post.site(), 0), null);
    }

    // ---- the tests

    @Test
    void idsFormAudio() throws Exception {
        PostSnapshot host = page("Playlist Host", "publish", null);
        MediaSnapshot tone = wav("tone.wav", host.id(), "Tone", 6);
        // an upload without a title is titled after its file
        MediaSnapshot second = wav("second.wav", null, "", 7);
        long t = tone.post().id().value();
        long s = second.post().id().value();
        String meta = "{\"length_formatted\":\"0:01\"}";
        String links = link(second.url(), "second") + link(tone.url(), "Tone");
        Out out = anonymous(
                "[playlist ids=\"" + s + "," + t + "\"]\n\n[playlist ids=\"" + t
                        + "\" style=\"dark&quot; x\" tracklist=\"false\" images=\"0\"]",
                host);
        String secondTracks = track(tone, "audio/wav", "Tone", meta) + "}";
        assertThat(out.html())
                .isEqualTo(audio(
                                "light",
                                links,
                                data(
                                        "audio",
                                        true,
                                        track(second, "audio/wav", "second", meta) + icon("audio") + "},"
                                                + track(tone, "audio/wav", "Tone", meta) + icon("audio") + "}"))
                        + "\n"
                        + audio(
                                "dark&quot; x",
                                link(tone.url(), "Tone"),
                                "{\"type\":\"audio\",\"tracklist\":false,\"tracknumbers\":true,\"images\":false,"
                                        + "\"artists\":true,\"tracks\":[" + secondTracks + "]}")
                        + "\n");
        // the style and the script once, and WordPress's templates once in the footer
        assertThat(out.styles()).contains("wp-mediaelement");
        assertThat(out.styles().stream().filter("wp-mediaelement"::equals)).hasSize(1);
        assertThat(out.scripts()).containsExactly("wp-playlist");
        assertThat(templates.html()).isPresent();
        assertThat(out.footer()).containsExactly(templates.html().get());
    }

    @Test
    void videoTracksAndTheirDimensions() throws Exception {
        PostSnapshot host = page("Video Host", "publish", null);
        MediaSnapshot clip = mp4("clip.mp4", 640, 480, host.id(), "Clip", 5);
        long c = clip.post().id().value();
        String json = data(
                "video",
                true,
                track(clip, "video/mp4", "Clip", "{\"length_formatted\":\"0:01\"}")
                        + ",\"dimensions\":{\"original\":{\"width\":640,\"height\":480},\"resized\":{\"width\":640,"
                        + "\"height\":480}}" + icon("video") + "}");
        String expected = video(640, 480, link(clip.url(), "Clip"), json) + "\n";
        assertThat(anonymous("[playlist type=\"video\" ids=\"" + c + "\"]", host)
                        .html())
                .isEqualTo(expected);
        // any type but audio (in that exact case) is video
        assertThat(anonymous("[playlist type=\"AUDIO\" ids=\"" + c + "\"]", host)
                        .html())
                .isEqualTo(expected);
        assertThat(anonymous("[playlist type=\"audio&quot;x\" ids=\"" + c + "\"]", host)
                        .html())
                .isEqualTo(expected);
        // an audio playlist lists no video
        assertThat(anonymous("[playlist ids=\"" + c + "\"]", host).html()).isEqualTo("\n");
    }

    @Test
    void flagsAreWordPressBooleansAndImagesFollowPhpTruthiness() throws Exception {
        PostSnapshot host = page("Flags Host", "publish", null);
        MediaSnapshot tone = wav("flags.wav", host.id(), "Flags", 6);
        long t = tone.post().id().value();
        String meta = "{\"length_formatted\":\"0:01\"}";
        // "false" in any case is false in the JSON, but the images are still listed: WordPress checks the raw value
        for (String value : List.of("false", "FALSE")) {
            String html = anonymous(
                            "[playlist ids=\"" + t + "\" images=\"" + value + "\" tracklist=\"" + value
                                    + "\" tracknumbers=\"" + value + "\" artists=\"" + value + "\" style=\"\"]",
                            host)
                    .html();
            assertThat(json(html))
                    .as(value)
                    .isEqualTo(data("audio", false, track(tone, "audio/wav", "Flags", meta) + icon("audio") + "}"));
            assertThat(html).startsWith("<div class=\"wp-playlist wp-audio-playlist wp-playlist-\">");
        }
        // "0" and "" are false and list no images
        for (String value : List.of("0", "")) {
            assertThat(json(anonymous(
                                    "[playlist ids=\"" + t + "\" images=\"" + value + "\" tracklist=\"" + value
                                            + "\" tracknumbers=\"" + value + "\" artists=\"" + value + "\"]",
                                    host)
                            .html()))
                    .as(value)
                    .isEqualTo(data("audio", false, track(tone, "audio/wav", "Flags", meta) + "}"));
        }
        // anything else is true
        assertThat(json(anonymous("[playlist ids=\"" + t + "\" images=\"no\" tracklist=\"off\"]", host)
                        .html()))
                .isEqualTo(data("audio", true, track(tone, "audio/wav", "Flags", meta) + icon("audio") + "}"));
    }

    @Test
    void theJsonNeverClosesItsScript() throws Exception {
        PostSnapshot host = page("Json Host", "publish", null);
        String title = "T </script><script>alert(1)</script> & ' \" \u00e9 \u2028 / \uD83D\uDE00 <!--x";
        MediaSnapshot tone = wav("json.wav", host.id(), "Json", 6);
        long t = tone.post().id().value();
        // stored as an import or a user with unfiltered_html may store it
        assertThat(Jdbc.update(dataSource, "update qw_post set title = ? where id = ?", title, t))
                .isEqualTo(1);
        String html = anonymous("[playlist ids=\"" + t + "\"]", host).html();
        // WordPress 7.1.3: JSON_HEX_TAG | JSON_UNESCAPED_SLASHES, non-ASCII escaped
        assertThat(json(html))
                .contains("\"title\":\"T \\u003C/script\\u003E\\u003Cscript\\u003Ealert(1)\\u003C/script\\u003E & '"
                        + " \\\" \\u00e9 \\u2028 / \\ud83d\\ude00 \\u003C!--x\"");
        // the first end tag after the script's start is its own: the whole JSON is inside it
        assertThat(json(html)).startsWith("{\"type\":\"audio\"").endsWith("}]}");
        // the link text is the raw title, as WordPress prints it inside noscript
        assertThat(html).contains("<li><a href='" + tone.url() + "'>" + title + "</a></li>");
    }

    @Test
    void noAttachmentsRendersNothing() throws Exception {
        PostSnapshot host = page("Empty Host", "publish", null);
        Out out = anonymous("[playlist ids=\"99999999\"]\n\n[playlist ids=\"x\"]", host);
        assertThat(out.html().strip()).isEmpty();
        assertThat(out.scripts()).isEmpty();
        assertThat(out.styles()).doesNotContain("wp-mediaelement");
        assertThat(out.footer()).isEmpty();
        // the scripts come with the first playlist that shows tracks
        MediaSnapshot tone = wav("later.wav", host.id(), "Later", 6);
        Out later = anonymous(
                "[playlist ids=\"99999999\"]\n\n[playlist ids=\""
                        + tone.post().id().value() + "\"]",
                host);
        assertThat(later.scripts()).containsExactly("wp-playlist");
        assertThat(later.footer()).hasSize(1);
    }

    @Test
    void childrenFormFollowsReadPostAndThePassword() throws Exception {
        PostSnapshot host = page("Playlist Host", "publish", null);
        PostSnapshot draft = page("Playlist Draft", "draft", null);
        PostSnapshot locked = page("Playlist Locked", "publish", "pw");
        MediaSnapshot tone = wav("child.wav", host.id(), "Child", 6);
        wav("draft.wav", draft.id(), "Draft child", 7);
        MediaSnapshot secret = wav("locked.wav", locked.id(), "Locked child", 8);
        UserId reader = Members.create(dataSource, "subscriber");
        UserId editor = Members.create(dataSource, "editor");
        SiteId site = host.site();
        String children = audio(
                        "light",
                        link(tone.url(), "Child"),
                        data(
                                "audio",
                                true,
                                track(tone, "audio/wav", "Child", "{\"length_formatted\":\"0:01\"}") + icon("audio")
                                        + "}"))
                + "\n";
        // WordPress: read_post of a published page maps to read, which a logged-out visitor lacks
        assertThat(anonymous("[playlist]", host).html()).isEqualTo("\n");
        assertThat(render("[playlist]", host, new Visitor(site, 0), reader).html())
                .isEqualTo(children);
        assertThat(render("[playlist id=\"" + host.id().value() + "\"]", draft, new Visitor(site, 0), reader)
                        .html())
                .isEqualTo(children);
        // a draft parent: not for a subscriber, but for an editor
        String ofDraft = "[playlist id=\"" + draft.id().value() + "\"]";
        assertThat(render(ofDraft, host, new Visitor(site, 0), reader).html()).isEqualTo("\n");
        assertThat(render(ofDraft, host, new Visitor(site, 0), editor).html()).contains("Draft child");
        // a parent with a password: only when the request gave it, logged in or not
        String ofLocked = "[playlist id=\"" + locked.id().value() + "\"]";
        assertThat(render(ofLocked, host, new Visitor(site, 0), reader).html()).isEqualTo("\n");
        assertThat(render(ofLocked, host, new Visitor(site, host.id().value()), reader)
                        .html())
                .isEqualTo("\n");
        assertThat(render(ofLocked, host, new Visitor(site, locked.id().value()), reader)
                        .html())
                .contains(secret.url());
        assertThat(render(ofLocked, host, new Visitor(site, locked.id().value()), null)
                        .html())
                .isEqualTo("\n");
        // the ids form lists the attachments it names, whoever asks, as WordPress does
        assertThat(anonymous("[playlist ids=\"" + secret.post().id().value() + "\"]", host)
                        .html())
                .contains(secret.url());
    }

    @Test
    void anIdThatIsNoPositiveIntegerNamesNoPost() throws Exception {
        PostSnapshot host = page("Garbled Host", "publish", null);
        wav("garbled.wav", host.id(), "Garbled", 6);
        long unattached =
                wav("unattached.wav", null, "Unattached", 7).post().id().value();
        UserId reader = Members.create(dataSource, "administrator");
        SiteId site = host.site();
        long id = host.id().value();
        // the id written as digits names the post
        assertThat(render("[playlist id=\"0" + id + "\"]", host, new Visitor(site, 0), reader)
                        .html())
                .contains("Garbled");
        // WordPress reads these with (int): 0 and text lists the unattached audio of the whole site, with no check
        for (String value : List.of("0", "abc", "-" + id, " " + id, id + "abc", id + ".7", "99999999999999999999")) {
            assertThat(render("[playlist id=\"" + value + "\"]", host, new Visitor(site, 0), reader)
                            .html())
                    .as(value)
                    .isEqualTo("\n");
        }
        // an id list naming no id lists nothing (WordPress lists attachments of the whole site)
        for (String value : List.of(" , ", ",", "x", "0,0", "-0")) {
            assertThat(render("[playlist ids=\"" + value + "\"]", host, new Visitor(site, 0), reader)
                            .html())
                    .as(value)
                    .isEqualTo("\n");
            assertThat(render("[playlist include=\"" + value + "\"]", host, new Visitor(site, 0), reader)
                            .html())
                    .as(value)
                    .isEqualTo("\n");
        }
        // an id list is read as wp_parse_id_list reads it: absolute values, pieces split on commas and spaces
        assertThat(anonymous("[playlist ids=\"-" + unattached + "\"]", host).html())
                .contains("Unattached");
        assertThat(anonymous("[playlist ids=\" x ," + unattached + "abc\"]", host)
                        .html())
                .contains("Unattached");
    }

    @Test
    void attachmentsOfAnotherSiteAreNotListed() throws Exception {
        PostSnapshot host = page("Here", "publish", null);
        SiteId other = otherSite();
        Path file = Files.createTempFile(Path.of("target"), "playlist", ".wav");
        Files.write(file, MediaFixtures.wav(1));
        MediaSnapshot elsewhere = sites.call(
                other,
                () -> system.call(() -> media.store(Upload.builder("elsewhere.wav", file)
                        .declaredType("audio/wav")
                        .build())));
        Files.deleteIfExists(file);
        PostSnapshot otherHost = sites.call(
                other,
                () -> system.call(() -> posts.create(PostChanges.builder()
                        .type("page")
                        .status("publish")
                        .title("There")
                        .build())));
        UserId admin = Members.create(dataSource, "administrator");
        assertThat(anonymous("[playlist ids=\"" + elsewhere.post().id().value() + "\"]", host)
                        .html())
                .isEqualTo("\n");
        assertThat(render("[playlist id=\"" + otherHost.id().value() + "\"]", host, new Visitor(host.site(), 0), admin)
                        .html())
                .isEqualTo("\n");
    }

    @Test
    void aVideoTrackWithoutMetadataHasNoDimensions() throws Exception {
        PostSnapshot host = page("Pending Host", "publish", null);
        MediaSnapshot clip = mp4("sized.mp4", 640, 480, host.id(), "Sized", 5);
        MediaSnapshot pending = mp4("pending.mp4", 320, 240, host.id(), "Pending", 6);
        long c = clip.post().id().value();
        long p = pending.post().id().value();
        // an upload whose processing has not run yet has no metadata
        assertThat(Jdbc.update(dataSource, "update qw_media set processing = 'pending' where post_id = ?", p))
                .isEqualTo(1);
        List<MediaTrack> tracks = inRequest(() -> renderMedia.mediaTracks(
                new GalleryQuery(
                        Optional.of(List.of(c, p)),
                        0,
                        List.of(),
                        List.of(new PostOrder(OrderKey.POST_IN, true)),
                        false,
                        false),
                "video"));
        assertThat(tracks).extracting(MediaTrack::hasMetadata).containsExactly(true, false);
        // WordPress 7.1.3: a track without metadata gets no dimensions and no meta; the player keeps the height the
        // track before it gave
        String json = data(
                "video",
                true,
                track(clip, "video/mp4", "Sized", "{\"length_formatted\":\"0:01\"}")
                        + ",\"dimensions\":{\"original\":{\"width\":640,\"height\":480},\"resized\":{\"width\":640,"
                        + "\"height\":480}}" + icon("video") + "},"
                        + track(pending, "video/mp4", "Pending", "[]") + icon("video") + "}");
        assertThat(anonymous("[playlist type=\"video\" ids=\"" + c + "," + p + "\"]", host)
                        .html())
                .isEqualTo(video(640, 480, link(clip.url(), "Sized") + link(pending.url(), "Pending"), json) + "\n");
    }

    @Test
    void aTextWidthCountsAsNoDimensions() throws Exception {
        PostSnapshot host = page("Text Width Host", "publish", null);
        MediaSnapshot wide = mp4("text-width.mp4", 640, 480, host.id(), "Wide", 5);
        long w = wide.post().id().value();
        // metadata written otherwise than the media module writes it: the width as text
        ObjectNode extra =
                (ObjectNode) JSON.readTree(Jdbc.firstRow(dataSource, "select extra from qw_media where post_id = ?", w)
                        .get(0));
        assertThat(extra.get("width").intValue()).isEqualTo(640);
        extra.put("width", "1000");
        String cast = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        assertThat(Jdbc.update(
                        dataSource, "update qw_media set extra = " + cast + " where post_id = ?", extra.toString(), w))
                .isEqualTo(1);
        // QuarkWord differs here (README D29): the track is sized as one without dimensions, 640 by 360. WordPress
        // 7.1.3 uses the text: original {"width":"1000","height":480}, resized 640 by 307, and a player 307 high
        String json = data(
                "video",
                true,
                track(wide, "video/mp4", "Wide", "{\"length_formatted\":\"0:01\"}")
                        + ",\"dimensions\":{\"original\":{\"width\":640,\"height\":360},\"resized\":{\"width\":640,"
                        + "\"height\":360}}" + icon("video") + "}");
        assertThat(anonymous("[playlist type=\"video\" ids=\"" + w + "\"]", host)
                        .html())
                .isEqualTo(video(640, 360, link(wide.url(), "Wide"), json) + "\n");
    }

    @Test
    void theTypeAndIconFollowTheStoredType() throws Exception {
        PostSnapshot host = page("Stored Type Host", "publish", null);
        MediaSnapshot clip = mp4("stored-type.mp4", 640, 360, host.id(), "Stored", 5);
        long c = clip.post().id().value();
        // a stored type that disagrees with the file URL's extension
        assertThat(Jdbc.update(dataSource, "update qw_media set mime_type = 'audio/mpeg' where post_id = ?", c))
                .isEqualTo(1);
        // QuarkWord differs here (README D30): the track is audio, typed and pictured as the stored type says.
        // WordPress 7.1.3 lists it in the audio playlist too (its query reads the stored type), but writes the type
        // video/mp4 and the video icon, from the URL's and the file's extension
        JsonNode track = JSON.readTree(
                        json(anonymous("[playlist ids=\"" + c + "\"]", host).html()))
                .get("tracks")
                .get(0);
        assertThat(track.get("src").textValue()).isEqualTo(clip.url());
        assertThat(track.get("type").textValue()).isEqualTo("audio/mpeg");
        assertThat(track.get("image").get("src").textValue()).endsWith("/wp-includes/images/media/audio.svg");
        assertThat(track.get("thumb").get("src").textValue()).endsWith("/wp-includes/images/media/audio.svg");
    }

    @Test
    void anMp3HasNoMeta() throws Exception {
        PostSnapshot host = page("Song Host", "publish", null);
        MediaSnapshot song = upload(
                "song.mp3",
                MediaFixtures.mp3(Map.of("artist", "Some Artist", "album", "Some Album"), Optional.empty()),
                "audio/mpeg",
                host.id(),
                "Song",
                7);
        // QuarkWord's media module reads no MP3 tags or length (its README D4), so the track's meta is empty.
        // WordPress 7.1.3 reads them: {"artist":"Some Artist","album":"Some Album","length_formatted":"0:01"}
        assertThat(json(anonymous("[playlist ids=\"" + song.post().id().value() + "\"]", host)
                        .html()))
                .isEqualTo(data("audio", true, track(song, "audio/mpeg", "Song", "[]") + icon("audio") + "}"));
    }

    @Test
    void privateAndTrashedAttachmentsAreNotListed() throws Exception {
        PostSnapshot host = page("Hidden Host", "publish", null);
        long hidden = wav("hidden.wav", host.id(), "Hidden", 6).post().id().value();
        long trashed = wav("trashed.wav", host.id(), "Trashed", 7).post().id().value();
        // WordPress's query lists attachments of status inherit only, whoever asks
        assertThat(Jdbc.update(dataSource, "update qw_post set status = 'private' where id = ?", hidden))
                .isEqualTo(1);
        assertThat(Jdbc.update(dataSource, "update qw_post set status = 'trash' where id = ?", trashed))
                .isEqualTo(1);
        UserId admin = Members.create(dataSource, "administrator");
        String markup = "[playlist ids=\"" + hidden + "," + trashed + "\"]";
        assertThat(anonymous(markup, host).html()).isEqualTo("\n");
        assertThat(render(markup, host, new Visitor(host.site(), 0), admin).html())
                .isEqualTo("\n");
        assertThat(render("[playlist]", host, new Visitor(host.site(), 0), admin)
                        .html())
                .isEqualTo("\n");
    }

    @Test
    void tracksShowTheirOwnFeaturedImage() throws Exception {
        PostSnapshot host = page("Pictured Host", "publish", null);
        MediaSnapshot cover = upload("cover.png", MediaFixtures.png(300, 200), "image/png", null, "Cover", 1);
        MediaSnapshot pictured = wav("pictured.wav", host.id(), "Pictured", 2);
        MediaSnapshot dangling = wav("dangling.wav", host.id(), "Dangling", 3);
        MediaSnapshot plain = wav("plain.wav", host.id(), "Plain", 4);
        assertThat(system.call(() ->
                        featured.set(pictured.post().id(), cover.post().id().value())))
                .isTrue();
        storeThumbnailId(dangling.post().id(), 99_999_999L);
        long p = pictured.post().id().value();
        long d = dangling.post().id().value();
        long n = plain.post().id().value();

        // the tracks as the media module gives them: the featured image's id, kept when it names no post
        List<MediaTrack> tracks = inRequest(() -> renderMedia.mediaTracks(
                new GalleryQuery(
                        Optional.of(List.of(p, d, n)),
                        0,
                        List.of(),
                        List.of(new PostOrder(OrderKey.POST_IN, true)),
                        false,
                        false),
                "audio"));
        assertThat(tracks)
                .extracting(MediaTrack::thumbnailId)
                .containsExactly(cover.post().id().value(), 99_999_999L, 0L);
        assertThat(tracks).extracting(MediaTrack::hasMetadata).containsExactly(true, true, true);
        assertThat(tracks.get(1).image()).isEmpty();

        String json = json(anonymous("[playlist ids=\"" + p + "," + d + "," + n + "\"]", host)
                .html());
        String meta = "{\"length_formatted\":\"0:01\"}";
        String image = "{\"src\":\"" + cover.url() + "\",\"width\":300,\"height\":200}";
        // WordPress 7.1.3: a featured image gives its full and thumbnail sources (the main file, as no size was made);
        // one naming no post gives neither; no featured image gives the type's icon
        assertThat(json)
                .isEqualTo(data(
                        "audio",
                        true,
                        track(pictured, "audio/wav", "Pictured", meta) + ",\"image\":" + image + ",\"thumb\":"
                                + "{\"src\":\"" + cover.url() + "\",\"width\":150,\"height\":100}},"
                                + track(dangling, "audio/wav", "Dangling", meta) + "},"
                                + track(plain, "audio/wav", "Plain", meta) + icon("audio") + "}"));
    }

    @Test
    void hostileValuesStayBounded() throws Exception {
        PostSnapshot host = page("Bounded Host", "publish", null);
        MediaSnapshot tone = wav("bounded.wav", host.id(), "Bounded", 6);
        long t = tone.post().id().value();
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            ids.append(i % 7 == 0 ? Long.toString(t) : "x").append(',');
        }
        String list = ids.toString();
        String html = Bounded.bounded(
                "100,000 ids",
                list.length(),
                () -> anonymous("[playlist ids=\"" + list + "\"]", host).html());
        assertThat(html).contains("Bounded").containsOnlyOnce("<li>");
        String style = "\" onmouseover=\"alert(1)".repeat(50_000);
        String styled = Bounded.bounded(
                "a megabyte style",
                style.length(),
                () -> anonymous(
                                "[playlist ids=\"" + t + "\" style='" + style + "' orderby='" + "x ".repeat(500_000)
                                        + "']",
                                host)
                        .html());
        assertThat(styled)
                .doesNotContain("\" onmouseover")
                .startsWith("<div class=\"wp-playlist wp-audio-playlist wp-playlist-&quot; onmouseover=&quot;alert(1)");
    }

    // ---- helpers

    private static String json(String html) {
        int start = html.indexOf("class=\"wp-playlist-script\">") + "class=\"wp-playlist-script\">".length();
        return html.substring(start, html.indexOf("</script>", start));
    }

    private <T> T inRequest(java.util.function.Supplier<T> work) {
        AtomicReference<T> out = new AtomicReference<>();
        CoreRenders.inRequest(scope -> {
            out.set(work.get());
            return "";
        });
        return out.get();
    }

    /** Stores {@code _thumbnail_id} as given, past the featured-image checks, as an imported row may hold it. */
    private void storeThumbnailId(PostId post, long id) {
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set meta = " + json + " where id = ?",
                        "{\"_thumbnail_id\":[" + id + "]}",
                        post.value()))
                .isEqualTo(1);
    }

    /** A second site of the network. */
    private SiteId otherSite() {
        String domain = "playlist-" + UUID.randomUUID() + ".test";
        assertThat(Jdbc.update(
                        dataSource, "insert into qw_site (domain, path, name) values (?, '/', 'second')", domain))
                .isEqualTo(1);
        return SiteId.of(Long.parseLong(Jdbc.firstRow(dataSource, "select id from qw_site where domain = ?", domain)
                .get(0)));
    }

    /** Main-site members written with plain JDBC, and their identities. */
    @SiteScopedNativeSql
    static final class Members {

        private Members() {}

        /** A new profile that is a member of the main site with {@code role}. */
        static UserId create(AgroalDataSource dataSource, String role) throws SQLException {
            String subject = role + "-" + UUID.randomUUID();
            String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
            try (Connection connection = dataSource.getConnection()) {
                try (PreparedStatement insert = connection.prepareStatement(
                        "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)")) {
                    insert.setString(1, subject);
                    insert.setString(2, role);
                    insert.setString(
                            3,
                            "n-" + UUID.randomUUID().toString().replace("-", "").substring(0, 30));
                    insert.executeUpdate();
                }
                long id;
                try (PreparedStatement select =
                        connection.prepareStatement("select id from qw_user_profile where subject = ?")) {
                    select.setString(1, subject);
                    try (ResultSet rows = select.executeQuery()) {
                        rows.next();
                        id = rows.getLong(1);
                    }
                }
                try (PreparedStatement member = connection.prepareStatement(
                        "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (1, ?, " + json
                                + ", '{}')")) {
                    member.setLong(1, id);
                    member.setString(2, "[\"" + role + "\"]");
                    member.executeUpdate();
                }
                return UserId.of(id);
            }
        }

        /** The user's identity as the augmentor leaves it. */
        static SecurityIdentity identity(UserId user) {
            String subject = "user-" + user.value();
            return QuarkusSecurityIdentity.builder()
                    .setPrincipal(new QuarkusPrincipal(subject))
                    .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                    .build();
        }
    }
}
