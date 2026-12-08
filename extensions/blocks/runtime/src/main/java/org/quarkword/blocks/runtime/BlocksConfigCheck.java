package org.quarkword.blocks.runtime;

import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Checks the block settings when the application starts, so a value out of range stops it. */
@Startup
@ApplicationScoped
public class BlocksConfigCheck {

    /** The largest {@code quarkword.blocks.max-query-items}. */
    public static final int MAX_QUERY_ITEMS_LIMIT = 10_000;

    @Inject
    BlocksConfig config;

    @PostConstruct
    void check() {
        maxQueryItems(config.maxQueryItems());
    }

    /**
     * The query item cap, checked.
     *
     * @throws IllegalArgumentException when it is outside 1 to {@value #MAX_QUERY_ITEMS_LIMIT}
     */
    public static int maxQueryItems(int value) {
        if (value < 1 || value > MAX_QUERY_ITEMS_LIMIT) {
            throw new IllegalArgumentException("quarkword.blocks.max-query-items must be between 1 and "
                    + MAX_QUERY_ITEMS_LIMIT + ", not " + value);
        }
        return value;
    }
}
