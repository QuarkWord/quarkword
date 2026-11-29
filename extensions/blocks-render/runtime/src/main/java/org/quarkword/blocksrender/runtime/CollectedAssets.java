package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocksrender.AssetCollector;

/** The asset collector of one scope: three ordered queues without duplicates. */
final class CollectedAssets implements AssetCollector {

    private final Set<String> styles = new LinkedHashSet<>();
    private final Set<String> scripts = new LinkedHashSet<>();
    private final Set<String> modules = new LinkedHashSet<>();

    @Override
    public void enqueueStyle(String handle) {
        styles.add(Objects.requireNonNull(handle, "handle"));
    }

    @Override
    public void enqueueScript(String handle) {
        scripts.add(Objects.requireNonNull(handle, "handle"));
    }

    @Override
    public void enqueueScriptModule(String id) {
        modules.add(Objects.requireNonNull(id, "id"));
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
}
