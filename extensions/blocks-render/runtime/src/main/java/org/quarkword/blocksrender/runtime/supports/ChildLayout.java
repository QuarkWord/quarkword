package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * The child layout of a block inside a layout container ({@code style.layout}: self stretch, flex size, grid column
 * and row spans): the {@code wp-container-content-*} class and its rules. Not computed yet: the layout support asks
 * for the class and gets none, so a child's own style rules are not stored. Internal to blocks-render, no
 * compatibility promise.
 */
final class ChildLayout {

    private ChildLayout() {}

    /** The outer classes the child layout of {@code parsed} puts on its first tag; none yet. */
    static List<String> outerClasses(Block parsed, JsonNode style, SettingsSnapshot settings, RenderScope scope) {
        return List.of();
    }
}
