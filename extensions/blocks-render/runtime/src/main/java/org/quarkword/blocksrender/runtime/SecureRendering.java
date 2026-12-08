package org.quarkword.blocksrender.runtime;

import java.util.Optional;
import org.quarkword.core.RenderContext;

/**
 * Whether the request being rendered is served over HTTPS, as WordPress's {@code is_ssl()} answers for the whole PHP
 * request: the render scope notes every render context a render or a chain step of the request is given, and once one
 * says the request is secure, the attachment URLs written for the rest of the request (galleries, players, srcsets,
 * attachment images) use {@code https}, as WordPress's {@code wp_get_attachment_url} then writes them. Outside a render
 * scope nothing is noted.
 */
public final class SecureRendering {

    private SecureRendering() {}

    /** Notes {@code ctx} in the current render scope, as every render context of the request is noted. */
    public static void note(RenderContext ctx) {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        if (scope != null) {
            scope.noteRenderContext(ctx);
        }
    }

    /** The host the secure request named, when a render context said; empty outside a render scope. */
    public static Optional<String> requestHost() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope == null ? Optional.empty() : scope.secureHost();
    }

    /** Whether the current render scope renders for a secure request; false outside one. */
    public static boolean secure() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope != null && scope.secureNoted();
    }
}
