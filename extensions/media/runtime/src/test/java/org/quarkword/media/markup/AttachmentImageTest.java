package org.quarkword.media.markup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.media.Crop;
import org.quarkword.media.ImageSizeDefinition;
import org.quarkword.media.markup.AttachmentData.Size;
import org.quarkword.media.markup.AttachmentImage.Box;
import org.quarkword.media.markup.AttachmentImage.Named;
import org.quarkword.media.markup.AttachmentImage.SizeOptions;

/**
 * {@code wp_get_attachment_image} against WordPress 7.1.3's answers (CC-G217–G223 and the probed size, attribute and
 * icon rules), recorded on the content-chain reader's fixtures (CC section 0) with WordPress's default size options.
 * The loading attributes are what WordPress computed for each image (the caller's part); the media module merges
 * them.
 */
class AttachmentImageTest {

    static final String UPLOADS = "http://example.org/wp-content/uploads";

    static final String U = UPLOADS + "/2026/11/";

    static final String SRC_A1_300 = U + "photo-300x200.jpg 300w, " + U + "photo-1024x683.jpg 1024w, " + U
            + "photo-768x512.jpg 768w, " + U + "photo-1536x1024.jpg 1536w, " + U + "photo-2048x1365.jpg 2048w";

    static final String SRC_A1_1024 = U + "photo-1024x683.jpg 1024w, " + U + "photo-300x200.jpg 300w, " + U
            + "photo-768x512.jpg 768w, " + U + "photo-1536x1024.jpg 1536w, " + U + "photo-2048x1365.jpg 2048w";

    static final String SRC_A1_FULL = U + "photo-scaled.jpg 2560w, " + SRC_A1_300;

    static final Map<String, String> DECODING = Map.of("decoding", "async");

    static final Map<String, String> HIGH = ordered("decoding", "async", "fetchpriority", "high");

    static final Map<String, String> LAZY = ordered("decoding", "async", "loading", "lazy");

    static final SizeOptions OPTIONS =
            SizeOptions.of(sizes(), OptionalInt.empty(), "http://example.org/wp-includes/images/media/");

    static final SizeOptions CONTENT_WIDTH_640 =
            SizeOptions.of(sizes(), OptionalInt.of(640), "http://example.org/wp-includes/images/media/");

    /** A1 (id 9): the scaled photo with six sizes in stored order. */
    static final AttachmentData A1 = image(
            9,
            "image/jpeg",
            "photo-scaled.jpg",
            2560,
            1707,
            "Alt text",
            List.of(
                    size("medium", "photo-300x200.jpg", 300, 200),
                    size("large", "photo-1024x683.jpg", 1024, 683),
                    size("thumbnail", "photo-150x150.jpg", 150, 150),
                    size("medium_large", "photo-768x512.jpg", 768, 512),
                    size("1536x1536", "photo-1536x1024.jpg", 1536, 1024),
                    size("2048x2048", "photo-2048x1365.jpg", 2048, 1365)));

    /** A2 (id 10): a portrait PNG. */
    static final AttachmentData A2 = image(
            10,
            "image/png",
            "tall.png",
            800,
            1200,
            "",
            List.of(
                    size("medium", "tall-200x300.png", 200, 300),
                    size("large", "tall-683x1024.png", 683, 1024),
                    size("thumbnail", "tall-150x150.png", 150, 150),
                    size("medium_large", "tall-768x1152.png", 768, 1152)));

    /** A8 (id 16): a small JPEG without sizes. */
    static final AttachmentData A8 = image(16, "image/jpeg", "tiny.jpg", 100, 80, "", List.of());

    /** A8 without any metadata. */
    static final AttachmentData A8_NO_METADATA = new AttachmentData(
            16,
            "image/jpeg",
            U + "tiny.jpg",
            "",
            "tiny.jpg",
            "",
            OptionalInt.empty(),
            OptionalInt.empty(),
            List.of(),
            "",
            UPLOADS,
            Optional.empty(),
            "");

    /** A11 (id 19): a wide JPEG without a thumbnail. */
    static final AttachmentData A11 = image(
            19,
            "image/jpeg",
            "huge.jpg",
            4000,
            2000,
            "",
            List.of(
                    size("medium", "huge-300x150.jpg", 300, 150),
                    size("large", "huge-1024x512.jpg", 1024, 512),
                    size("2560x1280", "huge-2560x1280.jpg", 2560, 1280)));

    /** A9 (id 17): a PDF without a preview; A5 (13) an MP3, A6 (14) an MP4. */
    static final AttachmentData A9 = file(17, "application/pdf", "doc.pdf", List.of());

    static final AttachmentData A5 = file(13, "audio/mpeg", "song.mp3", List.of());

    static final AttachmentData A6 = file(14, "video/mp4", "clip.mp4", List.of());

    /** A9 with a PDF preview's sizes (full, medium, thumbnail). */
    static final AttachmentData A9_PREVIEW = file(
            17,
            "application/pdf",
            "doc.pdf",
            List.of(
                    size("full", "doc-pdf.jpg", 1088, 1408),
                    size("medium", "doc-pdf-232x300.jpg", 232, 300),
                    size("thumbnail", "doc-pdf-116x150.jpg", 116, 150)));

    static Map<String, ImageSizeDefinition> sizes() {
        Map<String, ImageSizeDefinition> sizes = new LinkedHashMap<>();
        sizes.put("thumbnail", new ImageSizeDefinition("thumbnail", 150, 150, Crop.hard()));
        sizes.put("medium", new ImageSizeDefinition("medium", 300, 300, Crop.none()));
        sizes.put("medium_large", new ImageSizeDefinition("medium_large", 768, 0, Crop.none()));
        sizes.put("large", new ImageSizeDefinition("large", 1024, 1024, Crop.none()));
        sizes.put("1536x1536", new ImageSizeDefinition("1536x1536", 1536, 1536, Crop.none()));
        sizes.put("2048x2048", new ImageSizeDefinition("2048x2048", 2048, 2048, Crop.none()));
        return sizes;
    }

    static Size size(String name, String file, int width, int height) {
        String type = file.endsWith(".png") ? "image/png" : "image/jpeg";
        return new Size(name, file, width, height, type, U + file);
    }

    static AttachmentData image(
            long id, String type, String file, int width, int height, String alt, List<Size> sizes) {
        return new AttachmentData(
                id,
                type,
                U + file,
                "t",
                file,
                alt,
                OptionalInt.of(width),
                OptionalInt.of(height),
                sizes,
                "2026/11/" + file,
                UPLOADS,
                Optional.empty(),
                "");
    }

    static AttachmentData file(long id, String type, String file, List<Size> sizes) {
        return new AttachmentData(
                id,
                type,
                U + file,
                "t",
                file,
                "",
                OptionalInt.empty(),
                OptionalInt.empty(),
                sizes,
                "",
                UPLOADS,
                Optional.empty(),
                "");
    }

    static Map<String, String> ordered(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    static Map<String, String> attrs(String... pairs) {
        return ordered(pairs);
    }

    @Test
    void theGItemsOfWpGetAttachmentImage() {
        // CC-G217: in the loop, the thumbnail, the medium, the large and the full size, then the PDF as the 5th medium
        assertThat(AttachmentImage.tag(A1, new Named("thumbnail"), false, Map.of(), input -> DECODING, OPTIONS))
                .isEqualTo(
                        "<img width=\"150\" height=\"150\" src=\"" + U
                                + "photo-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"Alt text\" decoding=\"async\" />");
        assertThat(AttachmentImage.tag(A1, new Named("medium"), false, Map.of(), input -> HIGH, OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" decoding=\"async\" fetchpriority=\"high\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(A1, new Named("large"), false, Map.of(), input -> DECODING, OPTIONS))
                .isEqualTo("<img width=\"1024\" height=\"683\" src=\"" + U
                        + "photo-1024x683.jpg\" class=\"attachment-large size-large\" alt=\"Alt text\" decoding=\"async\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />");
        assertThat(AttachmentImage.tag(A1, new Named("full"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"2560\" height=\"1707\" src=\"" + U
                        + "photo-scaled.jpg\" class=\"attachment-full size-full\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_FULL + "\" sizes=\"auto, (max-width: 2560px) 100vw, 2560px\" />");
        assertThat(AttachmentImage.tag(A9, new Named("medium"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("");
        assertThat(AttachmentImage.tag(A9, new Named("medium"), true, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"48\" height=\"64\" src=\"http://example.org/wp-includes/images/media/document.svg\" class=\"attachment-medium size-medium\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        // CC-G218: content_width 640 caps large and medium_large
        assertThat(AttachmentImage.tag(A1, new Named("large"), false, Map.of(), input -> HIGH, CONTENT_WIDTH_640))
                .isEqualTo("<img width=\"640\" height=\"427\" src=\"" + U
                        + "photo-1024x683.jpg\" class=\"attachment-large size-large\" alt=\"Alt text\" decoding=\"async\" fetchpriority=\"high\" srcset=\""
                        + SRC_A1_1024 + "\" sizes=\"(max-width: 640px) 100vw, 640px\" />");
        assertThat(AttachmentImage.tag(
                        A1, new Named("medium_large"), false, Map.of(), input -> DECODING, CONTENT_WIDTH_640))
                .isEqualTo("<img width=\"640\" height=\"427\" src=\"" + U
                        + "photo-768x512.jpg\" class=\"attachment-medium_large size-medium_large\" alt=\"Alt text\" decoding=\"async\" srcset=\""
                        + U + "photo-768x512.jpg 768w, " + U + "photo-300x200.jpg 300w, " + U
                        + "photo-1024x683.jpg 1024w, " + U + "photo-1536x1024.jpg 1536w, " + U
                        + "photo-2048x1365.jpg 2048w\" sizes=\"(max-width: 640px) 100vw, 640px\" />");
        // CC-G219, G220: outside the loop, with and without attributes
        assertThat(AttachmentImage.tag(
                        A1,
                        new Named("medium"),
                        false,
                        attrs("class", "c", "data-x", "y", "loading", "eager", "alt", "over"),
                        input -> HIGH,
                        OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"c\" alt=\"over\" data-x=\"y\" loading=\"eager\" decoding=\"async\" fetchpriority=\"high\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(A1, new Named("medium"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        // CC-G221: a box no stored size covers: the main file, fitted
        assertThat(AttachmentImage.tag(A1, new Box(400, 400), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"400\" height=\"267\" src=\"" + U
                        + "photo-scaled.jpg\" class=\"attachment-400x400 size-400x400\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_FULL + "\" sizes=\"auto, (max-width: 400px) 100vw, 400px\" />");
        // CC-G222, G223
        assertThat(AttachmentImage.tag(A1, new Named("full"), false, Map.of(), input -> DECODING, OPTIONS))
                .isEqualTo("<img width=\"2560\" height=\"1707\" src=\"" + U
                        + "photo-scaled.jpg\" class=\"attachment-full size-full\" alt=\"Alt text\" decoding=\"async\" srcset=\""
                        + SRC_A1_FULL + "\" sizes=\"(max-width: 2560px) 100vw, 2560px\" />");
        assertThat(AttachmentImage.tag(A2, new Named("medium_large"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"768\" height=\"1152\" src=\"" + U
                        + "tall-768x1152.png\" class=\"attachment-medium_large size-medium_large\" alt=\"\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + U + "tall-768x1152.png 768w, " + U + "tall-200x300.png 200w, " + U
                        + "tall-683x1024.png 683w, " + U
                        + "tall.png 800w\" sizes=\"auto, (max-width: 768px) 100vw, 768px\" />");
    }

    @Test
    void sizesResolveAsImageDownsize() {
        assertThat(AttachmentImage.tag(A1, new Named("nope"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"2560\" height=\"1707\" src=\"" + U
                        + "photo-scaled.jpg\" class=\"attachment-nope size-nope\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_FULL + "\" sizes=\"auto, (max-width: 2560px) 100vw, 2560px\" />");
        assertThat(AttachmentImage.tag(A8, new Named("thumbnail"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"100\" height=\"80\" src=\"" + U
                                + "tiny.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A11, new Named("thumbnail"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"150\" height=\"75\" src=\"" + U
                        + "huge.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + U + "huge.jpg 4000w, " + U + "huge-300x150.jpg 300w, " + U
                        + "huge-1024x512.jpg 1024w\" sizes=\"auto, (max-width: 150px) 100vw, 150px\" />");
        assertThat(AttachmentImage.tag(A1, new Named("1536x1536"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"1536\" height=\"1024\" src=\"" + U
                        + "photo-1536x1024.jpg\" class=\"attachment-1536x1536 size-1536x1536\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + U + "photo-1536x1024.jpg 1536w, " + U + "photo-300x200.jpg 300w, " + U
                        + "photo-1024x683.jpg 1024w, " + U + "photo-768x512.jpg 768w, " + U
                        + "photo-2048x1365.jpg 2048w\" sizes=\"auto, (max-width: 1536px) 100vw, 1536px\" />");
        assertThat(AttachmentImage.tag(A1, new Box(150, 150), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"150\" height=\"150\" src=\"" + U
                                + "photo-150x150.jpg\" class=\"attachment-150x150 size-150x150\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A1, new Box(100, 50), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"50\" height=\"50\" src=\"" + U
                                + "photo-150x150.jpg\" class=\"attachment-100x50 size-100x50\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A1, new Box(300, 200), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-300x200 size-300x200\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(A1, new Box(0, 0), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-0x0 size-0x0\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(A1, new Box(0, 100), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"150\" height=\"100\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-0x100 size-0x100\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"auto, (max-width: 150px) 100vw, 150px\" />");
        assertThat(AttachmentImage.tag(A1, new Box(300, 201), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"201\" src=\"" + U
                        + "photo-768x512.jpg\" class=\"attachment-300x201 size-300x201\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + U + "photo-768x512.jpg 768w, " + U + "photo-300x200.jpg 300w, " + U
                        + "photo-1024x683.jpg 1024w, " + U + "photo-1536x1024.jpg 1536w, " + U
                        + "photo-2048x1365.jpg 2048w\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
    }

    @Test
    void attributesMergeAsWordPressMergesThem() {
        assertThat(AttachmentImage.tag(
                        A1, new Named("medium"), false, attrs("width", "120", "height", "x"), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"120\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(
                        A1, new Named("medium"), false, attrs("width", "12.5", "height", " 7"), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"12\" height=\"7\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(
                        A1, new Named("medium"), false, attrs("width", "0", "height", "0"), input -> LAZY, OPTIONS))
                .isEqualTo("<img src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" decoding=\"async\" loading=\"lazy\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(
                        A1,
                        new Named("medium"),
                        false,
                        attrs("loading", "bogus", "decoding", "", "fetchpriority", "HIGH"),
                        input -> DECODING,
                        OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" loading=\"bogus\" fetchpriority=\"HIGH\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(
                        A1,
                        new Named("medium"),
                        false,
                        attrs("loading", "lazy", "sizes", "50vw"),
                        input -> LAZY,
                        OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" loading=\"lazy\" sizes=\"auto, 50vw\" decoding=\"async\" srcset=\""
                        + SRC_A1_300 + "\" />");
        assertThat(AttachmentImage.tag(
                        A1,
                        new Named("medium"),
                        false,
                        attrs("srcset", "a 1w", "sizes", "50vw"),
                        input -> LAZY,
                        OPTIONS))
                .isEqualTo(
                        "<img width=\"300\" height=\"200\" src=\"" + U
                                + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" srcset=\"a 1w\" sizes=\"auto, 50vw\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A1, new Named("medium"), false, attrs("srcset", ""), input -> LAZY, OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" srcset=\""
                        + SRC_A1_300
                        + "\" decoding=\"async\" loading=\"lazy\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" />");
        assertThat(AttachmentImage.tag(
                        A1,
                        new Named("medium"),
                        false,
                        attrs("src", "x.jpg", "class", "", "alt", "", "sizes", ""),
                        input -> LAZY,
                        OPTIONS))
                .isEqualTo(
                        "<img width=\"300\" height=\"200\" src=\"x.jpg\" class=\"\" alt=\"\" sizes=\"auto, (max-width: 300px) 100vw, 300px\" decoding=\"async\" loading=\"lazy\" srcset=\""
                                + SRC_A1_300 + "\" />");
        assertThat(AttachmentImage.tag(
                        A1,
                        new Named("medium"),
                        false,
                        attrs("loading", "lazy", "sizes", "autox"),
                        input -> LAZY,
                        OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" loading=\"lazy\" sizes=\"auto, autox\" decoding=\"async\" srcset=\""
                        + SRC_A1_300 + "\" />");
    }

    @Test
    void iconsAndFilesWithoutAnImage() {
        assertThat(AttachmentImage.tag(A5, new Named("thumbnail"), true, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"48\" height=\"64\" src=\"http://example.org/wp-includes/images/media/audio.svg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A6, new Named("full"), true, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"48\" height=\"64\" src=\"http://example.org/wp-includes/images/media/video.svg\" class=\"attachment-full size-full\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A8, new Named("full"), true, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"100\" height=\"80\" src=\"" + U
                                + "tiny.jpg\" class=\"attachment-full size-full\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A9_PREVIEW, new Named("medium"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"232\" height=\"300\" src=\"" + U
                                + "doc-pdf-232x300.jpg\" class=\"attachment-medium size-medium\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A9_PREVIEW, new Named("large"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"791\" height=\"1024\" src=\"" + U
                                + "doc-pdf.jpg\" class=\"attachment-large size-large\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A9_PREVIEW, new Named("full"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"1088\" height=\"1408\" src=\"" + U
                                + "doc-pdf.jpg\" class=\"attachment-full size-full\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A9_PREVIEW, new Box(100, 100), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"77\" height=\"100\" src=\"" + U
                                + "doc-pdf-116x150.jpg\" class=\"attachment-100x100 size-100x100\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A8_NO_METADATA, new Named("medium"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img width=\"1\" height=\"1\" src=\"" + U
                                + "tiny.jpg\" class=\"attachment-medium size-medium\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        assertThat(AttachmentImage.tag(A8_NO_METADATA, new Named("full"), false, Map.of(), input -> LAZY, OPTIONS))
                .isEqualTo(
                        "<img src=\"" + U
                                + "tiny.jpg\" class=\"attachment-full size-full\" alt=\"\" decoding=\"async\" loading=\"lazy\" />");
        // inside another content filter WordPress computes no loading attributes
        assertThat(AttachmentImage.tag(A1, new Named("medium"), false, Map.of(), input -> Map.of(), OPTIONS))
                .isEqualTo("<img width=\"300\" height=\"200\" src=\"" + U
                        + "photo-300x200.jpg\" class=\"attachment-medium size-medium\" alt=\"Alt text\" srcset=\""
                        + SRC_A1_300 + "\" sizes=\"(max-width: 300px) 100vw, 300px\" />");
    }

    @Test
    void theLoadingInputHasTheWrittenDimensions() {
        Map<String, String> seen = new LinkedHashMap<>();
        AttachmentImage.tag(
                A1,
                new Named("medium"),
                false,
                attrs("width", "10", "height", "10", "loading", "lazy"),
                input -> {
                    seen.putAll(input);
                    return Map.of();
                },
                OPTIONS);
        assertThat(seen)
                .containsEntry("width", "10")
                .containsEntry("height", "10")
                .containsEntry("loading", "lazy")
                .containsEntry("src", U + "photo-300x200.jpg");
        assertThat(AttachmentImage.tag(A1, new Named("medium"), Map.of(), HIGH, OPTIONS))
                .isEqualTo(AttachmentImage.tag(A1, new Named("medium"), false, Map.of(), input -> HIGH, OPTIONS));
    }

    @Test
    void phpNumbersAreReadAsPhpReadsThem() {
        assertThat(List.of(
                        PhpNumbers.isNumeric(" 7"),
                        PhpNumbers.isNumeric("7 "),
                        PhpNumbers.isNumeric("1e3"),
                        PhpNumbers.isNumeric(".5"),
                        PhpNumbers.isNumeric("5."),
                        PhpNumbers.isNumeric("0x1A"),
                        PhpNumbers.isNumeric("1e"),
                        PhpNumbers.isNumeric(""),
                        PhpNumbers.isNumeric("-")))
                .containsExactly(true, true, true, true, true, false, false, false, false);
        assertThat(List.of(
                        PhpNumbers.toInt("12.5"),
                        PhpNumbers.toInt(" 7"),
                        PhpNumbers.toInt("1e3"),
                        PhpNumbers.toInt("-3.9"),
                        PhpNumbers.toInt("99999999999999999999")))
                .containsExactly(12L, 7L, 1000L, -3L, Long.MAX_VALUE);
    }
}
