package org.quarkword.it.coreblocks;

import jakarta.annotation.Priority;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;

/**
 * Test scaffolding, not part of any API: the application's main-query view, except in a request where the resource
 * set a main query of its own ({@link ItMainQuery}): that request reads the set query and its request URI. Every other
 * answer, and every answer of every other request, is the application's own.
 */
@Decorator
@Priority(10)
public abstract class ItMainQueryView implements MainQueryView {

    @Inject
    @Delegate
    @Any
    MainQueryView delegate;

    @Inject
    ItMainQuery given;

    @Override
    public Optional<MainQuery> mainQuery() {
        Optional<MainQuery> set = given.query();
        return set.isPresent() ? set : delegate.mainQuery();
    }

    @Override
    public String requestUri() {
        return given.query().map(MainQuery::requestUri).orElseGet(delegate::requestUri);
    }
}
