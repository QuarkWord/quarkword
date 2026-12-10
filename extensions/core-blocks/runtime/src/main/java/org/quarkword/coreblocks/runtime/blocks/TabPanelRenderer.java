package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * {@code core/tab-panel}, as WordPress's render callback writes it. Each render takes the next index of its counter,
 * whatever the content holds; the first tag of any name with the class {@code wp-block-tab-panel} then keeps its
 * {@code id} when it has one that is not empty as PHP reads it (a bare {@code id} reads {@code 1}), or gets
 * {@code <tabs-id>-tab-<index>} ({@code tab-<index>} without a tabs id); it gets {@code aria-labelledby="tab__<id>"}
 * and {@code data-wp-bind--hidden="!state.isActiveTab"}, each replacing a value it has. Content without such a tag
 * comes back as it is.
 *
 * <p>The counter is the tabs block's own: the panels of each tabs block count from 0, as its tab list's buttons do.
 * WordPress keeps one counter per tabs id for the request, so the panels of a second block with the same anchor (or a
 * tabs id PHP reads as the same key) get ids its buttons do not point to. Panels without a tabs block, and those of a
 * block whose tabs id is empty (which renders nothing), count as in WordPress, on one counter per tabs id for the
 * request. One corner keeps WordPress's numbering: a tabs block nested in another with the same tabs id and the same
 * list of panel ids hands its panels the outer block's context, so they count on with the outer block's panels.
 *
 * <p>The panel's {@code hidden} is bound to a state only the browser computes: the directive processing, which
 * QuarkWord does not run yet, gives every panel {@code hidden}, as in WordPress, and the view module shows the active
 * one.
 */
@ApplicationScoped
public class TabPanelRenderer implements BlockRenderer {

    private static final TagQuery PANEL = TagQuery.ofClass("wp-block-tab-panel");

    private final BlockRenders renders;

    @Inject
    public TabPanelRenderer(BlockRenders renders) {
        this.renders = Objects.requireNonNull(renders, "renders");
    }

    @Override
    public String blockName() {
        return TabsContextFilter.TAB_PANEL;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode tabsId = context.blockContext().get(TabsContextFilter.TABS_ID);
        TabPanelCounters counters = TabPanelCounters.of(renders.scope());
        int index = counters.next(counter(tabsId, counters.blockOf(tabsId)));
        String content = context.content();
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag(PANEL)) {
            return content;
        }
        String saved = processor.getAttribute("id");
        String id;
        boolean generated = false;
        if (saved != null && !saved.isEmpty() && !saved.equals("0")) {
            id = saved;
        } else if (saved == null && processor.hasAttribute("id")) {
            id = "1";
        } else {
            id = generatedId(PhpValues.phpString(tabsId), index);
            generated = true;
        }
        processor.setAttribute("aria-labelledby", "tab__" + id);
        processor.setAttribute("data-wp-bind--hidden", "!state.isActiveTab");
        if (generated) {
            processor.setAttribute("id", id);
        }
        return processor.getUpdatedHtml();
    }

    /** The id of the {@code index}-th panel of the tabs id {@code tabsId} (in its PHP text form) without its own id. */
    static String generatedId(String tabsId, int index) {
        return (tabsId.isEmpty() ? "" : tabsId + "-") + "tab-" + index;
    }

    /**
     * The counter a panel takes its index from: its tabs block's ({@code tabsBlock}, the block whose context filter
     * made the very node {@code tabsId}) when its tabs id is not empty, else the request's counter for its tabs id.
     */
    private static String counter(JsonNode tabsId, String tabsBlock) {
        if (PhpValues.truthy(tabsId) && tabsBlock != null) {
            return "block\u0000" + tabsBlock;
        }
        return "id\u0000" + TabPanelCounters.phpKey(tabsId);
    }
}
