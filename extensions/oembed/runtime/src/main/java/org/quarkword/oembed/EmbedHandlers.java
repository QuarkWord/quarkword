package org.quarkword.oembed;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's embed handlers, tried when no provider answered: a YouTube {@code /v/} or {@code /embed/} URL is
 * re-embedded as its watch URL (through the provider path, else as the bare URL), and an audio or video file URL
 * becomes the shortcode text the handlers answer with (the URL sanitized, not escaped for display).
 */
public final class EmbedHandlers {

    /** What a handler made of the URL. */
    public sealed interface Handled {}

    /** The shortcode text of the audio or video handler. */
    public record Shortcode(String html) implements Handled {}

    /** The watch URL a YouTube embed URL stands for, to be embedded through the provider path. */
    public record YouTube(String watchUrl) implements Handled {}

    private static final List<String> AUDIO = List.of(".mp3", ".ogg", ".flac", ".m4a", ".wav");

    private static final List<String> VIDEO = List.of(".mp4", ".m4v", ".webm", ".ogv", ".flv");

    private static final List<String> YOUTUBE = List.of(
            "http://youtube.com/", "https://youtube.com/", "http://www.youtube.com/", "https://www.youtube.com/");

    private static final Kses KSES = Kses.wordPress();

    private EmbedHandlers() {}

    /**
     * The first handler matching {@code url}: YouTube, then audio, then video. The video shortcode carries
     * {@code width} and {@code height} only when both are more than zero.
     */
    public static Optional<Handled> match(String url, int width, OptionalInt height) {
        Optional<String> watch = youtube(url);
        if (watch.isPresent()) {
            return Optional.of(new YouTube(watch.get()));
        }
        int scheme = schemeLength(url);
        if (scheme == 0) {
            return Optional.empty();
        }
        if (endsWithOneOf(url, scheme, AUDIO)) {
            return Optional.of(new Shortcode("[audio src=\"" + KSES.escUrlRaw(url) + "\" /]"));
        }
        if (endsWithOneOf(url, scheme, VIDEO)) {
            String dimensions = width > 0 && height.isPresent() && height.getAsInt() > 0
                    ? "width=\"" + width + "\" height=\"" + height.getAsInt() + "\" "
                    : "";
            return Optional.of(new Shortcode("[video " + dimensions + " src=\"" + KSES.escUrlRaw(url) + "\" /]"));
        }
        return Optional.empty();
    }

    /**
     * The first handler matching {@code url} as the content's {@code [embed]} shortcode runs them (WordPress's
     * {@code WP_Embed::shortcode}): YouTube, then audio, then video.
     *
     * <ul>
     *   <li>YouTube: the leftmost {@code http(s)://} + optional {@code www.} + {@code youtube.com/} + {@code v/} or
     *       {@code embed/} + an id running to the next {@code /}, anywhere in the URL and without regard to ASCII
     *       case; the watch URL carries the id URL-encoded as PHP's {@code urlencode} does.
     *   <li>Audio and video: the whole URL is {@code http(s)://}, at least one character and the extension, a final
     *       line feed allowed and no other line feed; the shortcode text carries the URL escaped for display
     *       ({@code esc_url}).
     *   <li>The video shortcode carries {@code width} and {@code height} when both are given, as given.
     * </ul>
     */
    public static Optional<Handled> matchInContent(String url, OptionalLong width, OptionalLong height) {
        Optional<String> watch = leftmostYouTube(url);
        if (watch.isPresent()) {
            return Optional.of(new YouTube(watch.get()));
        }
        String line = url.endsWith("\n") ? url.substring(0, url.length() - 1) : url;
        int scheme = schemeLength(line);
        if (scheme == 0 || line.indexOf('\n') >= 0) {
            return Optional.empty();
        }
        if (endsWithOneOf(line, scheme, AUDIO)) {
            return Optional.of(new Shortcode("[audio src=\"" + KSES.escUrl(url) + "\" /]"));
        }
        if (endsWithOneOf(line, scheme, VIDEO)) {
            String dimensions = width.isPresent() && height.isPresent()
                    ? "width=\"" + width.getAsLong() + "\" height=\"" + height.getAsLong() + "\" "
                    : "";
            return Optional.of(new Shortcode("[video " + dimensions + " src=\"" + KSES.escUrl(url) + "\" /]"));
        }
        return Optional.empty();
    }

    /** The watch URL of the leftmost YouTube {@code /v/} or {@code /embed/} URL in {@code text}, its id URL-encoded. */
    private static Optional<String> leftmostYouTube(String text) {
        int from = 0;
        int at;
        while ((at = OEmbedHtml.indexOfIgnoreCase(text, "http", from)) >= 0) {
            from = at + 1;
            int i = at + 4;
            if (OEmbedHtml.regionMatchesIgnoreCase(text, i, "s")) {
                i++;
            }
            if (!text.startsWith("://", i)) {
                continue;
            }
            i += 3;
            if (OEmbedHtml.regionMatchesIgnoreCase(text, i, "www.")) {
                i += 4;
            }
            if (!OEmbedHtml.regionMatchesIgnoreCase(text, i, "youtube.com/")) {
                continue;
            }
            i += 12;
            if (OEmbedHtml.regionMatchesIgnoreCase(text, i, "v/")) {
                i += 2;
            } else if (OEmbedHtml.regionMatchesIgnoreCase(text, i, "embed/")) {
                i += 6;
            } else {
                continue;
            }
            int end = text.indexOf('/', i);
            if (end < 0) {
                end = text.length();
            }
            if (end > i) {
                return Optional.of("https://youtube.com/watch?v=" + OEmbedFetch.urlencode(text.substring(i, end)));
            }
        }
        return Optional.empty();
    }

    /** The watch URL of a {@code youtube.com/v/<id>} or {@code youtube.com/embed/<id>} URL (www. or not). */
    private static Optional<String> youtube(String url) {
        for (String prefix : YOUTUBE) {
            int at = OEmbedHtml.indexOfIgnoreCase(url, prefix, 0);
            if (at < 0) {
                continue;
            }
            int path = at + prefix.length();
            int id;
            if (OEmbedHtml.regionMatchesIgnoreCase(url, path, "v/")) {
                id = path + 2;
            } else if (OEmbedHtml.regionMatchesIgnoreCase(url, path, "embed/")) {
                id = path + 6;
            } else {
                continue;
            }
            int end = url.indexOf('/', id);
            String value = url.substring(id, end < 0 ? url.length() : end);
            if (!value.isEmpty()) {
                return Optional.of("https://youtube.com/watch?v=" + value);
            }
        }
        return Optional.empty();
    }

    /** The length of the URL's {@code http://} or {@code https://} start, 0 when it has neither. */
    private static int schemeLength(String url) {
        if (OEmbedHtml.regionMatchesIgnoreCase(url, 0, "https://")) {
            return 8;
        }
        return OEmbedHtml.regionMatchesIgnoreCase(url, 0, "http://") ? 7 : 0;
    }

    /** Whether the URL ends with one of the extensions, with at least one character between the scheme and the dot. */
    private static boolean endsWithOneOf(String url, int scheme, List<String> extensions) {
        for (String extension : extensions) {
            int at = url.length() - extension.length();
            if (at > scheme && OEmbedHtml.regionMatchesIgnoreCase(url, at, extension)) {
                return true;
            }
        }
        return false;
    }
}
