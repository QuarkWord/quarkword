package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleSource.RegisteredStyle;
import org.quarkword.blocksrender.runtime.StyleText;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;
import org.quarkword.theme.PageContext;

/**
 * The styles of a classic theme's page in the shape WordPress 7.1's hoist leaves them. WordPress prints a classic
 * theme's head before the content renders, captures the styles queued later and moves them into the head when the page
 * ends; QuarkWord renders the body first and assembles the same head directly, never rewriting printed markup.
 *
 * <p>At {@code wp_head} priority 8 ({@link #classic}):
 *
 * <ol>
 *   <li>{@code wp-img-auto-sizes-contain}, then, on a block canvas (whose blocks render before the head in WordPress
 *       too), the handles its blocks queued, in the order they were queued;
 *   <li>{@code wp-block-library}: its {@code <link>}, or its inlined stylesheet followed by a blank line and its
 *       {@code sourceURL}; right after it a line feed, the late core block styles in block registry order
 *       ({@link BlockRegistryOrder}) and the library's own inline CSS in a {@code wp-block-library-inline-css-extra}
 *       element, when there are any; then a line feed;
 *   <li>{@code classic-theme-styles} when the theme has no {@code theme.json};
 *   <li>the late styles of other block libraries in registry order, after a line feed, when there are any; then a line
 *       feed where WordPress's block styles placeholder stood and one where its global styles stand (the global styles
 *       themselves are not printed yet);
 *   <li>the skip link's style on a block canvas whose template has content, then the theme's declared styles.
 * </ol>
 *
 * Just before {@code </head>} ({@link #beforeHeadEnd}) come the remaining late styles followed by a line feed: the
 * other handles the body queued, the stored block-support styles, the handles queued while the footer was assembled,
 * then {@code core-block-supports-duotone} with the duotone presets used and the duotone block rules. Stylesheets are
 * inlined in two phases with the configured budget each: the head's queue, then the late handles the body queued;
 * handles queued in the footer stay files.
 */
@ApplicationScoped
public class HoistedStyles {

    /** The extra element's id: the block library's own inline CSS, cut from its stylesheet. */
    static final String LIBRARY_EXTRA = "wp-block-library-inline-css-extra";

    /** The classic theme styles' handle, queued for a classic theme without a {@code theme.json}. */
    static final String CLASSIC_THEME_STYLES = "classic-theme-styles";

    @Inject
    BlockRenders renders;

    @Inject
    PageStyleQueue queues;

    @Inject
    StylePrinter printer;

    @Inject
    BlockRegistryOrder order;

    /**
     * The styles a classic theme's page prints at {@code wp_head} priority 8; what it leaves for the end of the head is
     * kept for {@link #beforeHeadEnd}. {@code ""} outside a request and outside any render.
     */
    public String classic(PageContext page) {
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
        return classic(page, scope.assets());
    }

    /**
     * {@link #classic(PageContext)} for a page whose rendering used {@code assets}, in the current render scope.
     */
    public String classic(PageContext page, AssetCollector assets) {
        RenderScope scope = renders.scope();
        PrintedStyles printed = PrintedStyles.of(scope);
        String site = page.siteUrl();
        boolean canvas = page.canvas();
        if (canvas && printed.storeBlockRulesOnce()) {
            // a canvas renders before the head, so the duotone block rules are stored by then, as in WordPress
            DuotoneState.of(scope).storeBlockRules(scope.styleStores());
        }
        List<String> queued = assets.styles();
        List<String> body = printed.bodyQueue().orElse(queued);

        List<String> early = new ArrayList<>();
        early.add(AssetCollector.AUTO_SIZES_HANDLE);
        if (canvas) {
            early.addAll(body);
        }
        List<String> afterLibrary = new ArrayList<>();
        if (!page.theme().themeJsonLists().present()) {
            afterLibrary.add(CLASSIC_THEME_STYLES);
        }
        List<String> last = new ArrayList<>();
        if (canvas && PageStyleQueue.templateHasContent(page)) {
            last.add(PageStyleQueue.SKIP_LINK);
        }
        last.addAll(queues.themeHandles());

        Set<String> head = new LinkedHashSet<>(early);
        head.add(PageStyleQueue.BLOCK_LIBRARY);
        head.addAll(afterLibrary);
        head.addAll(last);
        List<String> late = new ArrayList<>();
        for (String handle : queued) {
            if (!head.contains(handle) && !late.contains(handle)) {
                late.add(handle);
            }
        }
        List<String> coreLate = order.core(late);
        List<String> otherBlocksLate = order.others(late);
        Set<String> bodySet = new HashSet<>(body);
        List<String> restBody = new ArrayList<>();
        List<String> restFooter = new ArrayList<>();
        for (String handle : late) {
            if (!order.blockStyle(handle)) {
                (bodySet.contains(handle) ? restBody : restFooter).add(handle);
            }
        }

        Map<String, List<String>> added = new LinkedHashMap<>();
        if (assets.inlineStyles(AssetCollector.AUTO_SIZES_HANDLE).isEmpty()) {
            added.put(AssetCollector.AUTO_SIZES_HANDLE, List.of(AssetCollector.AUTO_SIZES_CSS));
        }
        Map<String, String> stored = assets.storedStyleCss();
        stored.forEach((handle, css) -> added.put(handle, List.of(css)));
        List<String> duotone = duotoneCss(scope);
        if (!duotone.isEmpty()) {
            added.put(DuotoneState.HANDLE, duotone);
        }

        // the head's inline phase, then the footer's over the late handles the body queued
        Set<String> done = printed.handles();
        Map<String, String> inlined = new HashMap<>(printer.inline(List.copyOf(head), site, printer.limit(), done));
        Set<String> notAgain = new HashSet<>(done);
        notAgain.addAll(head);
        List<String> lateBody = new ArrayList<>();
        for (String handle : late) {
            if (bodySet.contains(handle)) {
                lateBody.add(handle);
            }
        }
        inlined.putAll(printer.inline(lateBody, site, printer.limit(), notAgain));

        StringBuilder out = new StringBuilder();
        out.append(printer.print(early, site, inlined, done, added));
        out.append(library(site, inlined, done, assets));
        String core = printer.print(coreLate, site, inlined, done, added);
        String extra = extra(assets);
        if (!core.isEmpty() || !extra.isEmpty()) {
            out.append('\n').append(core).append(extra);
        }
        out.append('\n');
        out.append(printer.print(afterLibrary, site, inlined, done, added));
        String others = printer.print(otherBlocksLate, site, inlined, done, added);
        if (!others.isEmpty()) {
            out.append('\n').append(others);
        }
        out.append('\n').append('\n');
        out.append(printer.print(last, site, inlined, done, added));

        List<String> remainder = new ArrayList<>(restBody);
        remainder.addAll(stored.keySet());
        remainder.addAll(restFooter);
        if (!duotone.isEmpty()) {
            remainder.add(DuotoneState.HANDLE);
        }
        String end = printer.print(remainder, site, inlined, done, added);
        printed.beforeHeadEnd(end.isEmpty() ? "" : end + "\n");
        return out.toString();
    }

    /** What a classic theme's page prints just before {@code </head>}; {@code ""} for any other page. */
    public String beforeHeadEnd(PageContext page) {
        try {
            return PrintedStyles.of(renders.scope()).beforeHeadEnd();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
    }

    /**
     * {@code wp-block-library} as the hoist leaves it, without the line feed after its element: the {@code <link>} of a
     * stylesheet that stays a file, or the inlined stylesheet's element, its text followed by a blank line and its
     * {@code sourceURL}. Its own inline CSS is not printed here ({@link #extra}).
     */
    private String library(String site, Map<String, String> inlined, Set<String> done, AssetCollector assets) {
        String handle = PageStyleQueue.BLOCK_LIBRARY;
        if (done.contains(handle)) {
            return "";
        }
        Optional<RegisteredStyle> style = printer.registered(handle, site);
        if (style.isEmpty()) {
            return "";
        }
        done.add(handle);
        String text = inlined.get(handle);
        if (text != null) {
            return "<style id=\"" + handle + "-inline-css\">\n" + StyleText.escape(text) + "\n\n/*# sourceURL="
                    + StyleText.escape(StylePrinter.sourceUrl(style.get())) + " */\n</style>";
        }
        return style.get().src().isPresent() ? StylePrinter.link(style.get(), site) : "";
    }

    /** The block library's own inline CSS, moved to its extra element; {@code ""} when there is none. */
    private static String extra(AssetCollector assets) {
        List<String> css = assets.inlineStyles(PageStyleQueue.BLOCK_LIBRARY);
        if (css == null || css.isEmpty()) {
            return "";
        }
        return "<style id=\"" + LIBRARY_EXTRA + "\">\n" + StyleText.escape(String.join("\n", css)) + "\n/*# sourceURL="
                + PageStyleQueue.BLOCK_LIBRARY + "-inline-css */\n</style>\n";
    }

    /**
     * The inline CSS of {@code core-block-supports-duotone} on a classic theme: the used presets' custom properties,
     * then the duotone block rules (prettified when the scope wants unminified assets); an empty part is left out.
     */
    private static List<String> duotoneCss(RenderScope scope) {
        DuotoneState duotone = DuotoneState.of(scope);
        List<String> css = new ArrayList<>(2);
        String root = duotone.presetsCss();
        if (!root.isEmpty()) {
            css.add(root);
        }
        String rules = duotone.rulesCss(scope.scriptDebug());
        if (!rules.isEmpty()) {
            css.add(rules);
        }
        return css;
    }
}
