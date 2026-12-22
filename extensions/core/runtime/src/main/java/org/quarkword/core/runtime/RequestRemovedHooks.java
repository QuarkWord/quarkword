package org.quarkword.core.runtime;

import jakarta.enterprise.context.RequestScoped;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The callback names taken off in the current request; reached only through {@link DefaultRemovedFilters}. */
@RequestScoped
public class RequestRemovedHooks {

    private final Set<String> names = ConcurrentHashMap.newKeySet();

    void add(String name) {
        names.add(name);
    }

    boolean contains(String name) {
        return names.contains(name);
    }
}
