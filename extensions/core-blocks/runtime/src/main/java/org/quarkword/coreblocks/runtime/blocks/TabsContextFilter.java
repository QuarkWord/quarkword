package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code render_block_context} filter of the tabs block, at priority 10 after the template and gallery
 * filters. Before a tabs block's inner blocks render, it gets:
 *
 * <ul>
 *   <li>{@code core/tabs-id}: the saved {@code anchor} as saved (an empty one included), or, when there is none,
 *       {@code tabs_<n>} from the request's shared id counter. QuarkWord reads an anchor saved as a list or an object
 *       as none; WordPress stops the page with a type error.
 *   <li>{@code core/tabs-list}: the id of each {@code core/tab-panel} of its first {@code core/tab-panels} block, in
 *       order: the panel's saved anchor in its PHP text form when it is not empty as PHP reads it, else
 *       {@code <tabs-id>-tab-<i>} ({@code tab-<i>} for an empty tabs id), {@code i} counting the panels. The ids are
 *       kept as they are and escaped once, where they are written; WordPress escapes them here and again where it
 *       writes them.
 * </ul>
 *
 * The tabs id is a node of its own for each block, recorded in the request's {@link TabPanelCounters}: it reaches the
 * block's panels as the same object (a value node's copy is itself), so each panel counts its index in its own tabs
 * block's counter.
 *
 * Like WordPress's filter, it runs whether the tabs type is registered or not.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 2)
public class TabsContextFilter implements BlockContextFilter {

    static final String TABS = "core/tabs";

    static final String TAB_PANELS = "core/tab-panels";

    static final String TAB_PANEL = "core/tab-panel";

    /** The context key of the tabs id. */
    static final String TABS_ID = "core/tabs-id";

    /** The context key of the panels' ids. */
    static final String TABS_LIST = "core/tabs-list";

    @Override
    public ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
        if (!TABS.equals(parsed.name())) {
            return context;
        }
        JsonNode anchor = parsed.attribute("anchor");
        JsonNode tabsId = TabPanelCounters.fresh(
                anchor == null || anchor.isNull() || anchor.isContainerNode()
                        ? JsonNodeFactory.instance.textNode(scope.uniqueId("tabs_"))
                        : anchor);
        context.set(TABS_ID, tabsId);
        context.set(TABS_LIST, panelIds(parsed, PhpValues.phpString(tabsId)));
        TabPanelCounters.of(scope).register(tabsId);
        return context;
    }

    private static ArrayNode panelIds(Block tabs, String tabsId) {
        ArrayNode ids = JsonNodeFactory.instance.arrayNode();
        for (Block inner : tabs.innerBlocks()) {
            if (!TAB_PANELS.equals(inner.name())) {
                continue;
            }
            int index = 0;
            for (Block panel : inner.innerBlocks()) {
                if (!TAB_PANEL.equals(panel.name())) {
                    continue;
                }
                JsonNode anchor = panel.attribute("anchor");
                ids.add(
                        !PhpValues.truthy(anchor)
                                ? TabPanelRenderer.generatedId(tabsId, index)
                                : PhpValues.phpString(anchor));
                index++;
            }
            break;
        }
        return ids;
    }
}
