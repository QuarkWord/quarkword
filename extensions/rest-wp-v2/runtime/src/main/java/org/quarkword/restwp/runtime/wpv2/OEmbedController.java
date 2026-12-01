package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.cache.Cache;
import io.quarkus.cache.CacheName;
import io.quarkus.cache.CaffeineCache;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import org.jboss.logging.Logger;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteDirectory;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.SiteRequest;
import org.quarkword.core.runtime.SiteResolution;
import org.quarkword.oembed.EmbedHandlers;
import org.quarkword.oembed.OEmbed;
import org.quarkword.oembed.OEmbedConfig;
import org.quarkword.posts.PostPermissions;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestRouteProvider;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.PhpValues;
import org.quarkword.restwp.runtime.RestJson;

/**
 * WordPress's oEmbed proxy, {@code GET /oembed/1.0/proxy}, for the block editor's embed previews: a caller with
 * {@code edit_posts} asks for a URL's oEmbed data and gets, in this order, the cached answer for these parameters, a
 * refusal for a URL of this site or a sibling site (no local embed yet), the data of the first allow-listed provider
 * whose scheme matches (fetched through the safe fetcher, its {@code html} rebuilt, titled, filtered unless the
 * provider is trusted, and stripped of newlines; cached for a day), an embed handler's answer as WordPress's
 * {@code [embed]} shortcode runs the handlers (an audio or video file URL gives the shortcode text with the URL escaped
 * for display, the video's sizes when both {@code maxwidth} and {@code maxheight} are more than 0; the leftmost YouTube
 * {@code /v/} or {@code /embed/} URL gives its watch URL, its id URL-encoded, embedded at WordPress's default 500 by
 * 750, else the watch URL itself), or 404 {@code oembed_invalid_url}. The arguments are WordPress's: {@code maxwidth}
 * and {@code maxheight} are declared integers but never type-checked (a non-numeric value reads as 0); a zero or absent
 * size sends the provider the configured defaults. The route exists on a site only while its {@code oembed} feature is
 * on.
 */
@ApplicationScoped
public class OEmbedController implements RestRouteProvider {

    /** The per-site feature: off, every proxy request of the site answers as no route would. */
    public static final String FEATURE = "oembed";

    private static final Logger LOG = Logger.getLogger(OEmbedController.class);

    private static final String FORBIDDEN = "Sorry, you are not allowed to make proxied oEmbed requests.";

    /** WordPress's embed defaults without a content width: the size a YouTube embed URL's watch URL is asked at. */
    private static final long EMBED_WIDTH = 500;

    private static final long EMBED_HEIGHT = 750;

    @Inject
    SiteContext site;

    @Inject
    SiteResolution resolution;

    @Inject
    SiteDirectory sites;

    @Inject
    PostPermissions permissions;

    @Inject
    OEmbed oembed;

    @Inject
    OEmbedConfig config;

    @Inject
    @CacheName("oembed")
    Cache cache;

    /** Right after the index route: WordPress registers the oEmbed namespace before its {@code wp/v2} routes. */
    @Override
    public int order() {
        return 10;
    }

    @Override
    public void register(RouteRegistry routes) {
        ObjectNode url = RestJson.NODES.objectNode();
        url.put("description", "The URL of the resource for which to fetch oEmbed data.");
        url.put("type", "string");
        url.put("format", "uri");
        ObjectNode format = RestJson.NODES.objectNode();
        format.put("description", "The oEmbed format to use.");
        format.put("type", "string");
        format.put("default", "json");
        format.putArray("enum").add("json").add("xml");
        ObjectNode maxwidth = RestJson.NODES.objectNode();
        maxwidth.put("description", "The maximum width of the embed frame in pixels.");
        maxwidth.put("type", "integer");
        maxwidth.put("default", 600);
        ObjectNode maxheight = RestJson.NODES.objectNode();
        maxheight.put("description", "The maximum height of the embed frame in pixels.");
        maxheight.put("type", "integer");
        ObjectNode discover = RestJson.NODES.objectNode();
        discover.put("description", "Whether to perform an oEmbed discovery request for unsanctioned providers.");
        discover.put("type", "boolean");
        discover.put("default", true);
        routes.route("oembed/1.0", "/proxy")
                .endpoint(Endpoint.of("GET")
                        .arg(new Arg("url", url, true, Optional.empty(), Arg.Phase.VALIDATE, Optional.empty()))
                        .arg(new Arg(
                                "format",
                                format,
                                false,
                                Optional.of(TextNode.valueOf("json")),
                                Arg.Phase.VALIDATE,
                                Optional.empty()))
                        .arg(size("maxwidth", maxwidth, Optional.of(RestJson.NODES.numberNode(600))))
                        .arg(size("maxheight", maxheight, Optional.empty()))
                        .arg(new Arg(
                                "discover",
                                discover,
                                false,
                                Optional.of(BooleanNode.TRUE),
                                Arg.Phase.VALIDATE,
                                Optional.empty()))
                        .permission(this::mayProxy)
                        .handler(this::proxy)
                        .build())
                .register();
    }

    /** A size argument as WordPress declares it: an integer that is never type-checked, read as its absolute value. */
    private static Arg size(String name, ObjectNode schema, Optional<JsonNode> defaultValue) {
        return new Arg(
                name,
                schema,
                false,
                defaultValue,
                Arg.Phase.VALIDATE,
                Optional.of(value -> RestJson.NODES.numberNode(Math.abs(PhpValues.toLong(value)))),
                Optional.of(value -> true));
    }

    private PermissionResult mayProxy(RestRequest request) {
        if (!site.features().isEnabled(FEATURE)) {
            return PermissionResult.denied(
                    RestError.of("rest_no_route", "No route was found matching the URL and request method.", 404));
        }
        return permissions.canType(request.identity(), "edit_posts", "post")
                ? PermissionResult.allowed()
                : PermissionResult.denied(RestError.of("rest_forbidden", FORBIDDEN, request.authCode()));
    }

    private RestResponse proxy(RestRequest request) {
        String url = request.param("url").map(PhpValues::toPhpString).orElse("");
        long maxwidth = request.param("maxwidth").map(PhpValues::toLong).orElse(0L);
        OptionalLong maxheight = request.param("maxheight")
                .map(value -> OptionalLong.of(PhpValues.toLong(value)))
                .orElse(OptionalLong.empty());
        String key = cacheKey(request);
        CaffeineCache caffeine = cache.as(CaffeineCache.class);
        CompletableFuture<ObjectNode> cached = caffeine.getIfPresent(key);
        if (cached != null) {
            try {
                return RestResponse.ok(cached.get().deepCopy());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException e) {
                LOG.debugf("oEmbed cache entry failed: %s", e.getMessage());
            }
        }
        if (ownSite(url)) {
            throw notFound();
        }
        long width = maxwidth > 0 ? maxwidth : config.defaultWidth();
        long height =
                maxheight.isPresent() && maxheight.getAsLong() > 0 ? maxheight.getAsLong() : config.defaultHeight();
        Optional<ObjectNode> data = oembed.data(url, width, height);
        if (data.isPresent()) {
            caffeine.put(key, CompletableFuture.completedFuture(data.get().deepCopy()));
            return RestResponse.ok(data.get());
        }
        // the video handler writes the sizes only when both were sent and are more than 0
        boolean sized = maxwidth > 0 && maxheight.isPresent() && maxheight.getAsLong() > 0;
        Optional<EmbedHandlers.Handled> handled = EmbedHandlers.matchInContent(
                url,
                sized ? OptionalLong.of(maxwidth) : OptionalLong.empty(),
                sized ? maxheight : OptionalLong.empty());
        if (handled.isPresent()) {
            String html = switch (handled.get()) {
                case EmbedHandlers.Shortcode shortcode -> shortcode.html();
                // WordPress autoembeds the watch URL with the embed defaults; the URL as it was when that fails
                case EmbedHandlers.YouTube youtube ->
                    oembed.html(youtube.watchUrl(), EMBED_WIDTH, EMBED_HEIGHT).orElse(youtube.watchUrl());
            };
            ObjectNode answer = RestJson.NODES.objectNode();
            answer.put("provider_name", "Embed Handler");
            answer.put("html", html);
            answer.putArray("scripts");
            return RestResponse.ok(answer);
        }
        throw notFound();
    }

    /**
     * Whether {@code url} names this site (its domain, and a path under the site's) or another site of the network
     * (one the site resolvers answer for, whose domain is the URL's host): such URLs are not proxied.
     */
    private boolean ownSite(String url) {
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            return false;
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty()) {
            return false;
        }
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        SiteInfo current = site.site();
        if (host.equalsIgnoreCase(current.domain()) && (path + "/").startsWith(current.path())) {
            return true;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
        Optional<SiteId> sibling = resolution.resolve(new SiteRequest(scheme, host, uri.getPort(), path));
        return sibling.flatMap(sites::find)
                .map(info -> host.equalsIgnoreCase(info.domain()))
                .orElse(false);
    }

    /** The site and every request parameter after defaults and sanitization but {@code _wpnonce}, by name. */
    private String cacheKey(RestRequest request) {
        StringBuilder key = new StringBuilder();
        key.append(site.siteId().value());
        for (String name : new TreeSet<>(request.paramNames())) {
            if (name.equals("_wpnonce")) {
                continue;
            }
            key.append('\n').append(name).append('=');
            request.param(name).ifPresent(value -> key.append(value.toString()));
        }
        return key.toString();
    }

    private static RestException notFound() {
        return new RestException(RestError.of("oembed_invalid_url", "Not Found", 404));
    }
}
