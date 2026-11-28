package org.quarkword.restwp.runtime.wpv2;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentData.Size;
import org.quarkword.media.markup.PlayerCounters;
import org.quarkword.media.markup.PrependAttachment;

/**
 * The caption the attachments controller generates from the prepended markup when the stored one is empty (moved from
 * AttachmentMarkupTest, every assertion with its value; the markup itself is tested in the media module).
 */
class GeneratedCaptionTest {

    private static final String UPLOADS = "http://wp.test/wp-content/uploads/2026/11/";

    private static AttachmentData attachment(
            long id,
            String mimeType,
            String url,
            String fileName,
            OptionalInt width,
            OptionalInt height,
            List<Size> sizes) {
        String file = mimeType.startsWith("image/") ? "2026/11/" + fileName : "";
        return new AttachmentData(
                id,
                mimeType,
                url,
                fileName.substring(0, fileName.lastIndexOf('.')),
                fileName,
                "",
                width,
                height,
                sizes,
                file,
                "http://wp.test/wp-content/uploads",
                Optional.empty(),
                "");
    }

    private static AttachmentData file(long id, String mimeType, String url, String title) {
        String name = url.substring(url.lastIndexOf('/') + 1);
        return new AttachmentData(
                id,
                mimeType,
                url,
                title,
                name,
                "",
                OptionalInt.empty(),
                OptionalInt.empty(),
                List.of(),
                "",
                "http://wp.test/wp-content/uploads",
                Optional.empty(),
                "");
    }

    private static String prepended(AttachmentData attachment) {
        return PrependAttachment.markup(attachment, 300, 300, new PlayerCounters());
    }

    @Test
    void aFullPreviewGivesNoCaption() {
        AttachmentData pdf = attachment(
                4,
                "application/pdf",
                UPLOADS + "doc.pdf",
                "doc.pdf",
                OptionalInt.empty(),
                OptionalInt.empty(),
                List.of(new Size("full", "doc-pdf.jpg", 1088, 1408, "image/jpeg", UPLOADS + "doc-pdf.jpg")));
        assertThat(MediaFields.generatedCaption(prepended(pdf), "")).isEmpty();
    }

    @Test
    void theCountersGrowAcrossDescriptionsAndGeneratedCaptions() {
        PlayerCounters counters = new PlayerCounters();
        for (long id = 5; id >= 3; id--) {
            String url = UPLOADS + "s" + id + ".mp3";
            AttachmentData audio = file(id, "audio/mpeg", url, "s");
            String description = PrependAttachment.markup(audio, 300, 300, counters);
            long n = 2 * (5 - id) + 1;
            assertThat(description).contains("id=\"audio-" + id + "-" + n + "\"", url + "?_=" + n + "\"");
            assertThat(MediaFields.generatedCaption(PrependAttachment.markup(audio, 300, 300, counters), ""))
                    .isEqualTo("<p>" + url + "</p>\n");
        }
        assertThat(PrependAttachment.markup(file(5, "video/mp4", UPLOADS + "v.mp4", "v"), 300, 300, counters))
                .contains("id=\"video-5-1\"");
    }

    @Test
    void captionsAreGeneratedFromTheMarkup() {
        String image = prepended(attachment(
                7, "image/jpeg", UPLOADS + "a.jpg", "a.jpg", OptionalInt.of(64), OptionalInt.of(48), List.of()));
        assertThat(MediaFields.generatedCaption(image, "")).isEmpty();
        assertThat(MediaFields.generatedCaption(prepended(file(4, "application/pdf", UPLOADS + "i07.pdf", "i07")), ""))
                .isEqualTo("<p>i07</p>\n");
        String mp3 = UPLOADS + "song.mp3";
        assertThat(MediaFields.generatedCaption(prepended(file(9, "audio/mpeg", mp3, "song")), ""))
                .isEqualTo("<p>" + mp3 + "</p>\n");
        assertThat(MediaFields.generatedCaption(image, "<p>Hello world</p>\n")).isEqualTo("<p>Hello world</p>\n");
    }

    @Test
    void aGeneratedCaptionKeepsFiftyFiveWords() {
        StringBuilder words = new StringBuilder();
        for (int i = 1; i <= 60; i++) {
            words.append("w").append(i).append(i % 2 == 0 ? "\n\t " : " ");
        }
        String caption = MediaFields.generatedCaption("", "<p>" + words + "</p>");
        assertThat(caption).startsWith("<p>w1 w2 w3 ").endsWith(" w54 w55 [&hellip;]</p>\n");
        assertThat(MediaFields.generatedCaption("", "  one \n two  ")).isEqualTo("<p>one two</p>\n");
    }
}
