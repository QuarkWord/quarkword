package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;

/**
 * The style handles of the registered block types in WordPress's block type registry order, the order a classic
 * theme's page hoists the block styles it queued late: the types as {@link BlockTypeRegistry#all()} holds them (the core
 * types in the core data's order first, then the application's), each type's style handles in their order. A handle
 * belongs to the first type listing it; it is a core block's handle when that type is one of WordPress's own
 * ({@code core/}). The registry is fixed once the application has started, so the order is read once.
 */
@ApplicationScoped
public class BlockRegistryOrder {

    /** Where a handle stands: its rank in the registry order and whether a core block owns it. */
    record Place(int rank, boolean core) {}

    @Inject
    BlockTypeRegistry registry;

    private volatile Map<String, Place> places;

    /** The queued block style handles among {@code handles} that a core block owns, in registry order. */
    public List<String> core(Collection<String> handles) {
        return owned(handles, true);
    }

    /** The queued block style handles among {@code handles} that another block owns, in registry order. */
    public List<String> others(Collection<String> handles) {
        return owned(handles, false);
    }

    /** Whether a registered block type lists {@code handle} among its style handles. */
    public boolean blockStyle(String handle) {
        return handle != null && places().containsKey(handle);
    }

    private List<String> owned(Collection<String> handles, boolean core) {
        Map<String, Place> known = places();
        List<String> out = new ArrayList<>();
        for (String handle : handles) {
            Place place = handle == null ? null : known.get(handle);
            if (place != null && place.core() == core && !out.contains(handle)) {
                out.add(handle);
            }
        }
        out.sort(Comparator.comparingInt(handle -> known.get(handle).rank()));
        return out;
    }

    private Map<String, Place> places() {
        Map<String, Place> read = places;
        if (read == null) {
            Map<String, Place> built = new HashMap<>();
            int rank = 0;
            for (BlockType type : registry.all()) {
                boolean core = type.name().startsWith("core/");
                for (String handle : type.styleHandles()) {
                    if (handle != null && built.putIfAbsent(handle, new Place(rank, core)) == null) {
                        rank++;
                    }
                }
            }
            read = Map.copyOf(built);
            places = read;
        }
        return read;
    }
}
