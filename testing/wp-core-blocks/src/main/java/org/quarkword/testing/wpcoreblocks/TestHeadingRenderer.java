package org.quarkword.testing.wpcoreblocks;

import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * Renders {@code core/heading} for tests as WordPress's {@code render_block_core/heading} does: the class
 * {@code wp-block-heading} is added to the first tag of the saved content; content without a tag, {@code ""} included,
 * is returned as it is. One tag processor per call. Not a CDI bean: a test application that wants it declares
 * {@code @ApplicationScoped static class HeadingRenderer extends TestHeadingRenderer {}} in its own test sources, as
 * for {@link CoreBlockFixtures}.
 */
public class TestHeadingRenderer implements BlockRenderer {

    static final String CLASS_NAME = "wp-block-heading";

    @Override
    public String blockName() {
        return "core/heading";
    }

    @Override
    public String render(BlockRenderContext context) {
        HtmlTagProcessor processor = new HtmlTagProcessor(context.content());
        if (processor.nextTag()) {
            processor.addClass(CLASS_NAME);
        }
        return processor.getUpdatedHtml();
    }
}
