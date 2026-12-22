package org.quarkword.core.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.core.RemovedFilters;

/**
 * The removed callbacks of the current request, kept in a request-scoped holder that is reached only while a request
 * context is active: outside one nothing is removed and nothing throws.
 */
@ApplicationScoped
public class DefaultRemovedFilters implements RemovedFilters {

    @Inject
    RequestRemovedHooks hooks;

    @Override
    public void remove(String name) {
        if (name != null && requestActive()) {
            hooks.add(name);
        }
    }

    @Override
    public boolean removed(String name) {
        return name != null && requestActive() && hooks.contains(name);
    }

    private static boolean requestActive() {
        ArcContainer container = Arc.container();
        return container != null && container.requestContext().isActive();
    }
}
