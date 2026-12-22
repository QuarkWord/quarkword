package org.quarkword.media.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.RemovedFilters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;

/**
 * The media module's {@code prepend_attachment} content filter once a request takes it off, as WordPress's template
 * loader does when an attachment template wins, on both databases: through a chain made of that filter alone, the
 * attachment's markup and a line feed go in front of its content, and nothing does for the rest of a request that
 * removed the callback; the next request has it again, and outside a request nothing is removed and nothing throws.
 * The attachment is WordPress's fixture image ({@code sunset.png}, 1200 by 800, its sizes in WordPress's generation
 * order); {@code U} is the storage's folder URL.
 */
class PrependAttachmentRemovedDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = MediaApp.with(PrependAttachmentRemovedDbTest.class);

    private static final String SIZES = "{\"medium\": {\"file\": \"sunset-300x200.png\", \"width\": 300, \"height\":"
            + " 200, \"mime-type\": \"image/png\", \"filesize\": 1000}, \"large\": {\"file\": \"sunset-1024x683.png\","
            + " \"width\": 1024, \"height\": 683, \"mime-type\": \"image/png\", \"filesize\": 1000}, \"thumbnail\":"
            + " {\"file\": \"sunset-150x150.png\", \"width\": 150, \"height\": 150, \"mime-type\": \"image/png\","
            + " \"filesize\": 1000}, \"medium_large\": {\"file\": \"sunset-768x512.png\", \"width\": 768, \"height\":"
            + " 512, \"mime-type\": \"image/png\", \"filesize\": 1000}}";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Media media;

    @Inject
    RemovedFilters removed;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    record Rendering(SiteId site, Optional<RenderPost> post) implements RenderContext {}

    @Test
    void aRemovedCallbackLeavesTheContentAloneForTheRestOfTheRequest() throws Exception {
        PostId sunset = attachment();
        String u = folder(sunset);
        String markup = "<p class=\"attachment\"><a href='" + u + "/sunset.png'><img width=\"300\" height=\"200\""
                + " src=\"" + u + "/sunset-300x200.png\" class=\"attachment-medium size-medium\" alt=\"A sunset\""
                + " srcset=\"" + u + "/sunset-300x200.png 300w, " + u + "/sunset-1024x683.png 1024w, " + u
                + "/sunset-768x512.png 768w, " + u + "/sunset.png 1200w\" sizes=\"(max-width: 300px) 100vw, 300px\""
                + " /></a></p>\n";
        assertThat(inRequest(sunset, false)).isEqualTo(markup);
        assertThat(inRequest(sunset, true)).isEmpty();
        // a removal lasts only for its own request
        assertThat(inRequest(sunset, false)).isEqualTo(markup);
    }

    @Test
    void outsideARequestNothingIsRemoved() throws Exception {
        Boolean answer = CompletableFuture.supplyAsync(() -> {
                    assertThat(Arc.container().requestContext().isActive()).isFalse();
                    removed.remove("prepend_attachment");
                    removed.remove(null);
                    return removed.removed("prepend_attachment") || removed.removed(null);
                })
                .get();
        assertThat(answer).isFalse();
    }

    /** The chain's output for the attachment's empty content, in one request that first removes the callback. */
    private String inRequest(PostId attachment, boolean remove) throws Exception {
        List<ContentFilter> chain = Filters.ordered(handles).stream()
                .filter(filter -> filter.getClass().getSimpleName().startsWith("PrependAttachmentFilter"))
                .toList();
        assertThat(chain).hasSize(1);
        Rendering rendering = new Rendering(
                TestData.MAIN,
                Optional.of(
                        new RenderPost(attachment, "attachment", "inherit", Optional.empty(), "", "", "", Map.of())));
        // a thread of its own, so the site scope starts and ends a request context of its own
        try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
            return CompletableFuture.supplyAsync(
                            () -> {
                                try {
                                    return Identities.onSite(TestData.MAIN, Identities.anonymous(), () -> {
                                        if (remove) {
                                            removed.remove("prepend_attachment");
                                            assertThat(removed.removed("prepend_attachment"))
                                                    .isTrue();
                                        }
                                        return Filters.apply(
                                                chain, "", (filter, value) -> filter.apply(value, rendering));
                                    });
                                } catch (Exception e) {
                                    throw new IllegalStateException(e);
                                }
                            },
                            thread)
                    .get();
        }
    }

    /** WordPress's fixture image as an attachment of the main site with its media row, written past the service. */
    private PostId attachment() {
        PostId post =
                TestData.post(dataSource, TestData.MAIN, "attachment", "inherit", "a-" + System.nanoTime(), "Sunset");
        Jdbc.update(
                dataSource,
                "insert into qw_media (post_id, site_id, storage_key, mime_type, file_size, width, height, sizes,"
                        + " image_meta, extra, alt_text, processing, stored_bytes, version) values (?, ?, ?,"
                        + " 'image/png', 1000, 1200, 800, " + TestDb.json() + ", null, " + TestDb.json()
                        + ", 'A sunset', 'done', 1000, 0)",
                post.value(),
                TestData.MAIN.value(),
                "2026/01/sunset.png",
                SIZES,
                "{}");
        return post;
    }

    /** The storage's URL of the folder holding the attachment's file. */
    private String folder(PostId attachment) throws Exception {
        String url = Identities.onSite(TestData.MAIN, Identities.anonymous(), () -> media.read(attachment))
                .orElseThrow()
                .url();
        return url.substring(0, url.lastIndexOf('/'));
    }
}
