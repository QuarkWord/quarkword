package org.quarkword.it.coreblocks;

import jakarta.enterprise.context.RequestScoped;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.MainQuery;

/**
 * Test scaffolding, not part of any API: a main query the resource gives a render of its own, in the request that
 * renders. Empty unless the resource set one, so that every other request reads the front end's main query.
 */
@RequestScoped
public class ItMainQuery {

    private Optional<MainQuery> query = Optional.empty();

    /** The main query set in this request; empty when none was set. */
    public Optional<MainQuery> query() {
        return query;
    }

    /** Sets this request's main query, before anything of the render reads it. */
    public void set(MainQuery value) {
        query = Optional.of(Objects.requireNonNull(value, "value"));
    }
}
