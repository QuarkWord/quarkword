package org.quarkword.blocksrender.runtime;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.core.RenderContext;

/**
 * The render context of the {@code do_shortcode} step that is running, for the shortcode handlers, which the shortcode
 * library calls without one: the request's render scope holds it as the running step's context, set around each step
 * and restored afterwards (a nested chain run sets its own), and notes it as it notes every render context
 * ({@link org.quarkword.blocksrender.RenderScope#renderContext()}). Public for the chain beans; no compatibility
 * promise.
 */
public final class ShortcodeRendering {

    private ShortcodeRendering() {}

    /** Runs {@code work} with {@code context} as the running step's context; call inside a render scope. */
    public static <T> T with(RenderContext context, Supplier<T> work) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(work, "work");
        return ScopeAccess.currentImpl().withStepContext(context, work);
    }

    /** The running step's context; empty outside one (a handler called directly). */
    static Optional<RenderContext> current() {
        return ScopeAccess.currentImpl().stepContext();
    }
}
