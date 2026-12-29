package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.ResolvedTemplate;

/**
 * The style queue a page prints at {@code wp_head} priority 8 ({@code wp_print_styles}), in WordPress's order.
 *
 * <p>On the block canvas of a block theme the blocks render before the head, so their handles are queued first:
 * <ol>
 *   <li>{@code wp-img-auto-sizes-contain}, first on every page, content or not;
 *   <li>the handles the request's rendering queued, in the order they were first queued (the empty-template alert's
 *       style before the blocks'), except the two the {@code wp_enqueue_scripts} callbacks of priority 1 queue;
 *   <li>then what the {@code wp_enqueue_scripts} callbacks queue, in their order: at priority 1
 *       {@code block-style-variation-styles} when the rendering added inline CSS to it (the block style variation
 *       instances never queue it themselves) or queued it, and {@code wp-block-custom-css} when the rendering queued
 *       it; at priority 10 {@code wp-block-library}; {@code classic-theme-styles} when neither the theme nor its
 *       parent has a {@code theme.json}; {@code global-styles}; the stored styles with CSS
 *       ({@code core-block-supports}, then {@code wp-style-engine-{store}}); the skip link's style
 *       {@code wp-block-template-skip-link} when the page's block template has content (the empty-template alert
 *       counts, a template without a {@code main} too); the active theme's declared styles.
 * </ol>
 * A handle already queued keeps its first place. The two handles of priority 1 depend on {@code wp-block-library} and
 * {@code global-styles} ({@link GlobalStylesSource}), so those two print just before the first of them.
 *
 * <p>The head of a block theme's page printed by a Qute template has the same order, without the skip link, with what
 * the blocks rendered before the shell printed its head, as WordPress's head prints before a PHP template's content.
 */
@ApplicationScoped
public class PageStyleQueue {

    /** WordPress's shared block library stylesheet. */
    static final String BLOCK_LIBRARY = "wp-block-library";

    /** The skip link's stylesheet. */
    static final String SKIP_LINK = "wp-block-template-skip-link";

    /** The handles queued at {@code wp_enqueue_scripts} priority 1, in that order. */
    private static final List<String> PRIORITY_ONE =
            List.of(GlobalStylesSource.VARIATION_STYLES, GlobalStylesSource.CUSTOM_CSS);

    @Inject
    ThemeStyleSource themeStyles;

    /**
     * The style queue at {@code wp_head} 8 of the block canvas page {@code page}, whose rendering used
     * {@code assets}.
     */
    public List<String> canvasQueue(PageContext page, AssetCollector assets) {
        return queue(
                page.theme().themeJsonLists().present(),
                rendered(assets),
                assets.storedStyleCss().keySet(),
                templateHasContent(page),
                themeStyles.handles());
    }

    /**
     * The style queue at {@code wp_head} 8 of the block theme's page {@code page} printed by a Qute template, as the
     * shell prints its head: WordPress prints that head before the content renders, so what is queued is what the
     * blocks rendered so far queued ({@code assets}: the blocks the shell renders above its head), in the canvas's
     * order, then what the head's hooks queue: {@code wp-block-library}, {@code classic-theme-styles} when neither the
     * theme nor its parent has a {@code theme.json}, {@code global-styles}, the stored styles with CSS and the active
     * theme's declared styles (no skip link: there is no block template). The handles the content queues later print
     * as late styles in the footer; the block-support styles it stores later are not printed.
     */
    public List<String> slotQueue(PageContext page, AssetCollector assets) {
        return queue(
                page.theme().themeJsonLists().present(),
                rendered(assets),
                assets.storedStyleCss().keySet(),
                false,
                themeStyles.handles());
    }

    /**
     * The handles the rendering queued, and the block style variation styles when the rendering added inline CSS to
     * them: WordPress queues that handle at {@code wp_enqueue_scripts} whatever renders, and it prints only with CSS.
     */
    static List<String> rendered(AssetCollector assets) {
        List<String> rendered = assets.styles();
        String variations = GlobalStylesSource.VARIATION_STYLES;
        if (rendered.contains(variations) || assets.inlineStyles(variations).isEmpty()) {
            return rendered;
        }
        List<String> out = new ArrayList<>(rendered);
        out.add(variations);
        return out;
    }

    /**
     * The handles a block canvas's rendering queued ({@link #rendered}), the two that the {@code wp_enqueue_scripts}
     * callbacks of priority 1 queue moved after the others, in their order: those callbacks run after the canvas
     * rendered.
     */
    static List<String> canvasRendered(AssetCollector assets) {
        List<String> rendered = rendered(assets);
        List<String> out = new ArrayList<>(rendered.size());
        for (String handle : rendered) {
            if (!PRIORITY_ONE.contains(handle)) {
                out.add(handle);
            }
        }
        for (String handle : PRIORITY_ONE) {
            if (rendered.contains(handle)) {
                out.add(handle);
            }
        }
        return out;
    }

    /** Whether {@code handle} is one of the two the {@code wp_enqueue_scripts} callbacks of priority 1 queue. */
    static boolean priorityOne(String handle) {
        return PRIORITY_ONE.contains(handle);
    }

    /**
     * The queue for a theme with a {@code theme.json} ({@code themeJson}) whose rendering queued {@code rendered}
     * (with {@link #rendered}'s addition) and stored {@code stored}, with the skip link when {@code skipLink}, and the
     * theme's declared styles {@code themeHandles}.
     */
    static List<String> queue(
            boolean themeJson, List<String> rendered, Set<String> stored, boolean skipLink, List<String> themeHandles) {
        Set<String> queue = new LinkedHashSet<>();
        queue.add(AssetCollector.AUTO_SIZES_HANDLE);
        for (String handle : rendered) {
            if (!PRIORITY_ONE.contains(handle)) {
                queue.add(handle);
            }
        }
        // wp_enqueue_scripts 1: the variation styles, then the blocks' custom CSS
        for (String handle : PRIORITY_ONE) {
            if (rendered.contains(handle)) {
                queue.add(handle);
            }
        }
        queue.add(BLOCK_LIBRARY);
        if (!themeJson) {
            queue.add(HoistedStyles.CLASSIC_THEME_STYLES);
        }
        queue.add(GlobalStylesSource.GLOBAL_STYLES);
        queue.addAll(stored);
        if (skipLink) {
            queue.add(SKIP_LINK);
        }
        queue.addAll(themeHandles);
        return List.copyOf(queue);
    }

    /** The active theme's declared style handles, in enqueue order. */
    public List<String> themeHandles() {
        return themeStyles.handles();
    }

    /**
     * Whether the page's block template has content as WordPress reads it: a template whose content PHP does not
     * take as empty ({@code ""} or {@code "0"}), or the empty-template alert shown in its place.
     */
    static boolean templateHasContent(PageContext page) {
        if (!(page.template() instanceof ResolvedTemplate.Block block)) {
            return false;
        }
        if (block.emptyAlert()) {
            return true;
        }
        String content = block.content();
        return content != null && !content.isEmpty() && !content.equals("0");
    }
}
