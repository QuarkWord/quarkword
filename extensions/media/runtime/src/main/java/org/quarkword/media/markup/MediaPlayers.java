package org.quarkword.media.markup;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.Function;
import org.quarkword.lib.phpurl.ParsedUrl;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.media.runtime.DefaultMimeTypes;

/**
 * WordPress's {@code [audio]} and {@code [video]} shortcodes ({@code wp_audio_shortcode}, {@code wp_video_shortcode})
 * with the mediaelement library: the player markup, its numbering, the sources and their types, the fallback link,
 * and the styles and scripts a player needs. A {@code src} whose file type is not a player type gives a plain link; a
 * player with no source of its own plays the post's first attached file of its kind, and with none there is no
 * markup ({@code ""}, WordPress's {@code null}). Every call takes the next number of its kind, whatever it renders.
 * There are no override, attribute, class, library or output filters.
 */
public final class MediaPlayers {

    private static final Kses KSES = Kses.wordPress();

    /** The audio extensions, in WordPress's source order. */
    private static final List<String> AUDIO_TYPES = List.of("mp3", "ogg", "flac", "m4a", "wav");

    /** The video extensions, in WordPress's source order. */
    private static final List<String> VIDEO_TYPES = List.of("mp4", "m4v", "webm", "ogv", "flv");

    /** The attributes that name sources: {@code src}, then the extensions. */
    private static final List<String> AUDIO_SOURCES = List.of("src", "mp3", "ogg", "flac", "m4a", "wav");

    private static final List<String> VIDEO_SOURCES = List.of("src", "mp4", "m4v", "webm", "ogv", "flv");

    private static final List<String> PRELOADS = List.of("none", "metadata", "auto");

    /** The widest video the admin shows. */
    private static final long ADMIN_WIDTH = 640;

    private MediaPlayers() {}

    /**
     * Where a player is rendered.
     *
     * @param postId the current post's id, 0 without one; it numbers the player's id and owns the attached files
     * @param counters the request's player numbers
     * @param contentWidth the theme's content width ({@code $content_width}), empty when unset; 0 counts as unset
     * @param admin whether the request is an admin page, where videos are at most 640 pixels wide
     * @param enqueueStyle takes the style handles a rendered player needs
     * @param enqueueScript takes the script handles a rendered player needs
     * @param firstChildUrl the file URL of the current post's first attachment whose type starts with the given
     *     prefix and {@code /} ({@code audio}, {@code video}), by menu order
     */
    public record Env(
            long postId,
            PlayerCounters counters,
            OptionalInt contentWidth,
            boolean admin,
            Consumer<String> enqueueStyle,
            Consumer<String> enqueueScript,
            Function<String, Optional<String>> firstChildUrl) {

        public Env {
            Objects.requireNonNull(counters, "counters");
            Objects.requireNonNull(contentWidth, "contentWidth");
            Objects.requireNonNull(enqueueStyle, "enqueueStyle");
            Objects.requireNonNull(enqueueScript, "enqueueScript");
            Objects.requireNonNull(firstChildUrl, "firstChildUrl");
        }

        /**
         * A player outside the content filters: for the post {@code postId}, numbered from {@code counters}, with no
         * content width, not in the admin, nothing collected and no attached files.
         */
        public static Env plain(long postId, PlayerCounters counters) {
            return new Env(postId, counters, OptionalInt.empty(), false, h -> {}, h -> {}, p -> Optional.empty());
        }
    }

    /**
     * WordPress's {@code wp_validate_boolean} of an attribute: false for {@code ""}, {@code "0"} and {@code false} in
     * any ASCII case, true for anything else ({@code "no"}, {@code "off"}, {@code " false"}).
     */
    public static boolean wordPressBoolean(String value) {
        if (value == null || value.isEmpty() || value.equals("0")) {
            return false;
        }
        return !asciiLower(value).equals("false");
    }

    /** The {@code [audio]} shortcode with these (named) attributes. */
    public static String audio(Map<String, String> attributes, Env env) {
        Objects.requireNonNull(attributes, "attributes");
        Objects.requireNonNull(env, "env");
        int instance = env.counters().nextAudio();
        Map<String, String> atts = new LinkedHashMap<>();
        atts.put("src", "");
        atts.put("loop", "");
        atts.put("autoplay", "");
        atts.put("muted", "false");
        atts.put("preload", "none");
        atts.put("class", "wp-audio-shortcode");
        atts.put("style", "width: 100%;");
        AUDIO_TYPES.forEach(type -> atts.put(type, ""));
        atts.replaceAll((name, value) -> attributes.getOrDefault(name, value));

        if (!phpEmpty(atts.get("src"))) {
            if (!AUDIO_TYPES.contains(asciiLower(fileType(atts.get("src"))[0]))) {
                return link("wp-embedded-audio", atts.get("src"));
            }
        } else if (!hasPrimaryType(atts, AUDIO_TYPES)) {
            Optional<String> attached = attached(env, "audio");
            if (attached.isEmpty()) {
                return "";
            }
            atts.put("src", attached.get());
        }

        env.enqueueStyle().accept("wp-mediaelement");
        env.enqueueScript().accept("wp-mediaelement");

        StringBuilder html = new StringBuilder("<audio class=\"")
                .append(Kses.escAttr(atts.get("class")))
                .append("\" id=\"")
                .append(Kses.escAttr("audio-" + env.postId() + "-" + instance))
                .append('"');
        booleans(html, atts);
        preload(html, atts.get("preload"));
        html.append(" style=\"").append(Kses.escAttr(atts.get("style"))).append("\" controls=\"controls\">");
        String fileUrl = "";
        for (String name : AUDIO_SOURCES) {
            String url = atts.get(name);
            if (phpEmpty(url)) {
                continue;
            }
            if (fileUrl.isEmpty()) {
                fileUrl = url;
            }
            source(html, fileType(url)[1], url, instance);
        }
        fallback(html, fileUrl);
        return html.append("</audio>").toString();
    }

    /** The {@code [video]} shortcode with these (named) attributes and the enclosed {@code content}. */
    public static String video(Map<String, String> attributes, String content, Env env) {
        Objects.requireNonNull(attributes, "attributes");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(env, "env");
        int instance = env.counters().nextVideo();
        Map<String, String> atts = new LinkedHashMap<>();
        atts.put("src", "");
        atts.put("poster", "");
        atts.put("loop", "");
        atts.put("autoplay", "");
        atts.put("muted", "false");
        atts.put("preload", "metadata");
        atts.put("class", "wp-video-shortcode");
        VIDEO_TYPES.forEach(type -> atts.put(type, ""));
        atts.replaceAll((name, value) -> attributes.getOrDefault(name, value));
        // the default dimensions are integers, the given ones strings, and PHP treats them apart
        Object width = attributes.containsKey("width") ? attributes.get("width") : (Object) 640L;
        Object height = attributes.containsKey("height") ? attributes.get("height") : (Object) 360L;

        long limit = env.admin() ? ADMIN_WIDTH : env.contentWidth().orElse(0);
        if ((env.admin() || limit != 0) && greater(width, limit)) {
            Number scaled = scaledHeight(height, limit, width);
            // where PHP's arithmetic stops with a type error the dimensions are left as given
            if (scaled != null) {
                height = scaled;
                width = limit;
            }
        }

        String src = atts.get("src");
        boolean vimeo = isVimeo(src);
        boolean youtube = isYouTube(src);
        if (vimeo) {
            // a Vimeo source queues its script first, before the player's own handles
            env.enqueueScript().accept("mediaelement-vimeo");
        }
        if (!phpEmpty(src)) {
            if (!vimeo && !youtube && !VIDEO_TYPES.contains(asciiLower(fileType(src)[0]))) {
                return link("wp-embedded-video", src);
            }
        } else if (!hasPrimaryType(atts, VIDEO_TYPES)) {
            Optional<String> attached = attached(env, "video");
            if (attached.isEmpty()) {
                return "";
            }
            atts.put("src", attached.get());
        }

        env.enqueueStyle().accept("wp-mediaelement");
        env.enqueueScript().accept("wp-mediaelement");
        env.enqueueScript().accept("mediaelement-vimeo");

        if (!phpEmpty(atts.get("src"))) {
            if (youtube) {
                atts.put("src", httpsScheme(removeQueryArg("feature", atts.get("src"))));
            } else if (vimeo) {
                // the host and path of parse_url, each empty when absent, both empty where it answers false
                Optional<ParsedUrl> parts = PhpUrls.parseUrl(PhpUrls.bytes(atts.get("src")));
                String hostAndPath = PhpUrls.text(parts.flatMap(ParsedUrl::host).orElse("")
                        + parts.flatMap(ParsedUrl::path).orElse(""));
                String loop = phpTruthy(atts.get("loop")) ? "1" : "0";
                atts.put("src", addQueryArg("loop", loop, "https://" + hostAndPath));
            }
        }

        StringBuilder html = new StringBuilder("<video");
        attribute(html, "class", atts.get("class"));
        attribute(html, "id", "video-" + env.postId() + "-" + instance);
        attribute(html, "width", absint(width));
        attribute(html, "height", absint(height));
        attribute(html, "poster", KSES.escUrl(atts.get("poster")));
        booleans(html, atts);
        preload(html, atts.get("preload"));
        html.append(" controls=\"controls\">");
        String fileUrl = "";
        for (String name : VIDEO_SOURCES) {
            String url = atts.get(name);
            if (phpEmpty(url)) {
                continue;
            }
            if (fileUrl.isEmpty()) {
                fileUrl = url;
            }
            String type;
            if (name.equals("src") && youtube) {
                type = "video/youtube";
            } else if (name.equals("src") && vimeo) {
                type = "video/vimeo";
            } else {
                type = fileType(url)[1];
            }
            source(html, type, url, instance);
        }
        if (!phpEmpty(content)) {
            String inner = content;
            if (inner.indexOf('\n') >= 0) {
                inner = inner.replace("\r\n", "").replace("\n", "").replace("\t", "");
            }
            html.append(phpTrim(inner));
        }
        fallback(html, fileUrl);
        html.append("</video>");
        String widthRule = phpEmpty(width) ? "" : "width: " + intval(width) + "px;";
        return "<div style=\"" + Kses.escAttr(widthRule) + "\" class=\"wp-video\">" + html + "</div>";
    }

    /** Whether one of the extension attributes names a file of its own type (a {@code mp3} that ends in {@code .mp3}). */
    private static boolean hasPrimaryType(Map<String, String> atts, List<String> types) {
        for (String type : types) {
            String url = atts.get(type);
            if (!phpEmpty(url) && asciiLower(fileType(url)[0]).equals(type)) {
                return true;
            }
        }
        return false;
    }

    private static Optional<String> attached(Env env, String kind) {
        // an attached file without a URL plays nothing, as WordPress stops on an empty one
        return env.postId() > 0 ? env.firstChildUrl().apply(kind).filter(url -> !phpEmpty(url)) : Optional.empty();
    }

    private static String link(String cssClass, String src) {
        return "<a class=\"" + cssClass + "\" href=\"" + KSES.escUrl(src) + "\">" + Kses.escAttr(src) + "</a>";
    }

    private static void booleans(StringBuilder html, Map<String, String> atts) {
        for (String name : List.of("loop", "autoplay", "muted")) {
            if (wordPressBoolean(atts.get(name))) {
                html.append(' ').append(name);
            }
        }
    }

    private static void preload(StringBuilder html, String preload) {
        if (PRELOADS.contains(preload)) {
            html.append(" preload=\"").append(preload).append('"');
        }
    }

    /** {@code name="value"}, attribute-escaped, when the value is not PHP-empty. */
    private static void attribute(StringBuilder html, String name, String value) {
        if (!phpEmpty(value)) {
            html.append(' ')
                    .append(name)
                    .append("=\"")
                    .append(Kses.escAttr(value))
                    .append('"');
        }
    }

    private static void source(StringBuilder html, String type, String url, int instance) {
        html.append("<source type=\"")
                .append(type)
                .append("\" src=\"")
                .append(KSES.escUrl(addQueryArg("_", Integer.toString(instance), url)))
                .append("\" />");
    }

    private static void fallback(StringBuilder html, String fileUrl) {
        String escaped = KSES.escUrl(fileUrl);
        html.append("<a href=\"").append(escaped).append("\">").append(escaped).append("</a>");
    }

    /**
     * WordPress's {@code wp_check_filetype} over its MIME list: the extension (as written) and the type of the first
     * list entry one of whose extensions ends {@code url} after a dot, ignoring ASCII case (a final line feed may
     * follow, as PCRE's {@code $} allows); two empty texts when none does.
     */
    static String[] fileType(String url) {
        boolean finalNewline = url.endsWith("\n");
        String body = finalNewline ? url.substring(0, url.length() - 1) : url;
        for (Map.Entry<String, String> entry : DefaultMimeTypes.PATTERNS) {
            String found = matchingExtension(url, entry.getKey());
            if (found == null && finalNewline) {
                found = matchingExtension(body, entry.getKey());
            }
            if (found != null) {
                return new String[] {found, entry.getValue()};
            }
        }
        return new String[] {"", ""};
    }

    private static String matchingExtension(String url, String pattern) {
        int start = 0;
        while (start <= pattern.length()) {
            int bar = pattern.indexOf('|', start);
            int end = bar < 0 ? pattern.length() : bar;
            int length = end - start;
            if (length > 0 && url.length() > length && url.charAt(url.length() - length - 1) == '.') {
                String tail = url.substring(url.length() - length);
                if (asciiLower(tail).equals(pattern.substring(start, end))) {
                    return tail;
                }
            }
            if (bar < 0) {
                break;
            }
            start = bar + 1;
        }
        return null;
    }

    /** YouTube's watch and short links: {@code http(s)://}, an optional {@code www.}, then the path, case-sensitive. */
    static boolean isYouTube(String src) {
        int at = schemeEnd(src);
        if (at < 0) {
            return false;
        }
        if (src.startsWith("www.", at)
                && (src.startsWith("youtube.com/watch", at + 4) || src.startsWith("youtu.be/", at + 4))) {
            return true;
        }
        return src.startsWith("youtube.com/watch", at) || src.startsWith("youtu.be/", at);
    }

    /**
     * Vimeo links: {@code http(s)://}, then {@code vimeo.com/} at the start or right after a dot, with no line feed
     * before it, case-sensitive.
     */
    static boolean isVimeo(String src) {
        int at = schemeEnd(src);
        if (at < 0) {
            return false;
        }
        if (src.startsWith("vimeo.com/", at)) {
            return true;
        }
        int newline = src.indexOf('\n', at);
        int limit = newline < 0 ? src.length() : newline;
        int from = at + 1;
        while (true) {
            int found = src.indexOf("vimeo.com/", from);
            if (found < 0 || found > limit) {
                return false;
            }
            if (found - 1 > at && src.charAt(found - 1) == '.') {
                return true;
            }
            from = found + 1;
        }
    }

    private static int schemeEnd(String src) {
        if (src.startsWith("http://")) {
            return 7;
        }
        if (src.startsWith("https://")) {
            return 8;
        }
        return -1;
    }

    // ---- PHP values: a given dimension is a string, a default or computed one a Long or a Double ----------------

    /** PHP 8's {@code value > limit} for an integer limit. */
    private static boolean greater(Object value, long limit) {
        if (value instanceof Long l) {
            return l > limit;
        }
        if (value instanceof Double d) {
            return d > (double) limit;
        }
        String text = (String) value;
        if (PhpNumbers.isNumeric(text)) {
            Number number = PhpNumbers.arithmetic(text);
            return number instanceof Long l ? l > limit : number.doubleValue() > (double) limit;
        }
        // a non-numeric string compares with the integer's decimal text, byte by byte
        byte[] left = text.getBytes(StandardCharsets.UTF_8);
        byte[] right = Long.toString(limit).getBytes(StandardCharsets.UTF_8);
        return Arrays.compareUnsigned(left, right) > 0;
    }

    /** PHP's {@code round(limit * height / width)}; null where PHP stops with a type or division error. */
    private static Number scaledHeight(Object height, long limit, Object width) {
        Number h = number(height);
        Number w = number(width);
        if (h == null || w == null) {
            return null;
        }
        Number product;
        if (h instanceof Long l) {
            long high = Math.multiplyHigh(limit, l);
            long low = limit * l;
            product = (high == 0 && low >= 0) || (high == -1 && low < 0) ? (Number) low : (double) limit * (double) l;
        } else {
            product = (double) limit * h.doubleValue();
        }
        double quotient;
        if (product instanceof Long p && w instanceof Long d) {
            if (d == 0) {
                return null;
            }
            if (d != -1 && p % d == 0) {
                return PhpNumbers.round((double) (p / d));
            }
            quotient = (double) p / (double) d;
        } else {
            if (w.doubleValue() == 0) {
                return null;
            }
            quotient = product.doubleValue() / w.doubleValue();
        }
        return PhpNumbers.round(quotient);
    }

    private static Number number(Object value) {
        if (value instanceof Number n) {
            return n;
        }
        return PhpNumbers.arithmetic((String) value);
    }

    /** PHP's {@code (int)} of the value. */
    private static long intval(Object value) {
        if (value instanceof Long l) {
            return l;
        }
        if (value instanceof Double d) {
            return PhpNumbers.floatToInt(d);
        }
        return PhpNumbers.intval((String) value);
    }

    /** WordPress's {@code absint} of the value as PHP prints it (the absolute value of -2^63 is a float). */
    private static String absint(Object value) {
        long v = intval(value);
        if (v == Long.MIN_VALUE) {
            return "9.2233720368548E+18";
        }
        return Long.toString(Math.abs(v));
    }

    /** WordPress's {@code add_query_arg(name, value, uri)} on text. */
    private static String addQueryArg(String name, String value, String uri) {
        return PhpUrls.text(PhpUrls.addQueryArg(PhpUrls.bytes(name), PhpUrls.bytes(value), PhpUrls.bytes(uri)));
    }

    /** WordPress's {@code remove_query_arg(name, uri)} on text. */
    private static String removeQueryArg(String name, String uri) {
        return PhpUrls.text(PhpUrls.removeQueryArg(PhpUrls.bytes(name), PhpUrls.bytes(uri)));
    }

    /**
     * WordPress's {@code set_url_scheme(url, 'https')}: the URL trimmed as PHP's {@code trim} does, a leading
     * {@code //} given the scheme, and any leading {@code word://} replaced by {@code https://}.
     */
    private static String httpsScheme(String url) {
        String trimmed = phpTrim(url);
        if (trimmed.startsWith("//")) {
            return "https:" + trimmed;
        }
        int i = 0;
        while (i < trimmed.length() && isWord(trimmed.charAt(i))) {
            i++;
        }
        if (i > 0 && trimmed.startsWith("://", i)) {
            return "https://" + trimmed.substring(i + 3);
        }
        return trimmed;
    }

    private static boolean isWord(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs off both ends. */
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

    /** PHP's {@code empty()} of a value: {@code ""}, {@code "0"} or a zero number. */
    private static boolean phpEmpty(Object value) {
        if (value instanceof Long l) {
            return l == 0;
        }
        if (value instanceof Double d) {
            return d == 0.0;
        }
        String text = (String) value;
        return text == null || text.isEmpty() || text.equals("0");
    }

    /** PHP's truthiness of a string: anything but {@code ""} and {@code "0"}. */
    private static boolean phpTruthy(String value) {
        return !phpEmpty(value);
    }

    private static String asciiLower(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return out.toString();
    }
}
