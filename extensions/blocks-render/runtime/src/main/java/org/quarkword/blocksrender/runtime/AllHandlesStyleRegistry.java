package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.blocksrender.StyleRegistry;

/**
 * The style registry of an application without the core blocks module: every handle counts as registered, so every
 * enqueued handle is queued.
 */
@ApplicationScoped
@DefaultBean
public class AllHandlesStyleRegistry implements StyleRegistry {

    /** The instance used outside the container. */
    static final AllHandlesStyleRegistry INSTANCE = new AllHandlesStyleRegistry();

    @Override
    public boolean registered(String handle) {
        Objects.requireNonNull(handle, "handle");
        return true;
    }
}
