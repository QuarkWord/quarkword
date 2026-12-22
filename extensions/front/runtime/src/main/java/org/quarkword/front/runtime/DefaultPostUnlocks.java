package org.quarkword.front.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import org.quarkword.front.PostUnlocks;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.PostSnapshot;

/**
 * {@link PostUnlocks} over the request's {@code Cookie} headers: application-scoped, so that a caller outside a
 * request gets "locked" for a protected post instead of an inactive-context failure; the headers are read only while
 * a request context is active and the request is an HTTP one.
 */
@ApplicationScoped
public class DefaultPostUnlocks implements PostUnlocks {

    @Inject
    PostPassCookies cookies;

    @Inject
    CurrentVertxRequest current;

    @Override
    public boolean unlocked(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        if (!PostPasswords.required(post)) {
            return true;
        }
        List<String> headers = cookieHeaders();
        // no cookie, no unlocking: the cookie's name (which reads the site) is not needed then
        return !headers.isEmpty() && cookies.unlocked(post, headers);
    }

    /** The current HTTP request's {@code Cookie} headers; none outside a request. */
    private List<String> cookieHeaders() {
        if (!Arc.container().requestContext().isActive()) {
            return List.of();
        }
        RoutingContext context = current.getCurrent();
        if (context == null) {
            return List.of();
        }
        return context.request().headers().getAll("Cookie");
    }
}
