package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.DefaultBean;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.phpurl.PagenumLinks;
import org.quarkword.posts.LinkBuilder;

/**
 * The main-query view while no module answers the request's main query (a REST render, a job): no main query, as in
 * WordPress's REST requests; {@code get_pagenum_link} built from the request's own address (the REST route's, for a
 * REST render; an empty one outside an HTTP request); {@code wp_login_url()} in the admin's scheme; no
 * invalid-password notice (a difference from WordPress, which applies its referrer and cookie rule in REST requests
 * too).
 */
@DefaultBean
@ApplicationScoped
public class DefaultMainQueryView implements MainQueryView {

    @Inject
    LinkBuilder links;

    @Inject
    SiteContext site;

    @Inject
    Instance<CurrentVertxRequest> requests;

    @Override
    public Optional<MainQuery> mainQuery() {
        return Optional.empty();
    }

    @Override
    public String pagenumLink(long page) {
        return pagenumLink(links.home(), requestUri(), site.options().string("permalink_structure", ""), page);
    }

    @Override
    public String loginUrl() {
        return loginUrl(links.admin(""));
    }

    @Override
    public boolean passwordFormInvalid(PostId post) {
        return false;
    }

    /**
     * {@code get_pagenum_link(page)} for a request to {@code requestUri} (its path and query as received; empty
     * outside an HTTP request, as WordPress reads a missing {@code REQUEST_URI}), escaped for HTML. WordPress reads
     * {@code REQUEST_URI} as {@code wp_magic_quotes} left it, so the URI is slashed first.
     */
    static String pagenumLink(String home, String requestUri, String permalinkStructure, long page) {
        return PagenumLinks.link(home, addslashes(requestUri), permalinkStructure, page, true);
    }

    /**
     * PHP's {@code addslashes}, as {@code wp_magic_quotes} applies it: a backslash before every {@code '}, {@code "}
     * and backslash, and a NUL byte written {@code \0}.
     */
    static String addslashes(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\'' || c == '"' || c == '\\' || c == '\u0000') {
                if (out == null) {
                    out = new StringBuilder(text.length() + 8).append(text, 0, i);
                }
                out.append('\\').append(c == '\u0000' ? '0' : c);
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? text : out.toString();
    }

    /**
     * {@code wp_login_url()} from the admin root {@code admin_url()} gives: the same scheme and site,
     * {@code wp-login.php}.
     */
    static String loginUrl(String adminRoot) {
        String root = adminRoot.endsWith("/wp-admin/")
                ? adminRoot.substring(0, adminRoot.length() - "wp-admin/".length())
                : adminRoot.endsWith("/") ? adminRoot : adminRoot + "/";
        return root + "wp-login.php";
    }

    /** The current HTTP request's raw path and query as received; empty outside one. */
    private String requestUri() {
        if (Arc.container() == null || !Arc.container().requestContext().isActive() || !requests.isResolvable()) {
            return "";
        }
        RoutingContext context = requests.get().getCurrent();
        if (context == null) {
            return "";
        }
        return rawTarget(context.request());
    }

    /** The request's path as sent, then {@code ?} and its query when it has one. */
    static String rawTarget(HttpServerRequest request) {
        String path = request.path() == null ? "" : request.path();
        String query = request.query();
        return query == null ? path : path + "?" + query;
    }
}
