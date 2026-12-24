package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * The asset collector of one scope: three ordered queues without duplicates, the inline CSS by handle, the bare
 * support style tags and the footer markup (the last two with their hook priorities, in one insertion order). The
 * stored styles are read from the scope's style stores when printed. A style handle is queued only when the style
 * registry knows it or the scope registered it through {@link #addInlineStyle}; script handles and module ids are
 * queued as given.
 */
final class CollectedAssets implements AssetCollector {

    private static final Logger LOG = Logger.getLogger(CollectedAssets.class);

    private final StyleStores stores;
    private final boolean prettify;
    private final StyleRegistry registry;
    private final Set<String> inlineOnly = new LinkedHashSet<>();
    /** Handles enqueued before anything registered them; WordPress queues one when it is registered. */
    private final Set<String> pending = new LinkedHashSet<>();

    private final Set<String> styles = new LinkedHashSet<>();
    private final Set<String> scripts = new LinkedHashSet<>();
    private final Set<String> modules = new LinkedHashSet<>();
    private final Map<String, List<String>> inline = new LinkedHashMap<>();
    private final List<SupportStyle> supportStyles = new ArrayList<>();
    private final List<FooterItem> footerMarkup = new ArrayList<>();
    /** The block types whose registered styles' inline CSS this scope has added to their handle. */
    private final Set<String> styledTypes = new LinkedHashSet<>();
    /** The count of support styles and footer items added so far: the order of the hooks they stand for. */
    private long added;

    private record SupportStyle(String css, int priority, long order) {}

    private record FooterItem(String html, int priority, long order) {}

    /**
     * @param stores the scope's style stores, read when the stored styles are printed
     * @param prettify whether the stored styles print prettified, WordPress's {@code SCRIPT_DEBUG}
     */
    CollectedAssets(StyleStores stores, boolean prettify) {
        this(stores, prettify, AllHandlesStyleRegistry.INSTANCE);
    }

    /**
     * @param stores the scope's style stores, read when the stored styles are printed
     * @param prettify whether the stored styles print prettified, WordPress's {@code SCRIPT_DEBUG}
     * @param registry the registered style handles; an enqueue of any other handle is dropped
     */
    CollectedAssets(StyleStores stores, boolean prettify, StyleRegistry registry) {
        this.stores = Objects.requireNonNull(stores, "stores");
        this.prettify = prettify;
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /**
     * {@code wp_enqueue_style}: a handle nobody registered is not queued; it joins the queue, at its end, when an
     * {@link #addInlineStyle} of this scope registers it later, as WordPress queues a handle enqueued before its
     * registration.
     */
    @Override
    public void enqueueStyle(String handle) {
        String name = withoutArgs(handle);
        if (inlineOnly.contains(name) || registry.registered(name)) {
            styles.add(name);
        } else {
            pending.add(name);
            LOG.debugf("wp_enqueue_style: the style handle \"%s\" is not registered", name);
        }
    }

    @Override
    public void dequeueStyle(String handle) {
        String name = withoutArgs(handle);
        styles.remove(name);
        pending.remove(name);
    }

    @Override
    public void enqueueScript(String handle) {
        scripts.add(withoutArgs(handle));
    }

    @Override
    public void enqueueScriptModule(String id) {
        modules.add(Objects.requireNonNull(id, "id"));
    }

    /** WordPress splits {@code handle?args} on the first {@code ?} and queues the handle. */
    private static String withoutArgs(String handle) {
        Objects.requireNonNull(handle, "handle");
        int query = handle.indexOf('?');
        return query < 0 ? handle : handle.substring(0, query);
    }

    @Override
    public void addInlineStyle(String handle, String css) {
        Objects.requireNonNull(handle, "handle");
        Objects.requireNonNull(css, "css");
        if (!registry.registered(handle)) {
            // the inline-only handle the callers register first in WordPress (wp_register_style with no source)
            if (inlineOnly.add(handle) && pending.remove(handle)) {
                styles.add(handle);
            }
        }
        if (StoredStyles.hasStyleCloser(css)) {
            LOG.debugf("wp_add_inline_style: do not pass <style> tags to the inline style of \"%s\"", handle);
        }
        StoredStyles.inlineData(css)
                .ifPresent(data ->
                        inline.computeIfAbsent(handle, k -> new ArrayList<>()).add(data));
    }

    @Override
    public void addSupportStyle(String css, int priority) {
        supportStyles.add(new SupportStyle(Objects.requireNonNull(css, "css"), priority, added++));
    }

    @Override
    public void addFooterMarkup(String html) {
        addFooterMarkup(html, 10);
    }

    @Override
    public void addFooterMarkup(String html, int priority) {
        footerMarkup.add(new FooterItem(Objects.requireNonNull(html, "html"), priority, added++));
    }

    @Override
    public String printStoredStyles() {
        return printStoredStyles(Set.of());
    }

    /** {@link #printStoredStyles()} without the handles of {@code skipped}, which a page prints elsewhere. */
    String printStoredStyles(Set<String> skipped) {
        // the stores are enqueued last, as wp_enqueue_stored_styles runs after every block has enqueued; a handle a
        // block enqueued earlier keeps its place in the queue
        Map<String, String> storeCss = storedStyleCss();
        Set<String> queue = new LinkedHashSet<>(styles);
        queue.addAll(storeCss.keySet());
        StringBuilder out = new StringBuilder();
        for (String handle : queue) {
            if (skipped.contains(handle)) {
                continue;
            }
            List<String> css = new ArrayList<>(inline.getOrDefault(handle, List.of()));
            String stored = storeCss.get(handle);
            if (stored != null) {
                css.add(stored);
            }
            out.append(StoredStyles.inlineStyleTag(handle, css));
        }
        return out.toString();
    }

    @Override
    public Map<String, String> storedStyleCss() {
        Map<String, String> raw = new LinkedHashMap<>();
        StoredStyles.coreCss(stores, prettify).ifPresent(css -> raw.put(StoredStyles.CORE_HANDLE, css));
        raw.putAll(StoredStyles.otherStores(stores, prettify));
        Map<String, String> kept = new LinkedHashMap<>();
        raw.forEach((handle, css) -> StoredStyles.inlineData(css).ifPresent(data -> kept.put(handle, data)));
        return kept;
    }

    @Override
    public String printSupportStyles() {
        return printSupportStyles(Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    /**
     * The bare support style tags whose priority is at least {@code from} and below {@code to}, by priority and then
     * in insertion order, each followed by a newline ({@code to} {@link Integer#MAX_VALUE} takes that priority too).
     */
    String printSupportStyles(int from, int to) {
        List<SupportStyle> ordered = new ArrayList<>();
        for (SupportStyle style : supportStyles) {
            if (style.priority() >= from && (style.priority() < to || to == Integer.MAX_VALUE)) {
                ordered.add(style);
            }
        }
        ordered.sort((a, b) -> Integer.compare(a.priority(), b.priority()));
        StringBuilder out = new StringBuilder();
        for (SupportStyle style : ordered) {
            out.append(StoredStyles.supportStyleTag(style.css()));
        }
        return out.toString();
    }

    @Override
    public List<Timed> supportStyleTags() {
        List<Timed> tags = new ArrayList<>(supportStyles.size());
        for (SupportStyle style : supportStyles) {
            tags.add(new Timed(style.priority(), StoredStyles.supportStyleTag(style.css())));
        }
        return List.copyOf(tags);
    }

    @Override
    public List<String> footerMarkup() {
        List<FooterItem> ordered = new ArrayList<>(footerMarkup);
        // a stable sort: the items of one priority keep the order they were added in
        ordered.sort(Comparator.comparingInt(FooterItem::priority));
        List<String> markup = new ArrayList<>(ordered.size());
        for (FooterItem item : ordered) {
            markup.add(item.html());
        }
        return List.copyOf(markup);
    }

    @Override
    public List<Timed> footerItems(boolean withSupportStyles) {
        record Added(long order, Timed item) {}
        List<Added> items = new ArrayList<>();
        for (FooterItem item : footerMarkup) {
            items.add(new Added(item.order(), new Timed(item.priority(), item.html())));
        }
        if (withSupportStyles) {
            for (SupportStyle style : supportStyles) {
                items.add(new Added(
                        style.order(), new Timed(style.priority(), StoredStyles.supportStyleTag(style.css()))));
            }
        }
        items.sort(Comparator.comparingLong(Added::order));
        List<Timed> timed = new ArrayList<>(items.size());
        for (Added each : items) {
            timed.add(each.item());
        }
        return List.copyOf(timed);
    }

    @Override
    public Snapshot snapshot() {
        return new Snapshot(styles.size(), scripts.size(), modules.size());
    }

    @Override
    public void rollbackTo(Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        truncate(styles, snapshot.styles());
        truncate(scripts, snapshot.scripts());
        truncate(modules, snapshot.modules());
    }

    /**
     * Whether this is the first time the block type {@code name} asks for its registered styles' inline CSS in this
     * scope; records it.
     */
    boolean firstStylesOf(String name) {
        return styledTypes.add(name);
    }

    /** Whether the style handle {@code handle} is in the queue. */
    boolean queued(String handle) {
        return styles.contains(withoutArgs(handle));
    }

    /** Whether any queue grew since {@code snapshot}. */
    boolean changedSince(Snapshot snapshot) {
        return styles.size() > snapshot.styles()
                || scripts.size() > snapshot.scripts()
                || modules.size() > snapshot.modules();
    }

    private static void truncate(Set<String> queue, int size) {
        if (queue.size() <= size) {
            return;
        }
        List<String> kept = new ArrayList<>(queue).subList(0, size);
        List<String> copy = List.copyOf(kept);
        queue.clear();
        queue.addAll(copy);
    }

    @Override
    public List<String> styles() {
        return List.copyOf(styles);
    }

    @Override
    public List<String> scripts() {
        return List.copyOf(scripts);
    }

    @Override
    public List<String> scriptModules() {
        return List.copyOf(modules);
    }

    @Override
    public List<String> inlineStyles(String handle) {
        return List.copyOf(inline.getOrDefault(handle, List.of()));
    }
}
