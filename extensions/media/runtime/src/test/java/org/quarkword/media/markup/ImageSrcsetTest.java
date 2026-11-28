package org.quarkword.media.markup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.media.markup.AttachmentData.Size;

/**
 * wp_calculate_image_srcset, wp_calculate_image_sizes, wp_image_matches_ratio, wp_constrain_dimensions and
 * wp_image_src_get_dimensions, with the attachment metadata of the content-chain document's fixtures (CC §0); the
 * expected values are the document's recorded WordPress answers (CC-G items).
 */
class ImageSrcsetTest {

    static final String BASE = "http://example.org/wp-content/uploads";

    /** CC §0's U. */
    static final String U = BASE + "/2026/11/";

    static final String SRC_A1_300 = U + "photo-300x200.jpg 300w, " + U + "photo-1024x683.jpg 1024w, " + U
            + "photo-768x512.jpg 768w, " + U + "photo-1536x1024.jpg 1536w, " + U + "photo-2048x1365.jpg 2048w";

    static final String SRC_A1_1024 = U + "photo-1024x683.jpg 1024w, " + U + "photo-300x200.jpg 300w, " + U
            + "photo-768x512.jpg 768w, " + U + "photo-1536x1024.jpg 1536w, " + U + "photo-2048x1365.jpg 2048w";

    static final String SRC_A1_FULL = U + "photo-scaled.jpg 2560w, " + SRC_A1_300;

    /** An attachment under {@code base}, its sizes' URLs in WordPress's base-URL-plus-file form. */
    static AttachmentData attachment(String base, String file, int width, int height, String mime, Object... sizes) {
        String dir = file.lastIndexOf('/') < 0 ? "" : file.substring(0, file.lastIndexOf('/') + 1);
        List<Size> list = new ArrayList<>();
        for (int i = 0; i < sizes.length; i += 4) {
            String name = (String) sizes[i];
            String sizeFile = (String) sizes[i + 1];
            list.add(new Size(
                    name, sizeFile, (int) sizes[i + 2], (int) sizes[i + 3], mime, base + "/" + dir + sizeFile));
        }
        String name = file.substring(file.lastIndexOf('/') + 1);
        return new AttachmentData(
                9,
                mime,
                base + "/" + file,
                "t",
                name,
                "",
                OptionalInt.of(width),
                OptionalInt.of(height),
                list,
                file,
                base,
                Optional.empty(),
                "");
    }

    static final AttachmentData A1 = attachment(
            BASE,
            "2026/11/photo-scaled.jpg",
            2560,
            1707,
            "image/jpeg",
            "medium",
            "photo-300x200.jpg",
            300,
            200,
            "large",
            "photo-1024x683.jpg",
            1024,
            683,
            "thumbnail",
            "photo-150x150.jpg",
            150,
            150,
            "medium_large",
            "photo-768x512.jpg",
            768,
            512,
            "1536x1536",
            "photo-1536x1024.jpg",
            1536,
            1024,
            "2048x2048",
            "photo-2048x1365.jpg",
            2048,
            1365);

    static final AttachmentData A2 = attachment(
            BASE,
            "2026/11/tall.png",
            800,
            1200,
            "image/png",
            "medium",
            "tall-200x300.png",
            200,
            300,
            "large",
            "tall-683x1024.png",
            683,
            1024,
            "thumbnail",
            "tall-150x150.png",
            150,
            150,
            "medium_large",
            "tall-768x1152.png",
            768,
            1152);

    static final AttachmentData A3 = attachment(
            BASE,
            "2026/11/pic.webp",
            1200,
            800,
            "image/webp",
            "medium",
            "pic-300x200.webp",
            300,
            200,
            "large",
            "pic-1024x683.webp",
            1024,
            683,
            "thumbnail",
            "pic-150x150.webp",
            150,
            150,
            "medium_large",
            "pic-768x512.webp",
            768,
            512);

    static final AttachmentData A4 = attachment(
            BASE,
            "2026/11/anim.gif",
            600,
            400,
            "image/gif",
            "medium",
            "anim-300x200.gif",
            300,
            200,
            "thumbnail",
            "anim-150x150.gif",
            150,
            150);

    static final AttachmentData A7 = attachment(
            BASE,
            "2026/11/edit-e1700000000000.jpg",
            1000,
            500,
            "image/jpeg",
            "medium",
            "edit-e1700000000000-300x150.jpg",
            300,
            150,
            "thumbnail",
            "edit-e1700000000000-150x150.jpg",
            150,
            150,
            "large",
            "edit-1000x500-old.jpg",
            1000,
            500);

    static final AttachmentData A10 = attachment(
            BASE,
            "old/my image-1.jpg",
            900,
            600,
            "image/jpeg",
            "medium",
            "my image-1-300x200.jpg",
            300,
            200,
            "thumbnail",
            "my image-1-150x150.jpg",
            150,
            150);

    static final AttachmentData A11 = attachment(
            BASE,
            "2026/11/huge.jpg",
            4000,
            2000,
            "image/jpeg",
            "medium",
            "huge-300x150.jpg",
            300,
            150,
            "large",
            "huge-1024x512.jpg",
            1024,
            512,
            "2560x1280",
            "huge-2560x1280.jpg",
            2560,
            1280);

    @Test
    void srcsetOrderIsSrcThenStoredThenMain() {
        assertThat(ImageSrcset.srcset(A1, U + "photo-300x200.jpg", 300, 200)).contains(SRC_A1_300); // CC-G161
        assertThat(ImageSrcset.srcset(A1, U + "photo-1024x683.jpg", 1024, 683)).contains(SRC_A1_1024); // CC-G162
        assertThat(ImageSrcset.srcset(A1, U + "photo-scaled.jpg", 2560, 1707)).contains(SRC_A1_FULL); // CC-G163
        assertThat(ImageSrcset.srcset(A1, U + "photo.jpg", 2560, 1707)).isEmpty(); // CC-G164
        assertThat(ImageSrcset.srcset(A2, U + "tall-200x300.png", 200, 300)) // CC-G175
                .contains(U + "tall-200x300.png 200w, " + U + "tall-683x1024.png 683w, " + U
                        + "tall-768x1152.png 768w, " + U + "tall.png 800w");
        assertThat(ImageSrcset.srcset(A3, U + "pic-768x512.webp", 768, 512)) // CC-G176
                .contains(U + "pic-768x512.webp 768w, " + U + "pic-300x200.webp 300w, " + U
                        + "pic-1024x683.webp 1024w, " + U + "pic.webp 1200w");
        assertThat(ImageSrcset.srcset(A4, U + "anim.gif", 600, 400)).isEmpty(); // CC-G177
        assertThat(ImageSrcset.srcset(A4, U + "anim-300x200.gif", 300, 200)).isEmpty(); // CC-G177
        assertThat(ImageSrcset.srcset(A7, U + "edit-e1700000000000-300x150.jpg", 300, 150)) // CC-G178
                .contains(U + "edit-e1700000000000-300x150.jpg 300w, " + U + "edit-e1700000000000.jpg 1000w");
        assertThat(ImageSrcset.srcset(A10, BASE + "/old/my image-1-300x200.jpg", 300, 200)) // CC-G181
                .contains("http://example.org/wp-content/uploads/old/my%20image-1-300x200.jpg 300w, "
                        + "http://example.org/wp-content/uploads/old/my%20image-1.jpg 900w");
        assertThat(ImageSrcset.srcset(A11, U + "huge-1024x512.jpg", 1024, 512)) // CC-G182
                .contains(U + "huge-1024x512.jpg 1024w, " + U + "huge-300x150.jpg 300w");
        assertThat(ImageSrcset.srcset(A11, U + "huge-2560x1280.jpg", 2560, 1280)) // CC-G183
                .contains(U + "huge-2560x1280.jpg 2560w, " + U + "huge-300x150.jpg 300w, " + U
                        + "huge-1024x512.jpg 1024w");
        // CC-G171: a query string on the src does not matter (the src is found by substring)
        assertThat(ImageSrcset.srcset(A1, U + "photo-300x200.jpg?v=2", 300, 200))
                .contains(SRC_A1_300);
        // CC-G173: 300x300 on the medium matches only the thumbnail's ratio, so one source
        assertThat(ImageSrcset.srcset(A1, U + "photo-300x200.jpg", 300, 300)).isEmpty();
    }

    @Test
    void sizesFromWidth() {
        assertThat(ImageSrcset.sizes(300)).contains("(max-width: 300px) 100vw, 300px"); // CC-G213
        assertThat(ImageSrcset.sizes(1024)).contains("(max-width: 1024px) 100vw, 1024px"); // CC-G213
        assertThat(ImageSrcset.sizes(0)).isEmpty();
    }

    @Test
    void httpsBaseOnHttpsRequest() {
        // CC-G214: an https request switches the base URL; the attachment is then read with https URLs
        String https = "https://example.org/wp-content/uploads";
        AttachmentData secure = attachment(
                https,
                "2026/11/photo-scaled.jpg",
                2560,
                1707,
                "image/jpeg",
                "medium",
                "photo-300x200.jpg",
                300,
                200,
                "large",
                "photo-1024x683.jpg",
                1024,
                683,
                "thumbnail",
                "photo-150x150.jpg",
                150,
                150,
                "medium_large",
                "photo-768x512.jpg",
                768,
                512,
                "1536x1536",
                "photo-1536x1024.jpg",
                1536,
                1024,
                "2048x2048",
                "photo-2048x1365.jpg",
                2048,
                1365);
        assertThat(ImageSrcset.srcset(A1, U + "photo-300x200.jpg", 300, 200)).contains(SRC_A1_300);
        assertThat(ImageSrcset.srcset(
                        secure, "https://example.org/wp-content/uploads/2026/11/photo-300x200.jpg", 300, 200))
                .contains(SRC_A1_300.replace("http://", "https://"));
    }

    @Test
    void constrainRoundsHalfAway() {
        assertThat(ImageSrcset.constrain(1024, 683, 640, 0)).containsExactly(640, 427);
        assertThat(ImageSrcset.constrain(1024, 683, 640, 640)).containsExactly(640, 427);
        assertThat(ImageSrcset.constrain(300, 200, 0, 0)).containsExactly(300, 200);
        assertThat(ImageSrcset.constrain(4000, 3000, 300, 300)).containsExactly(300, 225);
    }

    @Test
    void ratiosMatchWithinOnePixel() {
        assertThat(ImageSrcset.matchesRatio(300, 200, 1024, 683)).isTrue();
        assertThat(ImageSrcset.matchesRatio(300, 300, 1024, 683)).isFalse();
        // zero dimensions are compared too, as WordPress compares them (its answers from ImageSrcsetParityTest)
        assertThat(ImageSrcset.matchesRatio(1767, 0, 150, 0)).isTrue();
        assertThat(ImageSrcset.matchesRatio(0, 2627, 0, 2628)).isTrue();
    }

    @Test
    void dimensionsFromTheFileName() {
        // CC56: the main file's base name in the src gives the main dimensions, else a size whose file is the src's
        // base name
        assertThat(ImageDimensions.fromSrc(A1, U + "photo-scaled.jpg"))
                .hasValueSatisfying(d -> assertThat(d).containsExactly(2560, 1707));
        assertThat(ImageDimensions.fromSrc(A1, U + "photo-1024x683.jpg"))
                .hasValueSatisfying(d -> assertThat(d).containsExactly(1024, 683));
        assertThat(ImageDimensions.fromSrc(A1, U + "photo-1024x683.jpg?v=1")).isEmpty();
        assertThat(ImageDimensions.fromSrc(A1, U + "other.jpg")).isEmpty();
    }

    // ---- moved from rest-wp-v2's AttachmentMarkupTest (the srcset of the prepended medium image)

    private static final String UPLOADS = "http://wp.test/wp-content/uploads/2026/11/";

    private static Size size(String name, String file, int width, int height) {
        return new Size(name, file, width, height, "image/jpeg", UPLOADS + file);
    }

    static AttachmentData image(String file, int width, int height, List<Size> sizes) {
        return new AttachmentData(
                7,
                "image/jpeg",
                UPLOADS + file,
                "a",
                file,
                "",
                OptionalInt.of(width),
                OptionalInt.of(height),
                sizes,
                "2026/11/" + file,
                "http://wp.test/wp-content/uploads",
                Optional.empty(),
                "");
    }

    @Test
    void theSrcsetFollowsTheStoredOrderAfterTheDisplayedFile() {
        // Sizes as the server generates them: medium, large, thumbnail, medium_large, then the others.
        List<Size> sizes = List.of(
                size("medium", "a-300x225.jpg", 300, 225),
                size("large", "a-1024x768.jpg", 1024, 768),
                size("thumbnail", "a-150x150.jpg", 150, 150),
                size("medium_large", "a-768x576.jpg", 768, 576));
        assertThat(PrependAttachment.mediumImage(image("a.jpg", 1600, 1200, sizes), 300, 300)
                        .orElseThrow()
                        .srcset())
                .isEqualTo(UPLOADS + "a-300x225.jpg 300w, " + UPLOADS + "a-1024x768.jpg 1024w, " + UPLOADS
                        + "a-768x576.jpg 768w, " + UPLOADS + "a.jpg 1600w");
    }

    @Test
    void aLaterFileOfTheSameWidthTakesItsPlace() {
        // One entry per width, a later file taking an earlier one's value in its place, the displayed file's too
        // (CC54 step 6, H4).
        List<Size> sizes = List.of(
                size("medium", "a-300x225.jpg", 300, 225),
                size("custom", "a-custom.jpg", 300, 225),
                size("medium_large", "a-768x576.jpg", 768, 576),
                size("large", "a-1024x768.jpg", 1024, 768),
                size("other", "a-other.jpg", 768, 576));
        assertThat(PrependAttachment.mediumImage(image("a.jpg", 2560, 1920, sizes), 300, 300)
                        .orElseThrow()
                        .srcset())
                .isEqualTo(UPLOADS + "a-custom.jpg 300w, " + UPLOADS + "a-other.jpg 768w, " + UPLOADS
                        + "a-1024x768.jpg 1024w");
    }

    @Test
    void aSrcsetNeedsTwoCandidates() {
        // Only the thumbnail crop beside the displayed main file: no srcset, no sizes.
        List<Size> sizes = List.of(size("thumbnail", "a-150x150.jpg", 150, 150));
        PrependAttachment.MediumImage shown = PrependAttachment.mediumImage(image("a.jpg", 200, 150, sizes), 300, 300)
                .orElseThrow();
        assertThat(shown.srcset()).isEmpty();
        assertThat(shown.sizes()).isEmpty();
    }

    @Test
    void spacesAreEncodedInASrcset() {
        List<Size> sizes =
                List.of(size("medium", "a b-300x225.jpg", 300, 225), size("medium_large", "a b-768x576.jpg", 768, 576));
        assertThat(PrependAttachment.mediumImage(image("a b.jpg", 1600, 1200, sizes), 300, 300)
                        .orElseThrow()
                        .srcset())
                .isEqualTo(UPLOADS + "a%20b-300x225.jpg 300w, " + UPLOADS + "a%20b-768x576.jpg 768w, " + UPLOADS
                        + "a%20b.jpg 1600w");
    }

    @Test
    void signedSizeUrlsAreUsedAsTheStorageGaveThem() {
        // a storage whose URLs carry a signature for one file: the medium image and the srcset use each size's own
        // URL, as the base-URL-plus-file form cannot be signed (media README D24)
        String signed = "https://bucket.s3.test/p/2026/11/";
        List<Size> sizes = List.of(
                new Size("medium", "a-300x225.jpg", 300, 225, "image/jpeg", signed + "a-300x225.jpg?X-Amz-Signature=m"),
                new Size(
                        "medium_large",
                        "a-768x576.jpg",
                        768,
                        576,
                        "image/jpeg",
                        signed + "a-768x576.jpg?X-Amz-Signature=ml"));
        AttachmentData a = new AttachmentData(
                7,
                "image/jpeg",
                signed + "a.jpg?X-Amz-Signature=main",
                "a",
                "a.jpg",
                "",
                OptionalInt.of(1600),
                OptionalInt.of(1200),
                sizes,
                "2026/11/a.jpg",
                "",
                Optional.empty(),
                "");
        PrependAttachment.MediumImage shown =
                PrependAttachment.mediumImage(a, 300, 300).orElseThrow();
        assertThat(shown.url()).isEqualTo(signed + "a-300x225.jpg?X-Amz-Signature=m");
        assertThat(shown.srcset())
                .isEqualTo(signed + "a-300x225.jpg?X-Amz-Signature=m 300w, " + signed
                        + "a-768x576.jpg?X-Amz-Signature=ml 768w, " + signed + "a.jpg?X-Amz-Signature=main 1600w");
    }
}
