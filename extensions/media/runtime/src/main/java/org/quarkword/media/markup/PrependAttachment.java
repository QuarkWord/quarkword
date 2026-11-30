package org.quarkword.media.markup;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.media.markup.AttachmentData.Size;

/**
 * The markup WordPress puts in front of an attachment's content (its rendered description): a linked medium-size
 * image for images (with a srcset when the stored sizes allow one), a link carrying the title for other files, and
 * the audio or video player for media files.
 */
public final class PrependAttachment {

    /** Shown in place of the link when the attachment has no file URL. */
    public static final String MISSING = "Missing Attachment";

    private static final Kses KSES = Kses.wordPress();

    private PrependAttachment() {}

    /**
     * The image shown for an attachment at the medium size.
     *
     * @param url the displayed file's URL, unescaped
     * @param alt the alternative text, tags stripped and trimmed but not escaped
     * @param srcset the srcset, empty when there is none
     * @param sizes the sizes attribute, empty when there is no srcset
     */
    public record MediumImage(String url, int width, int height, String alt, String srcset, String sizes) {}

    /**
     * The markup put in front of the content, followed by a line feed: the audio or video player for media files
     * (numbered from {@code counters}), otherwise a paragraph holding a link to the file around the medium image, the
     * raw title or the escaped file name without its extension (or the missing-attachment text when there is no file
     * URL). {@code mediumWidth}x{@code mediumHeight} is the registered medium size.
     */
    public static String markup(AttachmentData a, int mediumWidth, int mediumHeight, PlayerCounters counters) {
        if (a.hasUrl() && startsWithAsciiIgnoreCase(a.mimeType(), "audio/")) {
            return audio(a, counters) + "\n";
        }
        if (a.hasUrl() && startsWithAsciiIgnoreCase(a.mimeType(), "video/")) {
            return video(a, counters) + "\n";
        }
        if (!a.hasUrl()) {
            return "<p class=\"attachment\">" + MISSING + "</p>\n";
        }
        String text = mediumImage(a, mediumWidth, mediumHeight)
                .map(PrependAttachment::imageTag)
                .orElse(a.title());
        if (text.isEmpty()) {
            text = Kses.escAttr(stem(a.fileName()));
        }
        return "<p class=\"attachment\"><a href='" + KSES.escUrl(a.fileUrl()) + "'>" + text + "</a></p>\n";
    }

    /** The rendered content: the prepended markup followed by the filtered content. */
    public static String description(String prepended, String filteredContent) {
        return prepended + filteredContent;
    }

    /**
     * The image an attachment shows at the medium size: the {@code medium} size when it is stored, otherwise the main
     * file (or, for a file with a preview, the {@code full} preview) fitted into the medium box without enlarging it.
     * Empty for a file that is not an image and has no preview, or that has no URL.
     */
    public static Optional<MediumImage> mediumImage(AttachmentData a, int mediumWidth, int mediumHeight) {
        boolean image = startsWithAsciiIgnoreCase(a.mimeType(), "image/");
        Optional<Size> medium = a.size("medium");
        Optional<Size> full = a.size("full");
        if (!a.hasUrl() || (!image && full.isEmpty())) {
            return Optional.empty();
        }
        String url;
        int width;
        int height;
        if (medium.isPresent()) {
            url = medium.get().url();
            width = medium.get().width();
            height = medium.get().height();
        } else if (image) {
            url = a.fileUrl();
            int[] fitted = ImageSrcset.constrain(a.width().orElse(0), a.height().orElse(0), mediumWidth, mediumHeight);
            width = fitted[0];
            height = fitted[1];
        } else {
            url = full.get().url();
            int[] fitted = ImageSrcset.constrain(full.get().width(), full.get().height(), mediumWidth, mediumHeight);
            width = fitted[0];
            height = fitted[1];
        }
        String alt = phpTrim(Kses.stripTags(a.alt()));
        String srcset = ImageSrcset.srcset(a, url, width, height).orElse("");
        String sizes =
                srcset.isEmpty() ? "" : "auto, " + ImageSrcset.sizes(width).orElse("");
        return Optional.of(new MediumImage(url, width, height, alt, srcset, sizes));
    }

    private static String imageTag(MediumImage image) {
        StringBuilder tag = new StringBuilder("<img loading=\"lazy\" decoding=\"async\" width=\"")
                .append(image.width())
                .append("\" height=\"")
                .append(image.height())
                .append("\" src=\"")
                .append(Kses.escAttr(image.url()))
                .append("\" class=\"attachment-medium size-medium\" alt=\"")
                .append(Kses.escAttr(image.alt()))
                .append('"');
        if (!image.srcset().isEmpty()) {
            tag.append(" srcset=\"")
                    .append(Kses.escAttr(image.srcset()))
                    .append("\" sizes=\"")
                    .append(Kses.escAttr(image.sizes()))
                    .append('"');
        }
        return tag.append(" />").toString();
    }

    /** WordPress calls the {@code [audio]} shortcode function with the file URL, for the attachment's own post. */
    private static String audio(AttachmentData a, PlayerCounters counters) {
        return MediaPlayers.audio(Map.of("src", a.fileUrl()), MediaPlayers.Env.plain(a.id(), counters));
    }

    /**
     * WordPress calls the {@code [video]} shortcode function with the file URL, the stored dimensions when both are
     * set and not zero, and the cover image's URL as the poster, for the attachment's own post.
     */
    private static String video(AttachmentData a, PlayerCounters counters) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("src", a.fileUrl());
        int width = a.width().orElse(0);
        int height = a.height().orElse(0);
        if (width != 0 && height != 0) {
            attributes.put("width", Integer.toString(width));
            attributes.put("height", Integer.toString(height));
        }
        if (!a.poster().isEmpty()) {
            attributes.put("poster", a.poster());
        }
        return MediaPlayers.video(attributes, "", MediaPlayers.Env.plain(a.id(), counters));
    }

    /** The file name without its folder and its last extension. */
    private static String stem(String fileName) {
        String name = fileName.substring(fileName.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    private static boolean startsWithAsciiIgnoreCase(String text, String prefix) {
        if (text.length() < prefix.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            char c = text.charAt(i);
            char lower = c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
            if (lower != prefix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /** PHP's trim: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs off both ends. */
    private static String phpTrim(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && trimmed(text.charAt(from))) {
            from++;
        }
        while (to > from && trimmed(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }
}
