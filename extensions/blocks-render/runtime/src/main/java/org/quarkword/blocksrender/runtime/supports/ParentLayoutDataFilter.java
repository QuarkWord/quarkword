package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code wp_add_parent_layout_to_parsed_block}: a block nested in one whose parsed {@code layout} attribute
 * is set gets that raw value as its {@code parentLayout} (an extra top-level key of the parsed block, printed after
 * {@code innerContent}). The type's default layout never counts, so the children of a {@code core/columns} without a
 * layout attribute get none. The child layout support reads it for the grid's column width.
 */
@ApplicationScoped
@Priority(SupportOrder.DATA_PARENT_LAYOUT)
public class ParentLayoutDataFilter implements BlockDataFilter {

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        if (parent.isEmpty()) {
            return parsed;
        }
        JsonNode layout = layout(parent.get().parsedBlock(), scope);
        return layout == null ? parsed : parsed.withExtra(ChildLayout.PARENT_LAYOUT, layout);
    }

    /**
     * The parent's set {@code layout} attribute, or null. Siblings share their parent's parsed block, so the last
     * parent's value is kept on the scope instead of copying its attributes once per child.
     */
    private static JsonNode layout(Block parent, RenderScope scope) {
        LastParent last = scope.slot(LastParent.class, LastParent::new);
        if (last.block != parent) {
            JsonNode layout = parent.isFreeform() ? null : parent.attributes().get("layout");
            last.block = parent;
            last.layout = layout == null || layout.isNull() ? null : layout;
        }
        return last.layout;
    }

    /** The last parent block seen in the scope and its layout attribute. */
    private static final class LastParent {
        private Block block;
        private JsonNode layout;
    }
}
