package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's switching on of the submenu's colour support, kept per request.
 *
 * <p>Once a submenu that has a submenu of its own has rendered, WordPress gives the submenu block type colour support
 * for the rest of the request, so every later submenu writes its own colours on its {@code <li>} as well as on its
 * {@code <ul>}. The registered type is never changed here: the switch lives in the request's render scope.
 *
 * <p>WordPress also renders the blocks inside a navigation, a submenu and a navigation link twice and discards the
 * first render, whose side effects stay. QuarkWord renders them once, so before such a block renders its inner blocks
 * (or returns without them) it calls {@link #noteDiscardedRender}: when a submenu inside would have switched the
 * support on during the discarded render, the switch goes on before the kept render, as in WordPress. Such a submenu
 * has a label that is not empty as PHP reads it, renders ({@link NavigationItems#shouldRender}) and has an inner block
 * that writes something: a navigation link or submenu with a label that renders, or any other block. An inner block
 * of another kind that writes nothing (an empty HTML block) is the one case where the switch goes on and WordPress's
 * stays off (core-blocks D78).
 */
final class SubmenuColors {

    static final String SUBMENU = "core/navigation-submenu";
    private static final String LINK = "core/navigation-link";

    /** The request's switch. */
    static final class Switch {
        private boolean on;
    }

    private SubmenuColors() {}

    /** Whether a submenu rendered earlier in the request has switched the colour support on. */
    static boolean on(RenderScope scope) {
        return scope.slot(Switch.class, Switch::new).on;
    }

    /** Switches the colour support on for the rest of the request, as a submenu with a submenu does when it renders. */
    static void switchOn(RenderScope scope) {
        scope.slot(Switch.class, Switch::new).on = true;
    }

    /**
     * The trace of WordPress's discarded render of {@code inner} (a block's inner blocks, as parsed): switches the
     * support on when a submenu anywhere among them would switch it on. Each block is visited once, iteratively, and
     * nothing is visited once the switch is on.
     */
    static void noteDiscardedRender(List<Block> inner, RenderScope scope) {
        Switch state = scope.slot(Switch.class, Switch::new);
        if (state.on) {
            return;
        }
        Deque<Block> pending = new ArrayDeque<>(inner);
        while (!pending.isEmpty()) {
            Block block = pending.pop();
            if (SUBMENU.equals(block.name()) && switchesOn(block, scope)) {
                state.on = true;
                return;
            }
            pending.addAll(block.innerBlocks());
        }
    }

    /** Whether {@code submenu} switches the support on when it renders: it writes an item that has a submenu. */
    private static boolean switchesOn(Block submenu, RenderScope scope) {
        if (!writesItem(submenu, scope)) {
            return false;
        }
        for (Block child : submenu.innerBlocks()) {
            String name = child.name();
            if (name == null) {
                continue;
            }
            if (!SUBMENU.equals(name) && !LINK.equals(name)) {
                return true;
            }
            if (writesItem(child, scope)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a navigation link or submenu writes its {@code <li>}: a text label PHP calls not empty, and it renders.
     */
    private static boolean writesItem(Block item, RenderScope scope) {
        JsonNode label = item.attribute("label");
        if (label == null || !label.isTextual() || !PhpValues.truthy(label)) {
            return false;
        }
        ObjectNode keys = JsonNodeFactory.instance.objectNode();
        for (String key : List.of("kind", "type", "id")) {
            JsonNode value = item.attribute(key);
            if (value != null) {
                keys.set(key, value);
            }
        }
        return NavigationItems.shouldRender(keys, scope);
    }
}
