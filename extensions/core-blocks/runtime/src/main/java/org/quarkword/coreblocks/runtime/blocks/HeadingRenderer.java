package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;

/**
 * {@code core/heading}: WordPress's render callback adds the class {@code wp-block-heading} to the first {@code h1} to
 * {@code h6} tag of the content, wherever it is; later headings are left as they are. Empty content renders empty, and
 * content without a heading tag comes back unchanged.
 */
@ApplicationScoped
public class HeadingRenderer implements BlockRenderer {

    static final String NAME = "core/heading";

    static final String CLASS = "wp-block-heading";

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        return FirstTagClass.add(context.content(), CLASS, FirstTagClass::isHeading);
    }
}
