package org.quarkword.theme.runtime.styles;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;

/**
 * What one request's page has printed of its styles: the handles printed (WordPress's {@code wp_styles()->done}), so
 * a later print skips them, the ones it printed inline, whether the block rules of the duotone support were stored, the
 * handles the page's body had queued when its footer started (WordPress's {@code wp_footer} priority 1) with what the
 * duotone support and the style stores held then, and the handles queued after that while the page rendered, the
 * styles a classic theme's page prints just before {@code </head>}, and
 * the head styles of a block theme's Qute page, taken when its shell printed the head, and whether the page's
 * {@code wp_enqueue_scripts} has run. It lives in the request's render
 * scope and ends with it.
 */
public final class PrintedStyles {

    private final Set<String> handles = new LinkedHashSet<>();
    private final Set<String> inlined = new LinkedHashSet<>();
    private boolean blockRulesStored;
    private List<String> bodyQueue;
    private boolean footerStarted;
    private boolean footerNeverStarted;
    private Set<String> afterFooter = Set.of();
    private Map<String, String> storedAtFooter = Map.of();
    private String duotonePresetsAtFooter = "";
    private String duotoneRulesAtFooter = "";
    private String duotoneFiltersAtFooter = "";
    private String beforeHeadEnd = "";
    private String slotHead;
    private boolean enqueueScriptsRan;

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

    /**
     * Notes what {@code scope}'s page holds when its shell prints its footer (WordPress's {@code wp_footer}): the
     * handles queued, in queue order (the body's queue, as {@code wp_footer} priority 1 reads it), the CSS of the style
     * stores, and the duotone presets, block rules and SVG filters the blocks used so far. Only the first call of a
     * page counts. This is not {@link RenderScope#startFooter()}, which marks WordPress's {@code get_footer} (the
     * footer template's start): the footer hooks run later, when the shell prints its footer.
     */
    public void footerStarted(RenderScope scope) {
        Objects.requireNonNull(scope, "scope");
        if (footerStarted) {
            return;
        }
        footerStarted = true;
        bodyQueue = List.copyOf(scope.assets().styles());
        storedAtFooter = Map.copyOf(new LinkedHashMap<>(scope.assets().storedStyleCss()));
        DuotoneState duotone = DuotoneState.of(scope);
        duotonePresetsAtFooter = duotone.presetsCss();
        duotoneRulesAtFooter = duotone.rulesCss(scope.scriptDebug());
        duotoneFiltersAtFooter = duotone.svgMarkup(scope.scriptDebug());
    }

    /**
     * Notes the handles queued when the page finished rendering, in queue order. The handles not queued when the
     * footer started were queued after WordPress's footer ran ({@link #afterFooter}); when the shell never printed its
     * footer, every one of them was, as on a WordPress template that never calls {@code wp_footer()}.
     */
    public void bodyRendered(List<String> queued) {
        List<String> all = queued == null ? List.of() : List.copyOf(queued);
        if (!footerStarted) {
            footerNeverStarted = true;
            bodyQueue = List.of();
        }
        Set<String> later = new LinkedHashSet<>(all);
        later.removeAll(bodyQueue);
        afterFooter = Set.copyOf(later);
    }

    /** Whether the page finished rendering without its shell printing its footer. */
    boolean footerNeverStarted() {
        return footerNeverStarted;
    }

    /**
     * The CSS of the style stores when the footer started, by handle; {@code current} when the footer has not started
     * (the page is still rendering, or it is not a page this module renders), empty when it never started.
     */
    Map<String, String> storedAtFooter(Map<String, String> current) {
        if (footerStarted) {
            return storedAtFooter;
        }
        return footerNeverStarted ? Map.of() : current;
    }

    /**
     * The duotone presets' custom properties and block rules when the footer started (each {@code ""} when none);
     * {@code current} when the footer has not started, empty when it never started.
     */
    List<String> duotoneAtFooter(List<String> current) {
        if (footerStarted) {
            return List.of(duotonePresetsAtFooter, duotoneRulesAtFooter);
        }
        return footerNeverStarted ? List.of("", "") : current;
    }

    /**
     * The duotone SVG filters when the footer started; {@code current} when it has not started, {@code ""} when it
     * never started.
     */
    public String duotoneFiltersAtFooter(String current) {
        if (footerStarted) {
            return duotoneFiltersAtFooter;
        }
        return footerNeverStarted ? "" : current;
    }

    /** The handles the page's body had queued when its footer started; empty when it was not noted. */
    Optional<List<String>> bodyQueue() {
        return Optional.ofNullable(bodyQueue);
    }

    /**
     * The handles first queued after the page's shell printed its footer, while the page still rendered (every handle
     * when the shell never printed it): WordPress queues them after its footer ran, so they print nowhere.
     */
    Set<String> afterFooter() {
        return afterFooter;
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

    /**
     * Notes that the page's {@code wp_enqueue_scripts} has run: a classic theme's page before its content renders, a
     * block theme's page printed by a Qute template when its shell printed the head. Handles registered after it that
     * WordPress queued at that hook join the queue when they are registered ({@link VariationStylesQueue}).
     */
    public void enqueueScriptsRan() {
        enqueueScriptsRan = true;
    }

    /** Whether the page's {@code wp_enqueue_scripts} has run; never on a block canvas or an isolated render. */
    boolean enqueueScriptsHasRun() {
        return enqueueScriptsRan;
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
