package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.arc.InstanceHandle;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Finds the render scope of the running request. Inside an active request context it is the request-scoped
 * {@link RequestRenderScope}; outside one (a scheduled job, a test, a command), {@link #run} gives the outermost
 * call a fresh scope that its nested calls share, as one WordPress process would.
 */
public final class ScopeAccess {

    private static final ThreadLocal<RequestRenderScope> STANDALONE = new ThreadLocal<>();

    private ScopeAccess() {}

    /**
     * The current scope.
     *
     * @throws IllegalStateException outside a request context and outside {@link #run}
     */
    public static RequestRenderScope current() {
        RequestRenderScope requestScope = fromRequestContext();
        if (requestScope != null) {
            return requestScope;
        }
        RequestRenderScope standalone = STANDALONE.get();
        if (standalone == null) {
            throw new IllegalStateException("no render scope: no request context is active; use ScopeAccess.run");
        }
        return standalone;
    }

    /**
     * Runs {@code work} with a render scope: the request's scope when a request context is active, else the scope of
     * the enclosing {@code run} call, else a fresh scope that lives until {@code work} returns.
     */
    public static <T> T run(Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        if (fromRequestContext() != null || STANDALONE.get() != null) {
            return work.get();
        }
        STANDALONE.set(new RequestRenderScope());
        try {
            return work.get();
        } finally {
            STANDALONE.remove();
        }
    }

    private static RequestRenderScope fromRequestContext() {
        ArcContainer container = Arc.container();
        if (container == null || !container.requestContext().isActive()) {
            return null;
        }
        InstanceHandle<RequestRenderScope> handle = container.instance(RequestRenderScope.class);
        return handle.isAvailable() ? handle.get() : null;
    }
}
