package org.quarkword.front.deployment;

import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;

/**
 * A content filter of the render test that writes what the page's render context says of the request's host: each
 * {@code {request-host}} in the content becomes the host, or {@code (none)}.
 */
@ApplicationScoped
public class RequestHostProbe implements ContentFilter {

    @Override
    public String apply(String html, RenderContext ctx) {
        return html.replace("{request-host}", ctx.requestHost().orElse("(none)"));
    }
}
