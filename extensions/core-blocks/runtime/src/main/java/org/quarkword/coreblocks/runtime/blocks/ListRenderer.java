package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;

/**
 * {@code core/list}: WordPress's render callback adds the class {@code wp-block-list} to the first {@code ol} or
 * {@code ul} tag of the content, wherever it is. A nested list is a list block of its own and gets the class from its
 * own render. Empty content renders empty, and content without a list tag comes back unchanged.
 */
@ApplicationScoped
public class ListRenderer implements BlockRenderer {

    static final String NAME = "core/list";

    static final String CLASS = "wp-block-list";

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        return FirstTagClass.add(context.content(), CLASS, FirstTagClass::isList);
    }
}
