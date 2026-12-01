package org.quarkword.blocksrender.runtime;

import java.util.Optional;
import org.quarkword.core.RenderContext;

/**
 * Whether the request being rendered is served over HTTPS, as WordPress's {@code is_ssl()} answers for the whole PHP
 * request: noted in the render scope when a chain step's render context says so, and read where attachment URLs are
 * written (galleries, players, srcsets, attachment images), which WordPress's {@code wp_get_attachment_url} then
 * writes with {@code https}. Outside a render scope nothing is noted.
 */
public final class SecureRendering {

    private SecureRendering() {}

    /** The scope's flag: once a step saw a secure render context, the rest of the scope renders secure. */
    private static final class Flag {
        boolean secure;
        Optional<String> host = Optional.empty();
    }

    /** Notes {@code ctx}'s scheme in the current render scope. */
    public static void note(RenderContext ctx) {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        if (ctx.secure() && scope != null) {
            Flag flag = scope.slot(Flag.class, Flag::new);
            flag.secure = true;
            if (ctx.requestHost().isPresent()) {
                flag.host = ctx.requestHost();
            }
        }
    }

    /** The host the secure request named, when a render context said; empty outside a render scope. */
    public static Optional<String> requestHost() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope == null ? Optional.empty() : scope.slot(Flag.class, Flag::new).host;
    }

    /** Whether the current render scope renders for a secure request; false outside one. */
    public static boolean secure() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope != null && scope.slot(Flag.class, Flag::new).secure;
    }
}
