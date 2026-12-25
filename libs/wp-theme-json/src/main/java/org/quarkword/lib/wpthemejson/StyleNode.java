package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;

/**
 * One node of a theme.json tree that WordPress writes CSS for: a style node (the root styles, an element, a block, or a
 * block's pseudo class, custom state, viewport or element) or a setting node (the root settings or a block's).
 * Immutable: the trees are copied in and out.
 *
 * @param path the keys leading to the node's data in the tree
 * @param selector the node's selector, or {@code null} for a setting node of a block type that is not registered
 * @param mediaQuery the media query of a viewport node, or {@code null}
 * @param name the block type of a block node, or {@code null}
 * @param selectors the block type's feature selectors (with a pseudo node's pseudo class appended), or {@code null}
 * @param variations the block style variations of a block node (each with its name, path and selector), filled only
 *     when asked for
 */
public record StyleNode(
        List<String> path,
        String selector,
        String mediaQuery,
        String name,
        JsonNode selectors,
        List<StyleNode> variations) {

    public StyleNode {
        path = List.copyOf(Objects.requireNonNull(path, "path"));
        selectors = selectors == null ? null : PhpArrays.copy(selectors);
        variations = List.copyOf(Objects.requireNonNull(variations, "variations"));
    }

    /** The feature selectors, a copy, or {@code null}. */
    @Override
    public JsonNode selectors() {
        return selectors == null ? null : PhpArrays.copy(selectors);
    }
}
