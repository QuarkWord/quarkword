package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.Supplier;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.OptionStore;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.lib.phpserialize.PhpInt;
import org.quarkword.lib.phpserialize.PhpString;
import org.quarkword.lib.phpserialize.PhpValue;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpshortcode.Shortcode;
import org.quarkword.lib.wpshortcode.ShortcodeAttributes;
import org.quarkword.oembed.EmbedHandlers;
import org.quarkword.oembed.OEmbed;
import org.quarkword.posts.OEmbedCachePosts;

/**
 * WordPress's {@code [embed]} shortcode and the embed step of autoembed ({@code WP_Embed::shortcode}).
 *
 * <ol>
 *   <li>The URL is the content, else a non-empty {@code src}; an empty one gives {@code ""}. {@code &amp;} in it
 *       becomes {@code &}.
 *   <li>The attributes are the shortcode's merged over the embed defaults: the theme's content width (500 when it has
 *       none or 0) and {@code min(ceil(width \u00d7 1.5), 1000)}, as PHP integers; the shortcode's values stay strings.
 *   <li>The embed handlers come first ({@link EmbedHandlers#matchInContent}): an audio or video file URL gives the
 *       shortcode text the later {@code do_shortcode} renders (the video's dimensions when the shortcode gave both,
 *       through PHP's integer cast); a YouTube embed URL gives autoembed's answer for its watch URL. Nothing of it is
 *       cached.
 *   <li>This site's own URLs (the host of its {@code home}) are not embedded: the fallback, nothing asked or cached.
 *   <li>A cached value is used whatever its age: {@code {{unknown}}} gives the fallback, other HTML is the answer, a
 *       value PHP counts as empty is no cache. With a current post the cache is its meta ({@link EmbedCache}; a
 *       revision's is its parent's, and a revision reads none); without one it is the site's {@code oembed_cache}
 *       post named by the key ({@link OEmbedCachePosts}), read once per key and site in a render scope (and again after
 *       a write that wrote nothing, as WordPress looks it up again on each use).
 *   <li>Otherwise the oEmbed service is asked ({@link OEmbed#html}) with the attributes' width and height through
 *       PHP's integer cast, at most {@code quarkword.blocks-render.embed.max-fetches} provider exchanges per request
 *       (beyond them: the fallback, nothing cached), and the answer is cached: with a post, HTML with its time and
 *       nothing as {@code {{unknown}}} (added only when the key had no value, else replacing the empty one); without
 *       one, HTML updates or creates the cache post, and a fetch that gave nothing creates it with
 *       {@code {{unknown}}} only when there is none.
 *   <li>HTML holding a {@code <blockquote} (followed by white space) whose tag holds {@code wp-embedded-content}
 *       queues the {@code wp-embed} script.
 *   <li>The fallback: for the shortcode a link to the URL ({@code esc_url}, {@code esc_html}); for autoembed the URL as
 *       it was.
 * </ol>
 */
@ApplicationScoped
public class EmbedShortcode {

    private static final Kses KSES = Kses.wordPress();

    private final OEmbed oembed;
    private final ThemeSupports theme;
    private final EmbedCache cache;
    private final OEmbedCachePosts cachePosts;
    private final Supplier<Optional<SiteId>> site;
    private final OptionStore options;
    private final int maxFetches;

    @Inject
    public EmbedShortcode(
            OEmbed oembed,
            ThemeSupports theme,
            EmbedCache cache,
            OEmbedCachePosts cachePosts,
            SiteContext site,
            OptionStore options,
            BlocksRenderConfig config) {
        this(
                oembed,
                theme,
                cache,
                cachePosts,
                () -> site.isResolved() ? Optional.of(site.siteId()) : Optional.empty(),
                options,
                config.embed().maxFetches());
    }

    /**
     * With {@code maxFetches} provider exchanges allowed per request; {@code site} answers the current site, whose
     * {@code oembed_cache} posts {@code cachePosts} reads and writes (none: an embed without a post is not cached).
     */
    public EmbedShortcode(
            OEmbed oembed,
            ThemeSupports theme,
            EmbedCache cache,
            OEmbedCachePosts cachePosts,
            Supplier<Optional<SiteId>> site,
            OptionStore options,
            int maxFetches) {
        this.oembed = Objects.requireNonNull(oembed, "oembed");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.cache = Objects.requireNonNull(cache, "cache");
        this.cachePosts = Objects.requireNonNull(cachePosts, "cachePosts");
        this.site = Objects.requireNonNull(site, "site");
        this.options = Objects.requireNonNull(options, "options");
        this.maxFetches = maxFetches;
    }

    /**
     * Runs {@code work} as a step of the content chain for {@code ctx}: inside a render scope, with {@code ctx} as the
     * running step's context and its post (when it names one) as the current post. For the chain beans; no
     * compatibility promise.
     */
    public static <T> T inStep(RenderContext ctx, Supplier<T> work) {
        Objects.requireNonNull(ctx, "ctx");
        return ScopeAccess.run(() -> ShortcodeRendering.with(ctx, () -> {
            if (ctx.post().isEmpty()) {
                return work.get();
            }
            return ScopeAccess.current().withPost(ctx.post(), work);
        }));
    }

    /** The {@code [embed]} shortcode's handler. */
    public String render(Shortcode shortcode) {
        Objects.requireNonNull(shortcode, "shortcode");
        String url = shortcode.content();
        if (ShortcodeValues.phpEmpty(url)) {
            String src = shortcode.attributes().get("src").orElse("");
            if (!ShortcodeValues.phpEmpty(src)) {
                url = src;
            }
        }
        if (ShortcodeValues.phpEmpty(url)) {
            return "";
        }
        return embed(shortcode.attributes(), url, true);
    }

    /**
     * Writes the cache changes the render scope has collected (one write per post): the end of the content's embed
     * steps ({@code AutoEmbedFilter} calls it after autoembed, so a render's {@code [embed]} and autoembed writes go
     * together).
     */
    public void flush() {
        cache.flush();
    }

    /**
     * {@code autoembed(content)}: the URLs alone on a line or in a paragraph embedded, unknown ones left as written.
     */
    public String autoembed(String content) {
        return AutoEmbed.apply(content, url -> embed(ShortcodeAttributes.empty(), url, false));
    }

    private String embed(ShortcodeAttributes raw, String given, boolean linkIfUnknown) {
        Map<String, PhpValue> attrs = attributes(raw);
        String url = given.replace("&amp;", "&");
        boolean dimensions = !ShortcodeValues.phpEmpty(raw.get("width").orElse(""))
                && !ShortcodeValues.phpEmpty(raw.get("height").orElse(""));
        Optional<EmbedHandlers.Handled> handled = EmbedHandlers.matchInContent(
                url,
                dimensions
                        ? OptionalLong.of(
                                ShortcodeValues.intval(raw.get("width").get()))
                        : OptionalLong.empty(),
                dimensions
                        ? OptionalLong.of(
                                ShortcodeValues.intval(raw.get("height").get()))
                        : OptionalLong.empty());
        if (handled.isPresent()) {
            return switch (handled.get()) {
                case EmbedHandlers.Shortcode text -> text.html();
                case EmbedHandlers.YouTube youtube -> autoembed(youtube.watchUrl());
            };
        }
        if (ownSite(url)) {
            return fallback(url, linkIfUnknown);
        }
        RenderScope scope = ScopeAccess.current();
        Optional<RenderPost> post = scope.currentPost();
        String key = EmbedCache.key(url, attrs);
        // a revision has no cache of its own (its id is no post's: revisions are numbered apart); what it fetches is
        // stored on its post, as WordPress's update_post_meta stores a revision's meta on its parent
        boolean revision = post.map(p -> Players.REVISION.equals(p.type())).orElse(false);
        Optional<PostId> owner = revision ? post.flatMap(RenderPost::parent) : post.map(RenderPost::id);
        // without a post the cache is the site's oembed_cache post named by the key
        Optional<SiteId> postless = post.isEmpty() ? site.get() : Optional.empty();
        EmbedCache.Cached cached = post.isEmpty()
                ? postless.map(on -> cachePost(scope, on, key)).orElse(null)
                : revision ? EmbedCache.Cached.NONE : cache.lookup(post.get().id(), key);
        if (cached != null && cached.usable()) {
            if (EmbedCache.UNKNOWN.equals(cached.value())) {
                return fallback(url, linkIfUnknown);
            }
            return found(cached.value(), scope);
        }
        String html = "";
        if (oembed.hasProvider(url)) {
            Fetches fetches = scope.slot(Fetches.class, Fetches::new);
            if (fetches.count >= maxFetches) {
                return fallback(url, linkIfUnknown);
            }
            fetches.count++;
            html = oembed.html(url, intval(attrs.get("width")), intval(attrs.get("height")))
                    .orElse("");
        }
        boolean got = !ShortcodeValues.phpEmpty(html);
        if (cached != null && owner.isPresent()) {
            if (got) {
                cache.store(owner.get(), key, html);
            } else {
                cache.storeUnknown(owner.get(), key, cached);
            }
        } else if (postless.isPresent()) {
            // what was written is what the next use of the key finds; a write that wrote nothing is read again then,
            // as WordPress looks the post up again on each use and finds none when its insert was lost
            Map<String, EmbedCache.Cached> read = readCachePosts(scope, postless.get());
            if (got) {
                remember(read, key, cachePosts.store(key, html), html);
            } else if (!cached.present()) {
                remember(read, key, cachePosts.storeUnknown(key), EmbedCache.UNKNOWN);
            }
        }
        return got ? found(html, scope) : fallback(url, linkIfUnknown);
    }

    /** The {@code oembed_cache} post named {@code key} as this render scope sees it, read on first use. */
    private EmbedCache.Cached cachePost(RenderScope scope, SiteId on, String key) {
        return readCachePosts(scope, on)
                .computeIfAbsent(
                        key,
                        missing -> cachePosts
                                .find(missing)
                                .map(content -> new EmbedCache.Cached(true, content))
                                .orElse(EmbedCache.Cached.NONE));
    }

    /** Keeps {@code content} as the post named {@code key} when it was written; otherwise forgets what was read. */
    private static void remember(Map<String, EmbedCache.Cached> read, String key, boolean written, String content) {
        if (written) {
            read.put(key, new EmbedCache.Cached(true, content));
        } else {
            read.remove(key);
        }
    }

    /** The cache posts this render scope has read or written for {@code on}, by key. */
    private static Map<String, EmbedCache.Cached> readCachePosts(RenderScope scope, SiteId on) {
        return scope.slot(CachePosts.class, CachePosts::new).sites.computeIfAbsent(on.value(), id -> new HashMap<>());
    }

    /** The shortcode's attributes merged over the embed defaults, in PHP's {@code array_merge} order. */
    private Map<String, PhpValue> attributes(ShortcodeAttributes raw) {
        OptionalInt contentWidth = theme.contentWidth();
        long width = contentWidth.isPresent() && contentWidth.getAsInt() != 0 ? contentWidth.getAsInt() : 500;
        long height = Math.min((long) Math.ceil(width * 1.5), 1000);
        Map<String, PhpValue> attrs = new LinkedHashMap<>();
        attrs.put("width", new PhpInt(width));
        attrs.put("height", new PhpInt(height));
        long next = 0;
        for (ShortcodeAttributes.Entry entry : raw.entries()) {
            String name = switch (entry.key()) {
                case ShortcodeAttributes.Key.Name named -> named.name();
                // array_merge renumbers integer keys from 0
                case ShortcodeAttributes.Key.Index index -> Long.toString(next++);
            };
            attrs.put(name, PhpString.of(entry.value()));
        }
        return attrs;
    }

    private static long intval(PhpValue value) {
        return switch (value) {
            case PhpInt number -> number.value();
            case PhpString text -> ShortcodeValues.intval(text.text());
            default -> 0;
        };
    }

    /** Cached or fetched HTML as WordPress hands it on, queueing {@code wp-embed} for an embedded-content quote. */
    private static String found(String html, RenderScope scope) {
        if (embeddedContentQuote(html)) {
            scope.assets().enqueueScript("wp-embed");
        }
        return html;
    }

    /**
     * Whether a {@code <blockquote} followed by white space has {@code wp-embedded-content} before the next {@code >}.
     */
    static boolean embeddedContentQuote(String html) {
        String tag = "<blockquote";
        String marker = "wp-embedded-content";
        int n = html.length();
        int gt = -1;
        int found = -1;
        int at = html.indexOf(tag);
        while (at >= 0) {
            int start = at + tag.length();
            if (start < n && AutoEmbed.space(html.charAt(start))) {
                if (gt < start) {
                    gt = html.indexOf('>', start);
                    if (gt < 0) {
                        gt = n;
                    }
                }
                if (found < start) {
                    found = html.indexOf(marker, start);
                    if (found < 0) {
                        return false;
                    }
                }
                if (found + marker.length() <= gt) {
                    return true;
                }
            }
            at = html.indexOf(tag, at + 1);
        }
        return false;
    }

    /** The answer for a URL that was not embedded. */
    private static String fallback(String url, boolean linkIfUnknown) {
        if (!linkIfUnknown) {
            return url;
        }
        return "<a href=\"" + KSES.escUrl(url) + "\">" + Kses.escAttr(url) + "</a>";
    }

    /** Whether the URL's host is the host of the site's {@code home} (ASCII case ignored). */
    private boolean ownSite(String url) {
        Optional<RenderContext> ctx = ShortcodeRendering.current();
        if (ctx.isEmpty()) {
            return false;
        }
        Optional<String> home = options.find(ctx.get().site(), "home")
                .filter(JsonNode::isTextual)
                .map(JsonNode::textValue)
                .map(UrlOptions::untrailingslashit);
        if (home.isEmpty()) {
            return false;
        }
        String own = host(home.get());
        String host = host(url);
        if (own.isEmpty() || own.length() != host.length()) {
            return false;
        }
        for (int i = 0; i < own.length(); i++) {
            if (asciiLower(own.charAt(i)) != asciiLower(host.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static char asciiLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    /** The host of an absolute URL: after {@code ://}, without user information and port; "" when there is none. */
    static String host(String url) {
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return "";
        }
        int start = scheme + 3;
        int end = start;
        while (end < url.length() && "/?#".indexOf(url.charAt(end)) < 0) {
            end++;
        }
        String authority = url.substring(start, end);
        int user = authority.lastIndexOf('@');
        if (user >= 0) {
            authority = authority.substring(user + 1);
        }
        int port = authority.lastIndexOf(':');
        if (port >= 0 && authority.indexOf(']') < port) {
            authority = authority.substring(0, port);
        }
        return authority;
    }

    /** The cache posts a render scope has read or written, by site and key. */
    private static final class CachePosts {
        final Map<Long, Map<String, EmbedCache.Cached>> sites = new HashMap<>();
    }

    /** The provider exchanges a request has started. */
    private static final class Fetches {
        int count;
    }
}
