package org.quarkword.blocksrender.runtime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The attributes each block type may bind, WordPress 7.1.3's {@code get_block_bindings_supported_attributes} without
 * its filters: a fixed table of eight core blocks, and no attribute for every other name. Internal to the module.
 */
final class SupportedBindingAttributes {

    /** The table, in WordPress's order. */
    static final Map<String, List<String>> TABLE;

    static {
        Map<String, List<String>> table = new LinkedHashMap<>();
        table.put("core/paragraph", List.of("content"));
        table.put("core/heading", List.of("content"));
        table.put("core/list-item", List.of("content"));
        table.put("core/image", List.of("id", "url", "title", "alt", "caption"));
        table.put("core/button", List.of("url", "text", "linkTarget", "rel"));
        table.put("core/post-date", List.of("datetime"));
        table.put("core/navigation-link", List.of("url"));
        table.put("core/navigation-submenu", List.of("url"));
        TABLE = Collections.unmodifiableMap(table);
    }

    private SupportedBindingAttributes() {}

    /** The attributes {@code blockName} may bind, in WordPress's order; empty for any other name, null included. */
    static List<String> of(String blockName) {
        if (blockName == null) {
            return List.of();
        }
        return TABLE.getOrDefault(blockName, List.of());
    }
}
