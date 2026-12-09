package org.quarkword.coreblocks.runtime.blocks;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * WordPress's {@code render_block_core/details} filter: in a details block that is closed when the page loads, every
 * {@code img} gets {@code fetchpriority="low"}, replacing a value it has. The block counts as open when its saved
 * {@code showContent} is truthy as PHP reads it, as saved: a value the block's schema rejects ({@code "yes"}) still
 * counts. Like WordPress's filter, it runs whether the details type is registered or not.
 */
@ApplicationScoped
@ForBlock("core/details")
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10)
public class DetailsFilter implements BlockOutputFilter {

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (content.isEmpty() || PhpValues.truthy(parsed.attribute("showContent"))) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        boolean changed = false;
        while (processor.nextTag("img")) {
            processor.setAttribute("fetchpriority", "low");
            changed = true;
        }
        return changed ? processor.getUpdatedHtml() : content;
    }
}
