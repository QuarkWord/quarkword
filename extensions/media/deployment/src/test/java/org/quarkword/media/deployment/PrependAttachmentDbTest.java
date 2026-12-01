package org.quarkword.media.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;

/**
 * WordPress's {@code prepend_attachment} as the media module's content filter (CC5, CC6; CC-G93 to CC-G100), on both
 * databases, through a chain made of that filter alone: the attachment's markup, a line feed, then the content as
 * given (no {@code wpautop} and no content tags without the blocks-render module). The attachments are the content
 * chain reader's fixtures (A1, A2, A5, A6, A8, A9) written as media rows; {@code U} is the storage's folder URL.
 */
class PrependAttachmentDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = MediaApp.with(PrependAttachmentDbTest.class);

    private static final String A1_SIZES = "{\"medium\": {\"file\": \"photo-300x200.jpg\", \"width\": 300, \"height\":"
            + " 200, \"mime-type\": \"image/jpeg\", \"filesize\": 1000}, \"large\": {\"file\": \"photo-1024x683.jpg\","
            + " \"width\": 1024, \"height\": 683, \"mime-type\": \"image/jpeg\", \"filesize\": 1000}, \"thumbnail\":"
            + " {\"file\": \"photo-150x150.jpg\", \"width\": 150, \"height\": 150, \"mime-type\": \"image/jpeg\","
            + " \"filesize\": 1000}, \"medium_large\": {\"file\": \"photo-768x512.jpg\", \"width\": 768, \"height\":"
            + " 512, \"mime-type\": \"image/jpeg\", \"filesize\": 1000}, \"1536x1536\": {\"file\":"
            + " \"photo-1536x1024.jpg\", \"width\": 1536, \"height\": 1024, \"mime-type\": \"image/jpeg\","
            + " \"filesize\": 1000}, \"2048x2048\": {\"file\": \"photo-2048x1365.jpg\", \"width\": 2048, \"height\":"
            + " 1365, \"mime-type\": \"image/jpeg\", \"filesize\": 1000}}";

    private static final String A2_SIZES = "{\"medium\": {\"file\": \"tall-200x300.png\", \"width\": 200, \"height\":"
            + " 300, \"mime-type\": \"image/png\", \"filesize\": 1000}, \"large\": {\"file\": \"tall-683x1024.png\","
            + " \"width\": 683, \"height\": 1024, \"mime-type\": \"image/png\", \"filesize\": 1000}, \"thumbnail\":"
            + " {\"file\": \"tall-150x150.png\", \"width\": 150, \"height\": 150, \"mime-type\": \"image/png\","
            + " \"filesize\": 1000}, \"medium_large\": {\"file\": \"tall-768x1152.png\", \"width\": 768, \"height\":"
            + " 1152, \"mime-type\": \"image/png\", \"filesize\": 1000}}";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Media media;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    record Rendering(SiteId site, Optional<RenderPost> post) implements RenderContext {}

    @Test
    void anImagePageStartsWithItsLinkedMediumImage() throws Exception {
        // CC-G93
        PostId a1 = attachment(
                "Photo title", "2026/11/photo-scaled.jpg", "image/jpeg", 2560, 1707, A1_SIZES, "{}", "Alt text");
        String u = folder(a1);
        assertThat(render(a1, "Description text."))
                .isEqualTo("<p class=\"attachment\"><a href='" + u + "/photo-scaled.jpg'><img width=\"300\""
                        + " height=\"200\" src=\"" + u + "/photo-300x200.jpg\" class=\"attachment-medium size-medium\""
                        + " alt=\"Alt text\" srcset=\"" + u + "/photo-300x200.jpg 300w, " + u + "/photo-1024x683.jpg"
                        + " 1024w, " + u + "/photo-768x512.jpg 768w, " + u + "/photo-1536x1024.jpg 1536w, " + u
                        + "/photo-2048x1365.jpg 2048w\" sizes=\"(max-width: 300px) 100vw, 300px\" /></a></p>\n"
                        + "Description text.");
        // CC-G94: no stored sizes, smaller than the medium box
        PostId a8 = attachment("Tiny", "2026/11/tiny.jpg", "image/jpeg", 100, 80, "{}", "{}", "");
        u = folder(a8);
        assertThat(render(a8, "Tiny desc"))
                .isEqualTo("<p class=\"attachment\"><a href='" + u + "/tiny.jpg'><img width=\"100\" height=\"80\""
                        + " src=\"" + u + "/tiny.jpg\" class=\"attachment-medium size-medium\" alt=\"\" /></a></p>\n"
                        + "Tiny desc");
        // CC-G95: an empty content leaves the markup and its line feed
        PostId a2 = attachment("Tall", "2026/11/tall.png", "image/png", 800, 1200, A2_SIZES, "{}", "");
        u = folder(a2);
        assertThat(render(a2, ""))
                .isEqualTo("<p class=\"attachment\"><a href='" + u + "/tall.png'><img width=\"200\" height=\"300\""
                        + " src=\"" + u + "/tall-200x300.png\" class=\"attachment-medium size-medium\" alt=\"\""
                        + " srcset=\"" + u + "/tall-200x300.png 200w, " + u + "/tall-683x1024.png 683w, " + u
                        + "/tall-768x1152.png 768w, " + u + "/tall.png 800w\" sizes=\"(max-width: 200px) 100vw,"
                        + " 200px\" /></a></p>\n");
    }

    @Test
    void mediaPagesStartWithTheirPlayer() throws Exception {
        // CC-G96, CC-G97: the players number from the request's counters, for the attachment itself
        PostId a5 = attachment("Song", "2026/11/song.mp3", "audio/mpeg", null, null, "{}", "{}", "");
        String song = folder(a5) + "/song.mp3";
        assertThat(render(a5, "Song desc"))
                .isEqualTo("<audio class=\"wp-audio-shortcode\" id=\"audio-" + a5.value() + "-1\" preload=\"none\""
                        + " style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"" + song
                        + "?_=1\" /><a href=\"" + song + "\">" + song + "</a></audio>\nSong desc");
        PostId a6 = attachment(
                "Clip", "2026/11/clip.mp4", "video/mp4", null, null, "{}", "{\"width\": 1920, \"height\": 1080}", "");
        String clip = folder(a6) + "/clip.mp4";
        assertThat(render(a6, "Clip desc"))
                .isEqualTo("<div style=\"width: 1920px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\""
                        + " id=\"video-" + a6.value() + "-1\" width=\"1920\" height=\"1080\" preload=\"metadata\""
                        + " controls=\"controls\"><source type=\"video/mp4\" src=\"" + clip + "?_=1\" /><a href=\""
                        + clip + "\">" + clip + "</a></video></div>\nClip desc");
    }

    @Test
    void aVideoWithAFeaturedImageShowsItAsThePoster() throws Exception {
        PostId cover = attachment("Cover", "2026/11/cover.jpg", "image/jpeg", 100, 80, "{}", "{}", "");
        PostId video = attachment(
                "V", "2026/11/v.mp4", "video/mp4", null, null, "{}", "{\"width\": 640, \"height\": 360}", "");
        Jdbc.update(
                dataSource,
                "update qw_post set meta = " + TestDb.json() + " where id = ?",
                "{\"_thumbnail_id\": [\"" + cover.value() + "\"]}",
                video.value());
        assertThat(render(video, ""))
                .contains(" width=\"640\" height=\"360\" poster=\"" + folder(cover) + "/cover.jpg\" ");
    }

    @Test
    void otherFilesLinkTheirTitle() throws Exception {
        // CC-G98
        PostId a9 = attachment("A PDF", "2026/11/doc.pdf", "application/pdf", null, null, "{}", "{}", "");
        assertThat(render(a9, "PDF desc"))
                .isEqualTo("<p class=\"attachment\"><a href='" + folder(a9) + "/doc.pdf'>A PDF</a></p>\nPDF desc");
        // a blank title gives the escaped file name without its last extension
        PostId blank = attachment("  ", "2026/11/a&b.tar.gz", "application/gzip", null, null, "{}", "{}", "");
        assertThat(render(blank, "x"))
                .isEqualTo("<p class=\"attachment\"><a href='" + folder(blank)
                        + "/a&#038;b.tar.gz'>a&amp;b.tar</a></p>\nx");
    }

    @Test
    void otherPostsAndNoPostAreLeftAlone() throws Exception {
        // CC-G99, CC-G100
        PostId post = TestData.post(dataSource, TestData.MAIN, "post", "publish", "plain", "Plain");
        assertThat(render(
                        Optional.of(
                                new RenderPost(post, "post", "publish", Optional.empty(), "Plain", "", "", Map.of())),
                        "Plain"))
                .isEqualTo("Plain");
        assertThat(render(Optional.empty(), "x")).isEqualTo("x");
        // an attachment post without a media row shows its title linked to its guid (php: WordPress 7.1.3's
        // prepend_attachment of such a post gives <p class="attachment"><a href='<guid>'>Rowless</a></p> and a line
        // feed)
        PostId rowless = TestData.post(dataSource, TestData.MAIN, "attachment", "inherit", "rowless", "Rowless");
        String guid = Jdbc.strings(dataSource, "select guid from qw_post where id = ?", rowless.value())
                .get(0);
        // the test's guid has no scheme: esc_url writes http:// in front of it, as WordPress's does
        assertThat(render(rowless, "x"))
                .isEqualTo("<p class=\"attachment\"><a href='http://" + guid + "'>Rowless</a></p>\nx");
    }

    @Test
    void aSiteWithoutMediaIsLeftAlone() throws Exception {
        PostId a9 = attachment("A PDF", "2026/11/doc.pdf", "application/pdf", null, null, "{}", "{}", "");
        TestData.siteOption(dataSource, TestData.MAIN, "qw_features", "{\"media\": false}");
        try {
            assertThat(render(a9, "x")).isEqualTo("x");
        } finally {
            Jdbc.update(
                    dataSource,
                    "delete from qw_option where site_id = ? and name = 'qw_features'",
                    TestData.MAIN.value());
        }
    }

    /** An attachment of the main site with its media row, written past the service. */
    private PostId attachment(
            String title,
            String key,
            String mime,
            Integer width,
            Integer height,
            String sizes,
            String extra,
            String alt) {
        PostId post =
                TestData.post(dataSource, TestData.MAIN, "attachment", "inherit", "a-" + System.nanoTime(), title);
        Jdbc.update(
                dataSource,
                "insert into qw_media (post_id, site_id, storage_key, mime_type, file_size, width, height, sizes,"
                        + " image_meta, extra, alt_text, processing, stored_bytes, version) values (?, ?, ?, ?, 1000, "
                        + width + ", " + height + ", " + TestDb.json() + ", null, " + TestDb.json()
                        + ", ?, 'done', 1000, 0)",
                post.value(),
                TestData.MAIN.value(),
                key,
                mime,
                sizes,
                extra,
                alt);
        return post;
    }

    /** The storage's URL of the folder holding the attachment's file. */
    private String folder(PostId attachment) throws Exception {
        String url = Identities.onSite(TestData.MAIN, Identities.anonymous(), () -> media.read(attachment))
                .orElseThrow()
                .url();
        return url.substring(0, url.lastIndexOf('/'));
    }

    private String render(PostId attachment, String content) throws Exception {
        return render(
                Optional.of(new RenderPost(
                        attachment, "attachment", "inherit", Optional.empty(), content, "", "", Map.of())),
                content);
    }

    /** The chain made of the media module's {@code prepend_attachment} alone, in one request as an anonymous visitor. */
    private String render(Optional<RenderPost> post, String content) throws Exception {
        List<ContentFilter> chain = Filters.ordered(handles).stream()
                .filter(filter -> filter.getClass().getSimpleName().startsWith("PrependAttachmentFilter"))
                .toList();
        assertThat(chain).hasSize(1);
        Rendering rendering = new Rendering(TestData.MAIN, post);
        return Identities.onSite(
                TestData.MAIN,
                Identities.anonymous(),
                () -> Filters.apply(chain, content, (filter, value) -> filter.apply(value, rendering)));
    }
}
