package org.quarkword.media.markup;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.media.MediaSize;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Processing;
import org.quarkword.posts.PostSnapshot;

/** An attachment snapshot read as the markup needs it. */
class AttachmentDataTest {

    private static final String BASE = "http://example.org/wp-content/uploads";

    private static PostSnapshot post() {
        Instant at = Instant.parse("2026-11-11T10:00:00Z");
        return new PostSnapshot(
                PostId.of(9),
                SiteId.of(1),
                "attachment",
                "inherit",
                "photo",
                "Photo",
                "",
                "",
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.of(at),
                at,
                at,
                "open",
                "closed",
                "",
                false,
                "http://example.org/photo",
                Map.of(),
                0);
    }

    /** A1 of the content-chain fixtures (three of its sizes), stored under {@code base}. */
    private static MediaSnapshot a1(Processing processing, String base, String query) {
        Map<String, MediaSize> sizes = new LinkedHashMap<>();
        sizes.put("medium", new MediaSize("photo-300x200.jpg", 300, 200, "image/jpeg", 1));
        sizes.put("large", new MediaSize("photo-1024x683.jpg", 1024, 683, "image/jpeg", 1));
        sizes.put("thumbnail", new MediaSize("photo-150x150.jpg", 150, 150, "image/jpeg", 1));
        Map<String, String> urls = new LinkedHashMap<>();
        sizes.forEach((name, size) -> urls.put(name, base + "/2026/11/" + size.file() + query));
        return new MediaSnapshot(
                post(),
                "image/jpeg",
                "2026/11/photo-scaled.jpg",
                "2026/11/photo-scaled.jpg",
                Optional.of("photo.jpg"),
                10,
                OptionalInt.of(2560),
                OptionalInt.of(1707),
                sizes,
                Optional.empty(),
                JsonNodeFactory.instance.objectNode(),
                "Alt text",
                processing,
                base + "/2026/11/photo-scaled.jpg" + query,
                urls);
    }

    @Test
    void theMetadataGivesTheFileTheSizesInStoredOrderAndTheUploadsFolder() {
        MediaSnapshot snapshot = a1(Processing.DONE, BASE, "");
        AttachmentData a = AttachmentData.of(snapshot, snapshot.url(), false);
        assertThat(a.id()).isEqualTo(9);
        assertThat(a.title()).isEqualTo("Photo");
        assertThat(a.alt()).isEqualTo("Alt text");
        assertThat(a.fileName()).isEqualTo("photo-scaled.jpg");
        assertThat(a.file()).isEqualTo("2026/11/photo-scaled.jpg");
        assertThat(a.uploadBaseUrl()).isEqualTo(BASE);
        assertThat(a.originalImage()).contains("photo.jpg");
        assertThat(a.width()).hasValue(2560);
        assertThat(a.sizes()).extracting(AttachmentData.Size::name).containsExactly("medium", "large", "thumbnail");
        assertThat(a.sizes().get(1).url()).isEqualTo(BASE + "/2026/11/photo-1024x683.jpg");
        assertThat(a.poster()).isEmpty();
        assertThat(a.withPoster("http://example.org/c.jpg").poster()).isEqualTo("http://example.org/c.jpg");
        assertThat(ImageSrcset.srcset(a, BASE + "/2026/11/photo-1024x683.jpg", 1024, 683))
                .contains(BASE + "/2026/11/photo-1024x683.jpg 1024w, " + BASE + "/2026/11/photo-300x200.jpg 300w");
    }

    @Test
    void aSecureRequestReadsHttpsUrls() {
        // CC-G214: on an https request the srcset is the same list with https://
        MediaSnapshot snapshot = a1(Processing.DONE, BASE, "");
        String https = "https://example.org/wp-content/uploads";
        AttachmentData a = AttachmentData.of(snapshot, https + "/2026/11/photo-scaled.jpg", true);
        assertThat(a.uploadBaseUrl()).isEqualTo(https);
        assertThat(ImageSrcset.srcset(a, https + "/2026/11/photo-300x200.jpg", 300, 200))
                .contains(https + "/2026/11/photo-300x200.jpg 300w, " + https + "/2026/11/photo-1024x683.jpg 1024w");
    }

    @Test
    void withoutMetadataThereAreNoDimensionsAndNoSizes() {
        for (Processing processing : new Processing[] {Processing.PENDING, Processing.FAILED}) {
            MediaSnapshot snapshot = a1(processing, BASE, "");
            AttachmentData a = AttachmentData.of(snapshot, snapshot.url(), false);
            assertThat(a.width()).isEmpty();
            assertThat(a.sizes()).isEmpty();
            assertThat(a.file()).isEmpty();
        }
    }

    @Test
    void signedUrlsHaveNoUploadsFolder() {
        MediaSnapshot snapshot = a1(Processing.DONE, "https://bucket.s3.test/p", "?X-Amz-Signature=s");
        AttachmentData a = AttachmentData.of(snapshot, snapshot.url(), true);
        assertThat(a.uploadBaseUrl()).isEmpty();
        assertThat(ImageSrcset.srcset(a, snapshot.url("medium"), 300, 200))
                .contains("https://bucket.s3.test/p/2026/11/photo-300x200.jpg?X-Amz-Signature=s 300w,"
                        + " https://bucket.s3.test/p/2026/11/photo-1024x683.jpg?X-Amz-Signature=s 1024w");
    }
}
