package org.quarkword.media.markup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.media.markup.AttachmentData.Size;

/**
 * An attachment as a secure request shows it, recorded with php on WordPress 7.1.3 (an image of 1200x800 with a
 * 300x200 medium size under example.org's uploads folder, rendered over HTTPS): the file and size URLs always switch to
 * https, the srcset's uploads folder only when its host is exactly the request's host ({@code HTTP_HOST}
 * {@code example.org}; {@code other.test} and {@code example.org:8443} keep {@code http}).
 */
class AttachmentDataHttpsTest {

    private static final String BASE = "http://example.org/wp-content/uploads";

    private static AttachmentData image() {
        return new AttachmentData(
                5,
                "image/jpeg",
                BASE + "/2026/11/a.jpg",
                "img",
                "a.jpg",
                "",
                OptionalInt.of(1200),
                OptionalInt.of(800),
                List.of(new Size("medium", "a-300x200.jpg", 300, 200, "image/jpeg", BASE + "/2026/11/a-300x200.jpg")),
                "2026/11/a.jpg",
                BASE,
                Optional.empty(),
                "");
    }

    private static String srcset(AttachmentData a) {
        return ImageSrcset.srcset(a, "http://example.org/wp-content/uploads/2026/11/a.jpg", 1200, 800)
                .orElseThrow();
    }

    @Test
    void theSrcsetSwitchesOnlyForTheRequestsOwnHost() {
        AttachmentData same = image().withHttps(Optional.of("example.org"));
        assertThat(srcset(same))
                .isEqualTo("https://example.org/wp-content/uploads/2026/11/a.jpg 1200w,"
                        + " https://example.org/wp-content/uploads/2026/11/a-300x200.jpg 300w");
        for (String other : List.of("other.test", "example.org:8443")) {
            AttachmentData kept = image().withHttps(Optional.of(other));
            assertThat(srcset(kept))
                    .as(other)
                    .isEqualTo("http://example.org/wp-content/uploads/2026/11/a.jpg 1200w,"
                            + " http://example.org/wp-content/uploads/2026/11/a-300x200.jpg 300w");
            assertThat(kept.fileUrl()).isEqualTo("https://example.org/wp-content/uploads/2026/11/a.jpg");
            assertThat(kept.size("medium").orElseThrow().url())
                    .isEqualTo("https://example.org/wp-content/uploads/2026/11/a-300x200.jpg");
        }
        assertThat(srcset(image().withHttps(Optional.empty()))).startsWith("http://example.org/");
    }
}
