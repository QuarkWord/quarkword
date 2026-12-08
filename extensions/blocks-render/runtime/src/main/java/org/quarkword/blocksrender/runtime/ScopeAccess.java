package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.arc.InstanceHandle;
import java.util.Objects;
import java.util.function.Supplier;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleRegistry;

/**
 * Finds the render scope of the running request. Inside an active request context it is the request-scoped
 * {@link RequestRenderScope}; outside one (a scheduled job, a test, a command), {@link #run} gives the outermost
 * call a fresh scope that its nested calls share, as one WordPress process would. That scope's style queue asks the
 * application's {@link StyleRegistry} when the container runs.
 */
public final class ScopeAccess {

    private static final ThreadLocal<RequestRenderScope> STANDALONE = new ThreadLocal<>();

    private ScopeAccess() {}

    /**
     * The current scope.
     *
     * @throws IllegalStateException outside a request context and outside {@link #run}
     */
    public static RenderScope current() {
        return currentImpl();
    }

    /** The current scope as the pipeline uses it (it sets the block to render). */
    static RequestRenderScope currentImpl() {
        RequestRenderScope scope = currentImplOrNull();
        if (scope == null) {
            throw new IllegalStateException("no render scope: no request context is active; use ScopeAccess.run");
        }
        return scope;
    }

    /** The current scope, or null outside a request context and outside {@link #run}. */
    static RequestRenderScope currentImplOrNull() {
        RequestRenderScope requestScope = fromRequestContext();
        if (requestScope != null) {
            return requestScope;
        }
        return STANDALONE.get();
    }

    /**
     * Runs {@code work} with a render scope: the request's scope when a request context is active, else the scope of
     * the enclosing {@code run} call, else a fresh scope that lives until {@code work} returns. The standalone scope
     * is held on the calling thread, so {@code work} must do its rendering on that same thread: a part of it that
     * hops to another thread finds no scope there.
     */
    public static <T> T run(Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        if (fromRequestContext() != null || STANDALONE.get() != null) {
            return work.get();
        }
        return runIn(new RequestRenderScope(styleRegistry()), work);
    }

    /** The application's style registry when the container runs, else one that knows every handle. */
    private static StyleRegistry styleRegistry() {
        ArcContainer container = Arc.container();
        if (container == null) {
            return AllHandlesStyleRegistry.INSTANCE;
        }
        InstanceHandle<StyleRegistry> handle = container.instance(StyleRegistry.class);
        return handle.isAvailable() ? handle.get() : AllHandlesStyleRegistry.INSTANCE;
    }

    /**
     * Runs {@code work} with {@code scope} as the standalone scope of this thread, for callers that keep one scope
     * across several top-level calls outside a request context (tests mirroring one WordPress request). An active
     * request context or an enclosing {@link #run} is left alone.
     */
    static <T> T runIn(RequestRenderScope scope, Supplier<T> work) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(work, "work");
        if (fromRequestContext() != null || STANDALONE.get() != null) {
            return work.get();
        }
        STANDALONE.set(scope);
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
