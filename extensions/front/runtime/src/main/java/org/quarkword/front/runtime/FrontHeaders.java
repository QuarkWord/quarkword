package org.quarkword.front.runtime;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.front.FrontLinks;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.Viewer;

/**
 * The headers of a front-end answer, as WordPress sends them (no {@code X-Pingback}: QuarkWord has no XML-RPC).
 *
 * <p>Every answer is {@code text/html; charset=UTF-8}. WordPress's no-cache set ({@code Expires} in 1984 and {@code
 * Cache-Control: no-cache, must-revalidate, max-age=0, no-store, private}) goes with an answer to a logged-in viewer,
 * a preview, a 404, a request the 404 decision found missing (even when an {@code error} status then replaced the
 * 404), and a singular request whose post has a password. A preview adds {@code X-Robots-Tag: noindex, nofollow} and
 * {@code Content-Security-Policy: frame-ancestors 'self'}; a redirect is no preview (WordPress redirects a preview
 * only once it stopped being one), so it gets neither, nor the no-cache set for being one. Any other answer carries {@code quarkword.front.cache-control} as
 * its {@code Cache-Control} when that is set. A page (not a redirect, and not an {@code error} status that ends the
 * request) carries the REST API's {@code Link}, then the REST route of the queried post, term or author when its type
 * or taxonomy is in the REST API ({@code rel="alternate"}), then a singular request's shortlink ({@code home/?p=ID},
 * or the home for the static front page) when its type is public. A redirect carries the answer's headers without
 * the links, then {@code X-Redirect-By: QuarkWord} and its {@code Location}.
 */
@RequestScoped
public class FrontHeaders {

    static final String HTML = "text/html; charset=UTF-8";
    static final String EXPIRES = "Wed, 11 Jan 1984 05:00:00 GMT";
    static final String NO_CACHE = "no-cache, must-revalidate, max-age=0, no-store, private";
    static final String REDIRECT_BY = "QuarkWord";

    @Inject
    FrontUrls urls;

    @Inject
    FrontConfig config;

    @Inject
    FrontLinks links;

    /**
     * The headers of the page answering {@code request}; {@code passwordProtected} tells whether the shown post has a
     * password.
     */
    public Map<String, List<String>> of(FrontRequest request, Viewer viewer, boolean passwordProtected) {
        Map<String, List<String>> headers = base(
                request,
                viewer,
                config.cacheControl(),
                passwordProtected,
                request.flags().preview());
        if (DefaultFrontResolver.ENDING.contains(request.status())) {
            return headers;
        }
        List<String> linkHeader = new ArrayList<>();
        linkHeader.add("<" + urls.rest("/") + ">; rel=\"https://api.w.org/\"");
        links.restRoute(request)
                .ifPresent(route -> linkHeader.add(
                        "<" + urls.rest(route) + ">; rel=\"alternate\"; title=\"JSON\"; type=\"application/json\""));
        links.shortlink(request).ifPresent(link -> linkHeader.add("<" + link + ">; rel=shortlink"));
        headers.put("Link", linkHeader);
        return headers;
    }

    /** The headers of {@code redirect} answering {@code request}. */
    public Map<String, List<String>> redirect(
            FrontRequest request, Viewer viewer, boolean passwordProtected, Redirect redirect) {
        Objects.requireNonNull(redirect, "redirect");
        // a redirect answers no preview: WordPress redirects a preview only once it is no longer one (a published post
        // asked for without a valid pair), the other previews being exempt from the canonical redirect
        Map<String, List<String>> headers = base(request, viewer, config.cacheControl(), passwordProtected, false);
        headers.put("X-Redirect-By", List.of(REDIRECT_BY));
        headers.put("Location", List.of(redirect.location()));
        return headers;
    }

    private static Map<String, List<String>> base(
            FrontRequest request,
            Viewer viewer,
            Optional<String> cacheControl,
            boolean passwordProtected,
            boolean preview) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(viewer, "viewer");
        Objects.requireNonNull(cacheControl, "cacheControl");
        Map<String, List<String>> headers = new LinkedHashMap<>();
        boolean noCache = viewer.user().isPresent()
                || preview
                || request.status() == 404
                || (request.flags().is404() && request.query().isPresent())
                || (request.flags().singular() && passwordProtected);
        if (noCache) {
            headers.put("Expires", List.of(EXPIRES));
            headers.put("Cache-Control", List.of(NO_CACHE));
        }
        headers.put("Content-Type", List.of(HTML));
        if (preview) {
            headers.put("X-Robots-Tag", List.of("noindex, nofollow"));
            headers.put("Content-Security-Policy", List.of("frame-ancestors 'self'"));
        }
        if (!noCache && cacheControl.isPresent() && !cacheControl.get().isBlank()) {
            headers.put("Cache-Control", List.of(cacheControl.get()));
        }
        return headers;
    }
}
