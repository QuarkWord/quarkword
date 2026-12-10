package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * {@code core/tabs}, as WordPress's render callback writes it, from the context {@link TabsContextFilter} gave the
 * block. A tabs id that is empty as PHP reads it ({@code ""}, {@code "0"}, {@code 0}, {@code false}) renders nothing.
 * Otherwise the {@code core/tabs} state gets the panels' ids under the tabs id (as a PHP array key: a number by its
 * integer part, {@code true} as {@code 1}), void content included, and the first tag of any name with the class
 * {@code wp-block-tabs} gets {@code data-wp-context} (the tabs id as saved and the prepared {@code activeTabIndex}, as
 * {@code wp_json_encode} writes them; when it cannot, an infinite number among them, the tag is left without one),
 * {@code data-wp-init}, {@code data-wp-interactive="core/tabs"} and
 * {@code data-wp-on--keydown}, each replacing a value the tag has; content without such a tag comes back as it is. The
 * view module is queued from the block type's data, as for every block.
 */
@ApplicationScoped
public class TabsRenderer implements BlockRenderer {

    /** The store namespace of the tabs. */
    static final String NAMESPACE = "core/tabs";

    private static final TagQuery TABS = TagQuery.ofClass("wp-block-tabs");

    private final BlockRenders renders;

    @Inject
    public TabsRenderer(BlockRenders renders) {
        this.renders = Objects.requireNonNull(renders, "renders");
    }

    @Override
    public String blockName() {
        return TabsContextFilter.TABS;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode blockContext = context.blockContext();
        JsonNode tabsId = blockContext.get(TabsContextFilter.TABS_ID);
        if (tabsId == null || !PhpValues.truthy(tabsId)) {
            return "";
        }
        JsonNode ids = blockContext.get(TabsContextFilter.TABS_LIST);
        ObjectNode state = JsonNodeFactory.instance.objectNode();
        state.set(
                TabPanelCounters.phpKey(tabsId),
                ids != null && ids.isArray() ? ids : JsonNodeFactory.instance.arrayNode());
        renders.scope().interactivity().mergeState(NAMESPACE, state);

        String content = context.content();
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag(TABS)) {
            return content;
        }
        JsonNode active = context.attributes().get("activeTabIndex");
        ObjectNode tabsContext = JsonNodeFactory.instance.objectNode();
        tabsContext.set("tabsId", tabsId);
        tabsContext.set("activeTabIndex", active == null ? JsonNodeFactory.instance.numberNode(0) : active);
        // a value PHP cannot encode (an infinite number) makes wp_json_encode give false, which removes the attribute
        PhpJsonEncode.tryEncode(tabsContext)
                .ifPresentOrElse(
                        json -> processor.setAttribute("data-wp-context", json),
                        () -> processor.removeAttribute("data-wp-context"));
        processor.setAttribute("data-wp-init", "callbacks.onTabsInit");
        processor.setAttribute("data-wp-interactive", NAMESPACE);
        processor.setAttribute("data-wp-on--keydown", "actions.handleTabKeyDown");
        return processor.getUpdatedHtml();
    }
}
