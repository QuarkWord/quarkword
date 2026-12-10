package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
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
 * The video block over attachments stored on the database: WordPress 7.1.3's dimensions and aspect ratio on the first
 * {@code video} tag when the block names an attachment of the site whose metadata has both dimensions, and the saved
 * content in every other case. The values are WordPress's for the same markup and an attachment of the same size, each
 * render in a fresh process.
 */
class VideoDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(VideoDbTest.class, CoreRenders.class, FileVideoTest.class, Bounded.class, Jdbc.class);

    private static final int ELEMENTS = 100_000;

    @Inject
    BlockRendering rendering;

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope sites;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private String html(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty()).html();
    }

    private static String video(long id, String tag) {
        return FileVideoTest.video("{\"id\":" + id + "}", tag);
    }

    private static String figure(String tag) {
        return "<figure class=\"wp-block-video\">" + tag + "</figure>";
    }

    @Test
    void dimensionsFromTheAttachment() throws Exception {
        long clip = mp4("clip.mp4", 640, 360).post().id().value();
        String ratio = "height=\"360\" style=\"aspect-ratio: 640 / 360;\" width=\"640\"";
        assertThat(html(video(clip, "<video controls src=\"x\"></video>")))
                .isEqualTo(figure("<video " + ratio + " controls src=\"x\"></video>"));

        Map<String, String> tags = new LinkedHashMap<>();
        // a saved style follows the ratio; one without a value, or empty, adds nothing, and "0" is kept
        tags.put(
                "<video controls style=\"width:50%\" src=\"x\"></video>",
                "<video height=\"360\" width=\"640\" controls style=\"aspect-ratio: 640 / 360;width:50%\" src=\"x\">"
                        + "</video>");
        tags.put(
                "<video style controls></video>",
                "<video height=\"360\" width=\"640\" style=\"aspect-ratio: 640 / 360;\" controls></video>");
        tags.put(
                "<video style=\"\" controls></video>",
                "<video height=\"360\" width=\"640\" style=\"aspect-ratio: 640 / 360;\" controls></video>");
        tags.put(
                "<video style=\"0\"></video>",
                "<video height=\"360\" width=\"640\" style=\"aspect-ratio: 640 / 360;0\"></video>");
        tags.put(
                "<video STYLE=\"width:1px\"></video>",
                "<video height=\"360\" width=\"640\" style=\"aspect-ratio: 640 / 360;width:1px\"></video>");
        tags.put(
                "<video style=\"a&amp;b&quot;\"></video>",
                "<video height=\"360\" width=\"640\" style=\"aspect-ratio: 640 / 360;a&amp;b&quot;\"></video>");
        // saved dimensions are replaced where they are
        tags.put(
                "<video width=\"10\" height=\"20\" controls></video>",
                "<video style=\"aspect-ratio: 640 / 360;\" width=\"640\" height=\"360\" controls></video>");
        // only the first video changes; a comment holding <video before it is not one
        tags.put(
                "<video src=a></video><video src=b></video>",
                "<video " + ratio + " src=a></video><video src=b></video>");
        tags.put("<!-- <video --><video src=b></video>", "<!-- <video --><video " + ratio + " src=b></video>");
        // an upper-case tag counts once the lower-case text is anywhere in the content
        tags.put(
                "<video-x></video-x><VIDEO src=\"x\"></VIDEO>",
                "<video-x></video-x><VIDEO " + ratio + " src=\"x\"></VIDEO>");
        tags.put(
                "<VIDEO src=\"x\"></VIDEO><p>&lt;video</p><!-- <video -->",
                "<VIDEO " + ratio + " src=\"x\"></VIDEO><p>&lt;video</p><!-- <video -->");
        tags.forEach(
                (tag, expected) -> assertThat(html(video(clip, tag))).as(tag).isEqualTo(figure(expected)));

        // an image attachment's dimensions count too: only the post type is checked
        long image = jpeg("still.jpg", 300, 200).post().id().value();
        assertThat(html(video(image, "<video controls src=\"x\"></video>")))
                .isEqualTo(figure("<video height=\"200\" style=\"aspect-ratio: 300 / 200;\" width=\"300\" controls"
                        + " src=\"x\"></video>"));
    }

    @Test
    void noDimensionsWhenNotAPositiveIntOrNotAnAttachment() throws Exception {
        MediaSnapshot clip = mp4("unchanged.mp4", 640, 360);
        long id = clip.post().id().value();
        String tag = "<video controls src=\"x\"></video>";
        Map<String, String> unchanged = new LinkedHashMap<>();
        // the id as text is dropped by the block's schema; a float is no PHP int
        unchanged.put("a string id", FileVideoTest.video("{\"id\":\"" + id + "\"}", tag));
        unchanged.put("a float id", FileVideoTest.video("{\"id\":" + id + ".0}", tag));
        // no lower-case <video in the content
        unchanged.put("an upper-case tag only", video(id, "<VIDEO controls src=\"x\"></VIDEO>"));
        // the text is there, but no video tag
        unchanged.put("the text only", video(id, "<p>&lt;video</p><!-- <video --><span></span>"));
        unchanged.put("an unclosed tag", video(id, "<video"));

        PostSnapshot page = system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title("Not an attachment")
                .build()));
        unchanged.put("a page", video(page.id().value(), tag));

        long pdf = upload("doc.pdf", MediaFixtures.pdf(), "application/pdf")
                .post()
                .id()
                .value();
        unchanged.put("a document without dimensions", video(pdf, tag));

        long deleted = mp4("deleted.mp4", 320, 240).post().id().value();
        system.call(() -> media.delete(PostId.of(deleted)));
        unchanged.put("a deleted attachment", video(deleted, tag));

        unchanged.put("an attachment of another site", video(attachmentOfAnotherSite(clip), tag));

        unchanged.forEach((label, markup) -> {
            String saved = markup.substring(markup.indexOf("-->") + 3, markup.lastIndexOf("<!--"));
            assertThat(html(markup)).as(label).isEqualTo(saved);
        });
    }

    @Test
    void aHundredThousandTagsBeforeTheVideo() throws Exception {
        long clip = mp4("deep.mp4", 640, 360).post().id().value();
        String before = "<span>".repeat(ELEMENTS);
        String markup = video(clip, before + "<video src=\"x\"></video>");
        String html = Bounded.bounded(
                "a video after a hundred thousand tags",
                markup.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
        assertThat(html)
                .isEqualTo(figure(before
                        + "<video height=\"360\" style=\"aspect-ratio: 640 / 360;\" width=\"640\" src=\"x\"></video>"));
        // a megabyte style is kept after the ratio
        String style = "a".repeat(1 << 20);
        String styled = video(clip, "<video style=\"" + style + "\"></video>");
        assertThat(Bounded.bounded(
                        "a megabyte saved style",
                        styled.length(),
                        () -> CoreRenders.doBlocksOnThisThread(rendering, styled)))
                .isEqualTo(figure("<video height=\"360\" width=\"640\" style=\"aspect-ratio: 640 / 360;" + style
                        + "\"></video>"));
    }

    private MediaSnapshot mp4(String name, int width, int height) throws Exception {
        return upload(name, MediaFixtures.mp4(width, height, 1), "video/mp4");
    }

    private MediaSnapshot jpeg(String name, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "video", ".jpg");
        try {
            ImageIO.write(image, "jpg", file.toFile());
            return system.call(() -> media.upload(Upload.builder(name, file)
                    .declaredType("image/jpeg")
                    .generateSubSizes(false)
                    .build()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private MediaSnapshot upload(String name, byte[] content, String type) throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "video", name.substring(name.lastIndexOf('.')));
        try {
            Files.write(file, content);
            return system.call(() -> media.upload(Upload.builder(name, file)
                    .declaredType(type)
                    .generateSubSizes(false)
                    .build()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /**
     * A video of a second site of the network, stored there, whose media row then holds what {@code model}'s
     * processed row holds (its dimensions among them): processing runs outside a transaction, and work for another
     * site runs inside one.
     */
    private long attachmentOfAnotherSite(MediaSnapshot model) throws Exception {
        SiteId other = otherSite();
        Path file = Files.createTempFile(Path.of("target"), "video", ".mp4");
        long id;
        try {
            Files.write(file, MediaFixtures.mp4(640, 360, 1));
            id = sites.call(
                            other,
                            () -> system.call(() -> media.store(Upload.builder("elsewhere.mp4", file)
                                    .declaredType("video/mp4")
                                    .build())))
                    .post()
                    .id()
                    .value();
        } finally {
            Files.deleteIfExists(file);
        }
        List<String> row = Jdbc.firstRow(
                dataSource,
                "select processing, extra from qw_media where post_id = ?",
                model.post().id().value());
        assertThat(row).hasSize(2);
        String processing = row.get(0);
        String extra = row.get(1);
        assertThat(extra).contains("\"width\"");
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_media set processing = ?, extra = " + json + " where post_id = ?",
                        processing,
                        extra,
                        id))
                .isEqualTo(1);
        // on its own site the row gives the dimensions, so this site's saved content is the site filter's doing
        String markup = video(id, "<video src=\"x\"></video>");
        String own = sites.call(
                other,
                () -> ScopeAccess.run(() -> {
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                }));
        assertThat(own)
                .isEqualTo(figure("<video height=\"360\" style=\"aspect-ratio: 640 / 360;\" width=\"640\" src=\"x\">"
                        + "</video>"));
        return id;
    }

    /** A second site of the network. */
    private SiteId otherSite() {
        String domain = "video-" + UUID.randomUUID() + ".test";
        assertThat(Jdbc.update(
                        dataSource, "insert into qw_site (domain, path, name) values (?, '/', 'second')", domain))
                .isEqualTo(1);
        return SiteId.of(Long.parseLong(Jdbc.firstRow(dataSource, "select id from qw_site where domain = ?", domain)
                .get(0)));
    }
}
