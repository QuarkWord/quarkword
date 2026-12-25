package org.quarkword.blocksrender;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Collects what rendering enqueues for the page, in WordPress's order: the style, script and script-module handles
 * blocks enqueue (each at most once, as {@code wp_enqueue_*} queues them), with a snapshot and rollback for a block
 * whose render turns out empty; the inline CSS added to style handles; the bare {@code <style>} tags of
 * {@code wp_enqueue_block_support_styles}; and markup for the end of the body. The stored block-support CSS is read
 * from the scope's style stores when it is printed. A scope has one instance.
 *
 * <p>A style handle is queued only when the {@link StyleRegistry} knows it or {@link #addInlineStyle} registered it,
 * as WordPress drops a handle nobody registered; script handles and module ids are queued as given. The
 * {@code ?args} part of a {@code handle?ver=...} is split off and dropped, where WordPress keeps it as the handle's
 * query arguments. Nothing here prints a {@code <link>} or {@code <script>} tag.
 */
public interface AssetCollector {

    /** The inline-only style WordPress queues first in every page's head, for images whose sizes start with auto. */
    String AUTO_SIZES_HANDLE = "wp-img-auto-sizes-contain";

    /** The CSS of {@link #AUTO_SIZES_HANDLE}. */
    String AUTO_SIZES_CSS = "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}";

    /**
     * Queues a style handle ({@code wp_enqueue_style}); a handle already queued stays where it is, and a handle that
     * is not registered is dropped.
     */
    void enqueueStyle(String handle);

    /**
     * Takes a style handle out of the queue ({@code wp_dequeue_style}); nothing for a handle that is not queued. A
     * renderer that keeps its own block type's handle out of the queue, as WordPress's Query block does when it is
     * not interactive, calls it from a {@link BlockOutputFilter} of its block, after the type's handles were queued.
     */
    void dequeueStyle(String handle);

    /** Queues a script handle ({@code wp_enqueue_script}). */
    void enqueueScript(String handle);

    /** Queues a script module id ({@code wp_enqueue_script_module}). */
    void enqueueScriptModule(String id);

    /**
     * Adds inline CSS to a style handle ({@code wp_add_inline_style}): a handle the registry does not know becomes
     * an inline-only one, as if registered without a source first ({@code wp_register_style(handle, false)}), which
     * is how WordPress's own callers use it. As in WordPress, CSS that holds {@code </style>} loses a
     * wrapping {@code <style>} tag and is trimmed, and CSS that is then empty, or {@code "0"}, is ignored. The handle
     * prints when it is also enqueued.
     */
    void addInlineStyle(String handle, String css);

    /**
     * Adds a bare {@code <style>} tag ({@code wp_enqueue_block_support_styles}) printed at that {@code wp_footer}
     * priority of a classic theme.
     */
    void addSupportStyle(String css, int priority);

    /**
     * Adds markup printed at the end of the body at {@code wp_footer} priority 10, such as a duotone SVG: a callback
     * WordPress hooks while the page renders.
     */
    void addFooterMarkup(String html);

    /**
     * Adds markup printed at the end of the body at that {@code wp_footer} priority, after every item of a lower
     * priority and after the items of its own priority added before it ({@code add_action('wp_footer', ..., priority)}
     * while the page renders). A collector that keeps no priorities adds it as {@link #addFooterMarkup(String)} does.
     */
    default void addFooterMarkup(String html, int priority) {
        addFooterMarkup(html);
    }

    /**
     * The markup of the stored styles as WordPress prints them ({@code wp_enqueue_stored_styles} and the inline
     * style tags): the style queue in enqueue order, with {@code core-block-supports} (the {@code block-supports}
     * store, when it has CSS) and {@code wp-style-engine-{store}} (every other store with CSS, in store creation
     * order) enqueued at the end, as WordPress enqueues the stores after every block has enqueued; a handle a block
     * enqueued earlier keeps its place. A handle prints when it has inline CSS, as
     * {@code <style id="{handle}-inline-css">}, the CSS, a {@code sourceURL} comment and the closing tag. Printing
     * changes nothing.
     */
    String printStoredStyles();

    /** The bare support style tags, by priority and then in insertion order, each followed by a newline. */
    String printSupportStyles();

    /**
     * The bare support style tags ({@code wp_enqueue_block_support_styles}) in insertion order, each with the priority
     * it was added at and its markup as {@link #printSupportStyles} prints it. A collector that keeps none answers an
     * empty list.
     */
    default List<Timed> supportStyleTags() {
        return List.of();
    }

    /**
     * The CSS of the stored-style handles as {@link #printStoredStyles} reads it, keyed by handle in store order:
     * {@code core-block-supports} (the {@code block-supports} store) first when it has CSS, then
     * {@code wp-style-engine-{store}} for every other store with CSS, in store creation order. Each value is the CSS as
     * {@link #addInlineStyle} would keep it; a store whose CSS it would drop is left out. A collector without style
     * stores answers an empty map.
     */
    default Map<String, String> storedStyleCss() {
        return Map.of();
    }

    /**
     * The footer markup in the order {@code wp_footer} prints it: by priority, and within a priority in insertion
     * order.
     */
    List<String> footerMarkup();

    /**
     * The footer markup with its priorities, in insertion order. A collector that keeps no priorities answers its
     * {@link #footerMarkup()}, each at priority 10.
     */
    default List<Timed> footerItems() {
        return footerItems(false);
    }

    /**
     * The items the page's rendering added to {@code wp_footer}, each with its priority, in insertion order: the footer
     * markup and, with {@code supportStyles} (a classic theme's page, where {@code wp_enqueue_block_support_styles}
     * hooks {@code wp_footer}), the bare support style tags as {@link #supportStyleTags()} gives them. A collector that
     * keeps no priorities answers its {@link #footerMarkup()} at priority 10, then its support style tags.
     */
    default List<Timed> footerItems(boolean supportStyles) {
        List<Timed> items = new ArrayList<>();
        for (String html : footerMarkup()) {
            items.add(new Timed(10, html));
        }
        if (supportStyles) {
            items.addAll(supportStyleTags());
        }
        return List.copyOf(items);
    }

    /** The queue lengths now, to roll back to. */
    Snapshot snapshot();

    /** Drops every handle queued since {@code snapshot} was taken; inline CSS, support styles and markup stay. */
    void rollbackTo(Snapshot snapshot);

    /** The queued style handles, in order. */
    List<String> styles();

    /** The inline CSS added to {@code handle} ({@code wp_add_inline_style}), in order; empty when there is none. */
    List<String> inlineStyles(String handle);

    /** The queued script handles, in order. */
    List<String> scripts();

    /** The queued script module ids, in order. */
    List<String> scriptModules();

    /**
     * Markup (a bare support style tag, a footer item) and the {@code wp_head} or {@code wp_footer} priority it prints
     * at.
     */
    record Timed(int priority, String html) {}

    /** The lengths of the three queues at one moment. */
    record Snapshot(int styles, int scripts, int modules) {}
}
