package org.quarkword.theme.runtime.styles;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.RenderScope;

/**
 * What one request's page has printed of its styles: the handles printed (WordPress's {@code wp_styles()->done}), so
 * a later print skips them, the ones it printed inline, whether the block rules of the duotone support were stored, the
 * handles the page's body had queued when it finished rendering, the styles a classic theme's page prints just before
 * {@code </head>}, and the head styles of a block theme's Qute page, taken when its shell printed the head. It lives in
 * the request's render scope and ends with it.
 */
public final class PrintedStyles {

    private final Set<String> handles = new LinkedHashSet<>();
    private final Set<String> inlined = new LinkedHashSet<>();
    private boolean blockRulesStored;
    private List<String> bodyQueue;
    private String beforeHeadEnd = "";
    private String slotHead;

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

    /** The handles the head printed inline (WordPress set their {@code src} to false), in print order. */
    Set<String> inlined() {
        return inlined;
    }

    /** Notes handles the head printed inline. */
    void inlined(Set<String> printedInline) {
        if (printedInline != null) {
            inlined.addAll(printedInline);
        }
    }

    /** Notes the handles the page's body had queued when it finished rendering, in queue order. */
    public void bodyRendered(List<String> queued) {
        bodyQueue = queued == null ? List.of() : List.copyOf(queued);
    }

    /** The handles the page's body had queued when it finished rendering; empty when it was not noted. */
    Optional<List<String>> bodyQueue() {
        return Optional.ofNullable(bodyQueue);
    }

    /** The styles printed just before {@code </head>}: what a classic theme's head left for its end. */
    String beforeHeadEnd() {
        return beforeHeadEnd;
    }

    void beforeHeadEnd(String markup) {
        beforeHeadEnd = markup == null ? "" : markup;
    }

    /**
     * The styles of a block theme's Qute page printed when its shell printed the head; empty when the shell has not
     * printed it.
     */
    Optional<String> slotHead() {
        return Optional.ofNullable(slotHead);
    }

    void slotHead(String markup) {
        slotHead = markup == null ? "" : markup;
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
