package org.quarkword.media.markup;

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

    private static final int DEFAULT_VIDEO_WIDTH = 640;
    private static final int DEFAULT_VIDEO_HEIGHT = 360;

    /** Extensions that get the audio player, with the type its source announces. */
    private static final Map<String, String> AUDIO_TYPES = Map.of(
            "mp3", "audio/mpeg",
            "m4a", "audio/mpeg",
            "ogg", "audio/ogg",
            "flac", "audio/flac",
            "wav", "audio/wav");

    /** Extensions that get the video player, with the type its source announces. */
    private static final Map<String, String> VIDEO_TYPES = Map.of(
            "mp4", "video/mp4",
            "m4v", "video/mp4",
            "webm", "video/webm",
            "ogv", "video/ogg",
            "flv", "video/x-flv");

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

    private static String audio(AttachmentData a, PlayerCounters counters) {
        int n = counters.nextAudio();
        String url = a.fileUrl();
        String type = AUDIO_TYPES.get(extension(url));
        if (type == null) {
            return "<a class=\"wp-embedded-audio\" href=\"" + KSES.escUrl(url) + "\">" + Kses.escAttr(url) + "</a>";
        }
        String escaped = KSES.escUrl(url);
        return "<audio class=\"wp-audio-shortcode\" id=\"audio-" + a.id() + "-" + n
                + "\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"" + type
                + "\" src=\"" + KSES.escUrl(url + "?_=" + n) + "\" /><a href=\"" + escaped + "\">" + escaped
                + "</a></audio>";
    }

    private static String video(AttachmentData a, PlayerCounters counters) {
        int n = counters.nextVideo();
        String url = a.fileUrl();
        String type = VIDEO_TYPES.get(extension(url));
        if (type == null) {
            return "<a class=\"wp-embedded-video\" href=\"" + KSES.escUrl(url) + "\">" + Kses.escAttr(url) + "</a>";
        }
        int width = a.width().orElse(0);
        int height = a.height().orElse(0);
        if (width <= 0 || height <= 0) {
            width = DEFAULT_VIDEO_WIDTH;
            height = DEFAULT_VIDEO_HEIGHT;
        }
        String escaped = KSES.escUrl(url);
        return "<div style=\"width: " + width
                + "px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-"
                + a.id() + "-" + n + "\" width=\"" + width + "\" height=\"" + height + "\""
                + (a.poster().isEmpty() ? "" : " poster=\"" + KSES.escUrl(a.poster()) + "\"")
                + " preload=\"metadata\" controls=\"controls\"><source type=\"" + type + "\" src=\""
                + KSES.escUrl(url + "?_=" + n) + "\" /><a href=\"" + escaped + "\">" + escaped + "</a></video></div>";
    }

    /** The extension at the very end of the URL in ASCII lower case, or empty. */
    private static String extension(String url) {
        int dot = url.lastIndexOf('.');
        if (dot < 0 || url.indexOf('/', dot) >= 0) {
            return "";
        }
        StringBuilder out = new StringBuilder(url.length() - dot - 1);
        for (int i = dot + 1; i < url.length(); i++) {
            char c = url.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return out.toString();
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
