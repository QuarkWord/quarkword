package org.quarkword.blocksrender.runtime;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.core.RenderContext;

/**
 * The render context of the {@code do_shortcode} step that is running, for the shortcode handlers, which the shortcode
 * library calls without one: held by the request's render scope, set around each step and restored afterwards (a
 * nested chain run sets its own). Public for the chain beans; no compatibility promise.
 */
public final class ShortcodeRendering {

    private RenderContext context;

    private ShortcodeRendering() {}

    /** Runs {@code work} with {@code context} as the running step's context; call inside a render scope. */
    public static <T> T with(RenderContext context, Supplier<T> work) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(work, "work");
        ShortcodeRendering holder = ScopeAccess.current().slot(ShortcodeRendering.class, ShortcodeRendering::new);
        RenderContext previous = holder.context;
        holder.context = context;
        try {
            return work.get();
        } finally {
            holder.context = previous;
        }
    }

    /** The running step's context; empty outside one (a handler called directly). */
    static Optional<RenderContext> current() {
        return Optional.ofNullable(
                ScopeAccess.current().slot(ShortcodeRendering.class, ShortcodeRendering::new).context);
    }
}
