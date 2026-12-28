package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * {@code wp-img-auto-sizes-contain} CSS and the global styles' items ({@link PageGlobalStylesItems#canvas}, which
 * register the {@code global-styles} handle only when there are any) are added to their handles as the head's hooks
 * add them; the auto-sizes CSS is printed once, whether the content filters already queued it or not. The printed
 * handles are kept in the request's {@link PrintedStyles}.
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

    /** The style markup of the canvas page {@code page}; {@code ""} outside a request and outside any render. */
    public String head(PageContext page) {
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
        AssetCollector assets = scope.assets();
        PrintedStyles printed = PrintedStyles.of(scope);
        if (printed.storeBlockRulesOnce()) {
            DuotoneState.of(scope).storeBlockRules(scope.styleStores());
        }
        List<String> handles = queue.canvasQueue(page, assets);
        Map<String, List<String>> added = new LinkedHashMap<>();
        if (assets.inlineStyles(AssetCollector.AUTO_SIZES_HANDLE).isEmpty()) {
            added.put(AssetCollector.AUTO_SIZES_HANDLE, List.of(AssetCollector.AUTO_SIZES_CSS));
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
     * The style markup of a block theme's page printed by a Qute template
     * ({@link PageStyleQueue#slotQueue(PageContext)}): the handles its content queued are left for the footer's late
     * styles; {@code ""} outside a request and outside any render.
     */
    public String slotHead(PageContext page) {
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
        AssetCollector assets = scope.assets();
        PrintedStyles printed = PrintedStyles.of(scope);
        List<String> handles = queue.slotQueue(page);
        Map<String, List<String>> added = new LinkedHashMap<>();
        if (assets.inlineStyles(AssetCollector.AUTO_SIZES_HANDLE).isEmpty()) {
            added.put(AssetCollector.AUTO_SIZES_HANDLE, List.of(AssetCollector.AUTO_SIZES_CSS));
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
     * and stays a file); {@code ""} outside a request and outside any render.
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
            if (!printed.handles().contains(handle)) {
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
