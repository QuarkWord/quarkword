package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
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
 * The lightbox's facts of the attachment an image names, over attachments stored on the database. The values are
 * WordPress 7.1.3's for the same markup and an attachment of the same kind and size (an image of 1200x800 without
 * generated sizes, a PDF, a page), each render in a fresh process; the URLs are this site's.
 */
class LightboxDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            LightboxDbTest.class, CoreRenders.class, LightboxTest.class, ImageTest.class, Bounded.class, Jdbc.class);

    @Inject
    BlockRendering rendering;

    @Inject
    Media media;

    @Inject
    RenderMedia renderMedia;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope sites;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** A lightbox image naming {@code id} (JSON) with the more attribute members {@code more}. */
    private static String lightbox(String id, String more) {
        return ImageTest.image(
                "\"id\":" + id + ",\"linkDestination\":\"none\"," + LightboxTest.ON + more,
                "<figure class=\"wp-block-image\"><img src=\"http://example.org/saved.jpg\" alt=\"Saved\"/></figure>");
    }

    /** The only image's lightbox state of {@code rendered}. */
    private static JsonNode entry(Rendered rendered) {
        ObjectNode state = rendered.interactivityState().get("core/image");
        assertThat(state).as("the core/image state of %s", rendered.html()).isNotNull();
        JsonNode metadata = state.get("metadata");
        assertThat(metadata.size()).isEqualTo(1);
        return metadata.elements().next();
    }

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    /** The facts WordPress writes for an image naming no attachment. */
    private static void assertMissing(String label, JsonNode entry) {
        assertThat(entry.get("uploadedSrc").asText()).as(label).isEqualTo("false");
        assertThat(entry.get("uploadedSrc").isBoolean()).as(label).isTrue();
        assertThat(entry.get("lightboxSrcset").isBoolean()).as(label).isTrue();
        assertThat(entry.get("targetWidth").asText()).as(label).isEqualTo("none");
        assertThat(entry.get("targetHeight").asText()).as(label).isEqualTo("none");
    }

    @Test
    void attachmentFactsFromTheAttachment() throws Exception {
        MediaSnapshot image = jpeg("img-a.jpg", 1200, 800);
        long id = image.post().id().value();
        JsonNode entry = entry(render(lightbox(Long.toString(id), ",\"scale\":\"cover\"")));
        assertThat(entry.get("uploadedSrc").asText()).isEqualTo(image.url());
        // no generated sizes: no srcset
        assertThat(entry.get("lightboxSrcset").isBoolean()).isTrue();
        assertThat(entry.get("lightboxSrcset").booleanValue()).isFalse();
        assertThat(entry.get("targetWidth").intValue()).isEqualTo(1200);
        assertThat(entry.get("targetHeight").intValue()).isEqualTo(800);
        // the alt is the saved img's, not the attachment's; the scale is the saved one
        assertThat(entry.get("alt").asText()).isEqualTo("Saved");
        assertThat(entry.get("customAriaLabel").asText()).isEqualTo("Enlarged image: Saved");
        assertThat(entry.get("scaleAttr").asText()).isEqualTo("cover");
        assertThat(entry(render(lightbox(Long.toString(id), "")))
                        .get("scaleAttr")
                        .booleanValue())
                .isFalse();
        // the id as a text of digits names it too
        assertThat(entry(render(lightbox("\"" + id + "\"", "")))
                        .get("uploadedSrc")
                        .asText())
                .isEqualTo(image.url());

        // a document's URL, without dimensions or sizes
        MediaSnapshot pdf = upload("doc.pdf", MediaFixtures.pdf(), "application/pdf");
        JsonNode document = entry(render(lightbox(Long.toString(pdf.post().id().value()), "")));
        assertThat(document.get("uploadedSrc").asText()).isEqualTo(pdf.url());
        assertThat(document.get("targetWidth").asText()).isEqualTo("none");
        assertThat(document.get("targetHeight").asText()).isEqualTo("none");
        assertThat(document.get("lightboxSrcset").booleanValue()).isFalse();

        // a post that is no attachment, and a deleted attachment, name nothing
        PostSnapshot page = system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title("Not an attachment")
                .build()));
        assertMissing("a page", entry(render(lightbox(Long.toString(page.id().value()), ""))));
        long deleted = jpeg("deleted.jpg", 300, 200).post().id().value();
        system.call(() -> media.delete(PostId.of(deleted)));
        assertMissing("a deleted attachment", entry(render(lightbox(Long.toString(deleted), ""))));
    }

    @Test
    void srcsetOfAnImageWithGeneratedSizes() throws Exception {
        MediaSnapshot image = jpeg("sized.jpg", 1200, 800, true);
        long id = image.post().id().value();
        // read in a request, as the renderer reads it
        String expected = CoreRenders.inRequest(scope -> {
                    AttachmentView view = renderMedia.attachment(id).orElseThrow();
                    return view.srcset(image.url(), 1200, 800).orElse("");
                })
                .html();
        assertThat(expected).isNotEmpty();
        JsonNode entry = entry(render(lightbox(Long.toString(id), "")));
        assertThat(entry.get("lightboxSrcset").asText()).isEqualTo(expected);
        assertThat(entry.get("targetWidth").intValue()).isEqualTo(1200);
        assertThat(entry.get("targetHeight").intValue()).isEqualTo(800);
    }

    @Test
    void attachmentOfAnotherSiteCountsAsMissing() throws Exception {
        SiteId other = otherSite();
        Path file = Files.createTempFile(Path.of("target"), "lightbox", ".jpg");
        MediaSnapshot elsewhere;
        try {
            ImageIO.write(new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile());
            elsewhere = sites.call(
                    other,
                    () -> system.call(() -> media.store(Upload.builder("elsewhere.jpg", file)
                            .declaredType("image/jpeg")
                            .build())));
        } finally {
            Files.deleteIfExists(file);
        }
        long id = elsewhere.post().id().value();
        String markup = lightbox(Long.toString(id), "");
        // on its own site the image names it, so this site's missing state is the site filter's doing
        String own = sites.call(
                other,
                () -> ScopeAccess.run(() -> {
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return ScopeAccess.current()
                            .interactivity()
                            .allState()
                            .get("core/image")
                            .get("metadata")
                            .elements()
                            .next()
                            .get("uploadedSrc")
                            .asText();
                }));
        assertThat(own).isEqualTo(elsewhere.url());

        Rendered rendered = render(markup);
        assertMissing("an attachment of another site", entry(rendered));
        String everything = rendered.html()
                + rendered.interactivityState()
                + rendered.interactivityConfig()
                + rendered.footer()
                + rendered.supportCss();
        assertThat(everything).doesNotContain(elsewhere.url()).doesNotContain("elsewhere");
    }

    @Test
    void idsThatAreNoIdNameNothing() throws Exception {
        long id = jpeg("junk.jpg", 1200, 800).post().id().value();
        // QuarkWord differs here: WordPress reads the id with PHP's (int), so these name the attachment, and 0, a
        // text without digits and false name the page's own attachment on an attachment page
        Map<String, String> junk = Map.of(
                "a fraction", id + ".5",
                "digits and letters", "\"" + id + "abc\"",
                "a leading space", "\" " + id + "\"",
                "true", "true",
                "a list", "[" + id + "]");
        junk.forEach((label, json) -> assertMissing(label, entry(render(lightbox(json, "")))));
        RenderPost attachmentPage =
                new RenderPost(PostId.of(id), "attachment", "inherit", Optional.empty(), "", "", "", Map.of());
        for (String json : new String[] {"0", "\"abc\"", "false", "\"\""}) {
            assertMissing(
                    json + " on the attachment's page",
                    entry(CoreRenders.doBlocks(rendering, lightbox(json, ""), Optional.of(attachmentPage))));
        }
    }

    private MediaSnapshot jpeg(String name, int width, int height) throws Exception {
        return jpeg(name, width, height, false);
    }

    private MediaSnapshot jpeg(String name, int width, int height, boolean sizes) throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "lightbox", ".jpg");
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile());
            return system.call(() -> media.upload(Upload.builder(name, file)
                    .declaredType("image/jpeg")
                    .generateSubSizes(sizes)
                    .build()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private MediaSnapshot upload(String name, byte[] content, String type) throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "lightbox", name.substring(name.lastIndexOf('.')));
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

    /** A second site of the network. */
    private SiteId otherSite() {
        String domain = "lightbox-" + UUID.randomUUID() + ".test";
        assertThat(Jdbc.update(
                        dataSource, "insert into qw_site (domain, path, name) values (?, '/', 'second')", domain))
                .isEqualTo(1);
        return SiteId.of(Long.parseLong(Jdbc.firstRow(dataSource, "select id from qw_site where domain = ?", domain)
                .get(0)));
    }
}
