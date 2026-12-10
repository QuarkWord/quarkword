package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The gallery of attached media under a lowered block query limit: {@code quarkword.blocks.max-query-items} below
 * WordPress's 100 bounds the images it reads and shows (a difference from WordPress, in the module's README).
 */
class GalleryCapDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(GalleryCapDbTest.class, CoreRenders.class)
            .overrideConfigKey("quarkword.blocks.max-query-items", "2");

    @Inject
    BlockRendering rendering;

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Test
    void aLowerItemLimitBoundsTheImages() throws Exception {
        PostSnapshot page = system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title("Capped host")
                .build()));
        MediaSnapshot[] images = new MediaSnapshot[3];
        for (int i = 0; i < images.length; i++) {
            images[i] = jpeg("capped-" + i + ".jpg", page.id(), LocalDateTime.of(2026, 4, 1 + i, 10, 0));
        }
        RenderPost post = new RenderPost(page.id(), "page", "publish", Optional.empty(), "", "", "", Map.of());
        String html = CoreRenders.doBlocks(
                        rendering,
                        "<!-- wp:gallery {\"dynamicContent\":{\"source\":\"core/attached-media\"}} /-->",
                        Optional.of(post))
                .html();
        // newest first, two of the three
        assertThat(html).contains(images[2].url(), images[1].url()).doesNotContain(images[0].url());
        assertThat(html.split("<img ", -1)).hasSize(3);
    }

    private MediaSnapshot jpeg(String name, PostId parent, LocalDateTime date) throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "capped", ".jpg");
        try {
            ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile());
            Upload upload = Upload.builder(name, file)
                    .declaredType("image/jpeg")
                    .generateSubSizes(false)
                    .parent(parent)
                    .date(date)
                    .build();
            return system.call(() -> media.upload(upload));
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
