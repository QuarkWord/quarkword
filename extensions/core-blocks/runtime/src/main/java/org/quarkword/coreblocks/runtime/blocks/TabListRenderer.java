package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/tab-list}, as WordPress's render callback writes it. The first tag of any name with the class
 * {@code wp-block-tab-list} gets {@code aria-label}: the prepared {@code ariaLabel} without its tags (trimmed), or
 * {@code Tabbed content} when it is empty as PHP reads it. Then each {@code button} tag after it, in order and while the
 * tabs block's list of panel ids lasts, gets {@code aria-controls} (the panel's id), the directives that select the tab,
 * {@code data-wp-context} with its index and {@code id="tab__<the panel's id>"}. Content without such a tag comes back
 * as it is.
 */
@ApplicationScoped
public class TabListRenderer implements BlockRenderer {

    static final String NAME = "core/tab-list";

    private static final TagQuery LIST = TagQuery.ofClass("wp-block-tab-list");

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag(LIST)) {
            return content;
        }
        JsonNode label = context.attributes().get("ariaLabel");
        processor.setAttribute(
                "aria-label",
                !PhpValues.truthy(label) ? "Tabbed content" : Kses.stripAllTags(PhpValues.phpString(label), false));
        JsonNode ids = context.blockContext().get(TabsContextFilter.TABS_LIST);
        if (ids != null && ids.isArray()) {
            for (int i = 0; i < ids.size() && processor.nextTag("button"); i++) {
                String id = PhpValues.phpString(ids.get(i));
                processor.setAttribute("aria-controls", id);
                processor.setAttribute("data-wp-bind--aria-selected", "state.isActiveTab");
                processor.setAttribute("data-wp-bind--tabindex", "state.tabIndexAttribute");
                processor.setAttribute("data-wp-context", "{\"tabIndex\":" + i + "}");
                processor.setAttribute("data-wp-on--click", "actions.handleTabClick");
                processor.setAttribute("data-wp-on--keydown", "actions.handleTabKeyDown");
                processor.setAttribute("id", "tab__" + id);
            }
        }
        return processor.getUpdatedHtml();
    }
}
