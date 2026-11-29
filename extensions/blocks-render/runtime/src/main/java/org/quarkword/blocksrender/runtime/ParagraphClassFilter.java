package org.quarkword.blocksrender.runtime;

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
 * WordPress's {@code block_core_paragraph_add_class}: every rendered paragraph's first {@code <p>} gets the class
 * {@code wp-block-paragraph}, after the classes it has. Empty content stays empty.
 */
@ApplicationScoped
@ForBlock("core/paragraph")
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10)
public class ParagraphClassFilter implements BlockOutputFilter {

    static final String CLASS = "wp-block-paragraph";

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (content.isEmpty()) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag("p")) {
            return content;
        }
        processor.addClass(CLASS);
        return processor.getUpdatedHtml();
    }
}
