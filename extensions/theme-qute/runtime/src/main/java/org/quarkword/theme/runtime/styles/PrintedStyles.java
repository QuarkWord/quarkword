package org.quarkword.theme.runtime.styles;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocksrender.RenderScope;

/**
 * What one request's page has printed of its styles: the handles printed (WordPress's {@code wp_styles()->done}), so
 * a later print skips them, and whether the block rules of the duotone support were stored. It lives in the request's
 * render scope and ends with it.
 */
public final class PrintedStyles {

    private final Set<String> handles = new LinkedHashSet<>();
    private boolean blockRulesStored;

    private PrintedStyles() {}

    /** The record of {@code scope}'s page. */
    public static PrintedStyles of(RenderScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.slot(PrintedStyles.class, PrintedStyles::new);
    }

    /** The printed handles, in print order; a print adds to it. */
    public Set<String> handles() {
        return handles;
    }

    /** Marks the duotone block rules stored; whether they were not stored before. */
    boolean storeBlockRulesOnce() {
        if (blockRulesStored) {
            return false;
        }
        blockRulesStored = true;
        return true;
    }
}
