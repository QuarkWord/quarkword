package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;
import org.quarkword.theme.PageContext;

/**
 * The styles the head of a block theme's canvas page prints at {@code wp_head} priority 8, as WordPress prints them
 * once the blocks have rendered: the duotone support's block rules are stored in the {@code block-supports} store
 * first (WordPress's {@code wp_enqueue_scripts} 9), then the queue of {@link PageStyleQueue} is printed through
 * {@link StylePrinter}, with the configured inline budget. The stored styles' CSS, the
 * {@code wp-img-auto-sizes-contain} CSS, the declared block styles' CSS that WordPress adds to {@code wp-block-library}
 * ({@link BlockLibraryStyles}) and the global styles' items ({@link PageGlobalStylesItems#canvas}, which register the
 * {@code global-styles} handle only when there are any) are added to their handles as the head's hooks add them;
 * the auto-sizes CSS is printed once, whether the content filters already queued it or not. The printed handles are
 * kept in the request's {@link PrintedStyles}. A block theme's page printed by a Qute template prints its
 * head styles the same way with what had rendered when its shell printed the head ({@link #headReached}), as
 * WordPress's head prints before a PHP template's content; the rest are the footer's late styles ({@link #late}).
 * Outside a request and outside any render nothing was rendered, and the head prints {@code ""}.
 */
@ApplicationScoped
public class BlockCanvasStyles {

    @Inject
    BlockRenders renders;

    @Inject
    PageStyleQueue queue;

    @Inject
    StylePrinter printer;

    @Inject
    PageGlobalStylesItems globalStyles;

    @Inject
    BlockLibraryStyles blockLibrary;

    /** The style markup of the canvas page {@code page}; {@code ""} outside a request and outside any render. */
    public String head(PageContext page) {
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
        return rendered(page, scope, assets -> queue.canvasQueue(page, assets));
    }

    /**
     * Notes that the shell of the page {@code page} prints its head now: on a block theme's page printed by a Qute
     * template, the head's styles are taken at this moment, as WordPress's head prints before a PHP template's
     * content: the styles, block items, duotone presets and stored support styles of the blocks rendered so far (the
     * blocks the shell renders above its head), in the canvas's order ({@link PageStyleQueue#slotQueue(PageContext,
     * AssetCollector)}); {@link #slotHead} then prints them, and the page's {@code wp_enqueue_scripts} counts as run
     * ({@link PrintedStyles#enqueueScriptsRan}). Only the first call of a page counts; nothing happens on
     * another kind of page, outside a request and outside any render.
     */
    public void headReached(PageContext page) {
        if (page == null || !page.blockTheme() || page.canvas()) {
            return;
        }
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing is printed
            return;
        }
        PrintedStyles printed = PrintedStyles.of(scope);
        if (printed.slotHead().isEmpty()) {
            printed.slotHead(rendered(page, scope, assets -> queue.slotQueue(page, assets)));
            // the head's wp_enqueue_scripts has run: what the content registers later joins the queue then
            printed.enqueueScriptsRan();
        }
    }

    /**
     * The style markup of a block theme's page printed by a Qute template: the styles taken when its shell printed the
     * head ({@link #headReached}). A shell that never printed the head printed no style there and queued nothing at
     * the head's hooks, as a PHP template that never calls {@code wp_head()}: {@code ""}, and every style the content
     * queued is left for the footer's late styles. {@code ""} outside a request and outside any render.
     */
    public String slotHead(PageContext page) {
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
        return PrintedStyles.of(scope).slotHead().orElse("");
    }

    /**
     * The style markup of a page whose blocks rendered (so far) in {@code scope}: the duotone support's block rules
     * stored first (WordPress's {@code wp_enqueue_scripts} 9), then the queue {@code queueOf} gives for the request's
     * assets, printed with the auto-sizes CSS, the stored styles' CSS and the global styles' items added to their
     * handles.
     */
    private String rendered(PageContext page, RenderScope scope, Function<AssetCollector, List<String>> queueOf) {
        AssetCollector assets = scope.assets();
        PrintedStyles printed = PrintedStyles.of(scope);
        if (printed.storeBlockRulesOnce()) {
            DuotoneState.of(scope).storeBlockRules(scope.styleStores());
        }
        List<String> handles = queueOf.apply(assets);
        Map<String, List<String>> added = new LinkedHashMap<>();
        if (assets.inlineStyles(AssetCollector.AUTO_SIZES_HANDLE).isEmpty()) {
            added.put(AssetCollector.AUTO_SIZES_HANDLE, List.of(AssetCollector.AUTO_SIZES_CSS));
        }
        // the declared block styles whose generated handle is not registered, after the library's own inline CSS
        List<String> library = blockLibrary.additions();
        if (!library.isEmpty()) {
            added.put(PageStyleQueue.BLOCK_LIBRARY, library);
        }
        assets.storedStyleCss().forEach((handle, css) -> added.put(handle, List.of(css)));
        List<String> items = globalStyles.canvas(page, handles, scope);
        if (!items.isEmpty()) {
            added.put(GlobalStylesSource.GLOBAL_STYLES, items);
        }
        Map<String, String> inlined = printer.inline(handles, page.siteUrl(), printer.limit(), printed.handles());
        printed.inlined(inlined.keySet());
        return printer.print(handles, page.siteUrl(), inlined, printed.handles(), added);
    }

    /**
     * The late styles a block theme's page prints in its footer ({@code print_late_styles}): the handles queued that
     * the head did not print, in queue order, each a file, except that the ones the page's body had queued may be
     * inlined, as {@code wp_maybe_inline_styles} runs again at {@code wp_footer} priority 1 with a fresh budget over
     * every queued handle that still has its file: the stylesheets the head linked count again, smallest first, and
     * the pass stops at the first that would pass the budget (a handle queued while the footer prints comes after it
     * and stays a file). A handle first queued after the shell printed its footer prints nowhere, as WordPress queues
     * it after its footer ran; {@code ""} outside a request and outside any render.
     */
    public String late(PageContext page) {
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
        PrintedStyles printed = PrintedStyles.of(scope);
        List<String> handles = new ArrayList<>();
        for (String handle : scope.assets().styles()) {
            // a handle first queued after the shell printed its footer was queued after WordPress's footer ran
            if (!printed.handles().contains(handle) && !printed.afterFooter().contains(handle)) {
                handles.add(handle);
            }
        }
        // wp_maybe_inline_styles at wp_footer 1: every queued handle that still has its file, the head's linked ones
        // included (they use up the budget again), then the late handles the body queued; only the late ones print
        List<String> body = printed.bodyQueue().orElse(List.of());
        List<String> candidates = new ArrayList<>();
        for (String handle : printed.handles()) {
            if (!printed.inlined().contains(handle)) {
                candidates.add(handle);
            }
        }
        List<String> early = new ArrayList<>();
        for (String handle : handles) {
            if (body.contains(handle)) {
                early.add(handle);
                candidates.add(handle);
            }
        }
        Map<String, String> inlined =
                new LinkedHashMap<>(printer.inline(candidates, page.siteUrl(), printer.limit(), printed.inlined()));
        inlined.keySet().retainAll(early);
        return printer.print(handles, page.siteUrl(), inlined, printed.handles());
    }
}
