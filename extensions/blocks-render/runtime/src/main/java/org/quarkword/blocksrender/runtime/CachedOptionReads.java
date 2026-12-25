package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.Arc;
import jakarta.enterprise.inject.Instance;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.OptionStore;
import org.quarkword.core.SiteId;
import org.quarkword.core.runtime.RequestOptionCache;

/**
 * Option reads of the content filters, as WordPress's {@code get_option} reads them: once per request and site (the
 * request's option cache, which keeps a missing option missing and forgets what the request writes), so a filter that
 * runs for every post of a list reads each option once; outside a request, from the store each time.
 */
public final class CachedOptionReads {

    private final OptionStore store;
    private final Instance<RequestOptionCache> cache;

    /**
     * Reads through {@code cache} when a request is active, else from {@code store}; a null cache always reads the
     * store.
     */
    public CachedOptionReads(OptionStore store, Instance<RequestOptionCache> cache) {
        this.store = Objects.requireNonNull(store, "store");
        this.cache = cache;
    }

    /** The option {@code name} (already normalized) of {@code site}; empty when it is not stored. */
    public Optional<JsonNode> find(SiteId site, String name) {
        if (cache != null
                && cache.isResolvable()
                && Arc.container().requestContext().isActive()) {
            return cache.get().get(site, name);
        }
        return store.find(site, name);
    }
}
