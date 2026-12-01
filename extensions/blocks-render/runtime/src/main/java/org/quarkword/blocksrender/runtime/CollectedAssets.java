package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * The asset collector of one scope: three ordered queues without duplicates, the inline CSS by handle, the bare
 * support style tags and the footer markup. The stored styles are read from the scope's style stores when printed.
 */
final class CollectedAssets implements AssetCollector {

    private static final Logger LOG = Logger.getLogger(CollectedAssets.class);

    private final StyleStores stores;
    private final boolean prettify;
    private final Set<String> styles = new LinkedHashSet<>();
    private final Set<String> scripts = new LinkedHashSet<>();
    private final Set<String> modules = new LinkedHashSet<>();
    private final Map<String, List<String>> inline = new LinkedHashMap<>();
    private final List<SupportStyle> supportStyles = new ArrayList<>();
    private final List<String> footerMarkup = new ArrayList<>();

    private record SupportStyle(String css, int priority) {}

    /**
     * @param stores the scope's style stores, read when the stored styles are printed
     * @param prettify whether the stored styles print prettified, WordPress's {@code SCRIPT_DEBUG}
     */
    CollectedAssets(StyleStores stores, boolean prettify) {
        this.stores = Objects.requireNonNull(stores, "stores");
        this.prettify = prettify;
    }

    @Override
    public void enqueueStyle(String handle) {
        styles.add(withoutArgs(handle));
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
        if (StoredStyles.hasStyleCloser(css)) {
            LOG.debugf("wp_add_inline_style: do not pass <style> tags to the inline style of \"%s\"", handle);
        }
        StoredStyles.inlineData(css)
                .ifPresent(data ->
                        inline.computeIfAbsent(handle, k -> new ArrayList<>()).add(data));
    }

    @Override
    public void addSupportStyle(String css, int priority) {
        supportStyles.add(new SupportStyle(Objects.requireNonNull(css, "css"), priority));
    }

    @Override
    public void addFooterMarkup(String html) {
        footerMarkup.add(Objects.requireNonNull(html, "html"));
    }

    @Override
    public String printStoredStyles() {
        return printStoredStyles(Set.of());
    }

    /** {@link #printStoredStyles()} without the handles of {@code skipped}, which a page prints elsewhere. */
    String printStoredStyles(Set<String> skipped) {
        // the stores are enqueued last, as wp_enqueue_stored_styles runs after every block has enqueued; a handle a
        // block enqueued earlier keeps its place in the queue
        Map<String, String> storeCss = new LinkedHashMap<>();
        StoredStyles.coreCss(stores, prettify).ifPresent(css -> storeCss.put(StoredStyles.CORE_HANDLE, css));
        storeCss.putAll(StoredStyles.otherStores(stores, prettify));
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
                StoredStyles.inlineData(stored).ifPresent(css::add);
            }
            out.append(StoredStyles.inlineStyleTag(handle, css));
        }
        return out.toString();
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
    public List<String> footerMarkup() {
        return List.copyOf(footerMarkup);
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

    /** The inline CSS added to {@code handle}, in order (for the module's tests). */
    List<String> inlineStyles(String handle) {
        return List.copyOf(inline.getOrDefault(handle, List.of()));
    }
}
