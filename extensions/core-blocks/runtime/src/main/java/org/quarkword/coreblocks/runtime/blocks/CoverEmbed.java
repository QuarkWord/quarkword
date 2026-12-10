package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.lib.phpurl.ParsedUrl;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.oembed.OEmbed;

/**
 * The cover's embedded video background, as WordPress's cover render callback writes it for a {@code backgroundType}
 * of {@code embed-video}:
 *
 * <ol>
 *   <li>The content must hold a {@code figure} tag with the class {@code wp-block-embed}, and WordPress's pattern
 *       must find a figure to replace: the first {@code <figure} (in any case) followed by white space, whose tag
 *       text up to its first {@code >} holds the word {@code wp-block-embed} in any case, up to the next
 *       {@code </figure>} in any case. Otherwise the content comes back as saved.
 *   <li>The URL's oEmbed HTML is asked for through the oembed module (its allow-listed providers, the outbound
 *       module's address checks, time and size limits), at {@code wp_embed_defaults}' size, once per URL and request.
 *       No HTML, or HTML without a {@code src="…"} or {@code src='…'} (the first one, even in {@code data-src}),
 *       leaves the content as saved.
 *   <li>The {@code src} gets the provider's background parameters, chosen by a substring of the lower-cased
 *       {@code src}: {@code youtube.com} or {@code youtu.be} (autoplay, mute, loop, no controls, modest branding,
 *       inline play, and the playlist of the last path segment when PHP reads it as true), else {@code vimeo.com}
 *       (autoplay, muted, loop, background, no controls, not transparent), else {@code videopress.com} or
 *       {@code wordpress.tv} (autoplay, loop, muted). When PHP's {@code parse_url} finds a host, the {@code src} is
 *       rebuilt as {@code <scheme>://<host><path>} with the query PHP's {@code parse_str} reads (an {@code &amp;}
 *       read as written) and the parameters, written by PHP's {@code http_build_query}; without a scheme that gives
 *       {@code ://…}, which {@code esc_url} empties, as in WordPress. Without a host it stays as it is.
 *   <li>The figure is replaced by {@code <div class="wp-block-cover__video-background
 *       wp-block-cover__embed-background">} holding an {@code iframe} with the escaped URL, the title
 *       {@code Background video}, {@code frameborder="0"} and {@code allow="autoplay; fullscreen"}.
 * </ol>
 *
 * The figure is replaced only where the result stays well-formed: the match must start at a {@code figure} tag and
 * end at a closing tag, or lie inside one HTML comment. A match that starts inside another tag's attribute, the text
 * of a special element or another comment, or ends inside one, is passed over and the next one is taken; WordPress
 * replaces the first match wherever it lies. A request asks a provider at most
 * {@code quarkword.blocks-render.embed.max-fetches} times for cover backgrounds; a background beyond that keeps the
 * saved content. Nothing is stored in post meta: a page view writes nothing.
 */
@ApplicationScoped
public class CoverEmbed {

    static final String TOKEN = "wp-block-embed";

    private static final String FIGURE_OPEN = "<figure";

    private static final String FIGURE_CLOSE = "</figure>";

    private static final Kses KSES = Kses.wordPress();

    private static final Map<String, String> YOUTUBE = parameters(
            "autoplay", "1", "mute", "1", "loop", "1", "controls", "0", "modestbranding", "1", "playsinline", "1");

    private static final Map<String, String> VIMEO = parameters(
            "autoplay", "1", "muted", "1", "loop", "1", "background", "1", "controls", "0", "transparent", "0");

    private static final Map<String, String> VIDEOPRESS = parameters("autoplay", "1", "loop", "1", "muted", "1");

    private final OEmbed oembed;
    private final ThemeSupports theme;
    private final BlockRenders renders;
    private final int maxFetches;

    @Inject
    public CoverEmbed(OEmbed oembed, ThemeSupports theme, BlockRenders renders, BlocksRenderConfig config) {
        this(oembed, theme, renders, config.embed().maxFetches());
    }

    /** With {@code maxFetches} provider exchanges allowed per request. */
    CoverEmbed(OEmbed oembed, ThemeSupports theme, BlockRenders renders, int maxFetches) {
        this.oembed = Objects.requireNonNull(oembed, "oembed");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.renders = Objects.requireNonNull(renders, "renders");
        this.maxFetches = maxFetches;
    }

    /** {@code content} with the figure replaced by {@code url}'s background, or as it is. */
    String apply(String content, String url) {
        if (!new HtmlTagProcessor(content).nextTag(TagQuery.tag("figure").withClassName(TOKEN))) {
            return content;
        }
        int[] figure = figure(content);
        if (figure == null) {
            return content;
        }
        Optional<String> html = html(url);
        if (html.isEmpty()) {
            return content;
        }
        String src = src(html.get());
        if (src == null) {
            return content;
        }
        return content.substring(0, figure[0])
                + "<div class=\"wp-block-cover__video-background wp-block-cover__embed-background\"><iframe src=\""
                + KSES.escUrl(background(src))
                + "\" title=\"Background video\" frameborder=\"0\" allow=\"autoplay; fullscreen\"></iframe></div>"
                + content.substring(figure[1]);
    }

    /** The URL's oEmbed HTML for this request: asked once, within the request's budget. */
    private Optional<String> html(String url) {
        Fetched fetched = renders.scope().slot(Fetched.class, Fetched::new);
        Optional<String> known = fetched.html.get(url);
        if (known != null) {
            return known;
        }
        Optional<String> html = Optional.empty();
        if (oembed.hasProvider(url) && fetched.count < maxFetches) {
            fetched.count++;
            OptionalInt contentWidth = theme.contentWidth();
            long width = contentWidth.isPresent() && contentWidth.getAsInt() != 0 ? contentWidth.getAsInt() : 500;
            long height = Math.min((long) Math.ceil(width * 1.5), 1000);
            // PHP reads "0" as no HTML too
            html = oembed.html(url, width, height).filter(text -> !text.equals("0"));
        }
        fetched.html.put(url, html);
        return html;
    }

    /** The provider HTML a request has fetched for cover backgrounds, by URL, and how many exchanges it started. */
    private static final class Fetched {
        final Map<String, Optional<String>> html = new HashMap<>();
        int count;
    }

    /**
     * The {@code [start, end)} of the figure WordPress's pattern replaces, taking only a match that keeps the markup
     * well-formed; null when there is none.
     */
    static int[] figure(String content) {
        String lower = lowerAscii(content);
        TokenPositions positions = new TokenPositions(content);
        int from = 0;
        int lastClose = -1;
        // the next occurrence of the word and of a closing figure tag, each searched once
        int word = -2;
        int end = -2;
        while (true) {
            int start = lower.indexOf(FIGURE_OPEN, from);
            if (start < 0 || start + FIGURE_OPEN.length() >= lower.length()) {
                return null;
            }
            from = start + 1;
            if (!isSpace(lower.charAt(start + FIGURE_OPEN.length()))) {
                continue;
            }
            int close = lower.indexOf('>', start + FIGURE_OPEN.length());
            if (close < 0) {
                return null;
            }
            if (close == lastClose) {
                // a later start inside tag text an earlier one searched without a match finds none either
                continue;
            }
            lastClose = close;
            int first = start + FIGURE_OPEN.length() + 1;
            boolean found = false;
            while (true) {
                if (word < first) {
                    word = lower.indexOf(TOKEN, first);
                    if (word < 0) {
                        return null;
                    }
                }
                int after = word + TOKEN.length();
                if (after > close) {
                    break;
                }
                if (!isWord(lower.charAt(word - 1)) && (after >= lower.length() || !isWord(lower.charAt(after)))) {
                    found = true;
                    break;
                }
                word = lower.indexOf(TOKEN, word + 1);
                if (word < 0) {
                    return null;
                }
            }
            if (!found) {
                continue;
            }
            if (end < close + 1) {
                end = lower.indexOf(FIGURE_CLOSE, close + 1);
                if (end < 0) {
                    return null;
                }
            }
            TokenPositions.Kind kind = positions.kind(start);
            boolean whole = kind == TokenPositions.Kind.TAG_START
                    ? positions.kind(end) == TokenPositions.Kind.TAG_START
                    : kind == TokenPositions.Kind.IN_COMMENT
                            && positions.sameComment(start, end + FIGURE_CLOSE.length());
            if (whole) {
                return new int[] {start, end + FIGURE_CLOSE.length()};
            }
            // passed over: a later start inside the same tag text may still match
            lastClose = -1;
        }
    }

    /**
     * The first {@code src="…"} or {@code src='…'} value of the HTML, as WordPress's pattern reads it: one or more
     * characters that are no quote, between any two quotes; null when there is none.
     */
    static String src(String html) {
        int at = html.indexOf("src=");
        while (at >= 0) {
            int open = at + 4;
            if (open < html.length() && isQuote(html.charAt(open))) {
                int end = open + 1;
                while (end < html.length() && !isQuote(html.charAt(end))) {
                    end++;
                }
                if (end < html.length() && end > open + 1) {
                    return html.substring(open + 1, end);
                }
            }
            at = html.indexOf("src=", at + 1);
        }
        return null;
    }

    /** The {@code src} with the provider's background parameters, rebuilt as WordPress rebuilds it. */
    static String background(String src) {
        String lower = lowerAscii(src);
        Map<String, String> added;
        boolean youtube = false;
        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            added = YOUTUBE;
            youtube = true;
        } else if (lower.contains("vimeo.com")) {
            added = VIMEO;
        } else if (lower.contains("videopress.com") || lower.contains("wordpress.tv")) {
            added = VIDEOPRESS;
        } else {
            added = Map.of();
        }
        Optional<ParsedUrl> parsed = PhpUrls.parseUrl(PhpUrls.bytes(src));
        if (parsed.isEmpty() || parsed.get().host().isEmpty()) {
            return src;
        }
        ParsedUrl url = parsed.get();
        Map<String, Object> query = new LinkedHashMap<>();
        url.query().ifPresent(text -> query.putAll(PhpUrls.parseStr(text)));
        query.putAll(added);
        if (youtube && url.path().isPresent()) {
            String path = url.path().get();
            String last = path.substring(path.lastIndexOf('/') + 1);
            if (!last.isEmpty() && !last.equals("0")) {
                query.put("playlist", last);
            }
        }
        String built = httpBuildQuery(query);
        return PhpUrls.text(url.scheme().orElse("") + "://" + url.host().get()
                        + url.path().orElse(""))
                + (built.isEmpty() ? "" : "?" + built);
    }

    /**
     * PHP's {@code http_build_query} of byte strings and nested arrays, as {@code parse_str} gives them: each name and
     * value through {@code urlencode}, nested names written {@code name%5Bkey%5D}, pairs joined by {@code &}; an empty
     * nested array writes nothing.
     */
    static String httpBuildQuery(Map<String, ?> data) {
        StringBuilder out = new StringBuilder();
        // iterative over the nesting
        List<Object[]> stack = new ArrayList<>();
        stack.add(new Object[] {data.entrySet().iterator(), null});
        while (!stack.isEmpty()) {
            Object[] top = stack.get(stack.size() - 1);
            @SuppressWarnings("unchecked")
            Iterator<Map.Entry<String, ?>> entries = (Iterator<Map.Entry<String, ?>>) top[0];
            if (!entries.hasNext()) {
                stack.remove(stack.size() - 1);
                continue;
            }
            Map.Entry<String, ?> entry = entries.next();
            String outer = (String) top[1];
            String name = outer == null
                    ? PhpUrls.urlencode(entry.getKey())
                    : outer + "%5B" + PhpUrls.urlencode(entry.getKey()) + "%5D";
            if (entry.getValue() instanceof Map<?, ?> nested) {
                stack.add(new Object[] {nested.entrySet().iterator(), name});
            } else if (entry.getValue() != null) {
                if (!out.isEmpty()) {
                    out.append('&');
                }
                out.append(name).append('=').append(PhpUrls.urlencode(String.valueOf(entry.getValue())));
            }
        }
        return out.toString();
    }

    private static Map<String, String> parameters(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }

    /** {@code text} with ASCII letters lower-cased, as PHP 8's {@code strtolower}; the length is kept. */
    static String lowerAscii(String text) {
        char[] chars = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                if (chars == null) {
                    chars = text.toCharArray();
                }
                chars[i] = (char) (c + 32);
            }
        }
        return chars == null ? text : new String(chars);
    }

    /** PCRE's {@code \s} without Unicode: space, tab, line feed, vertical tab, form feed, carriage return. */
    static boolean isSpace(char c) {
        return c == ' ' || (c >= '\t' && c <= '\r');
    }

    /** PCRE's word character without Unicode: an ASCII letter or digit, or {@code _}. */
    static boolean isWord(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    private static boolean isQuote(char c) {
        return c == '"' || c == '\'';
    }
}
