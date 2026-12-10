package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's {@code render_block_data} filter of the gallery, first at priority 10: each image directly inside a
 * gallery whose saved {@code id} is set (anything but missing or null) and whose saved {@code data-id} is not gets a
 * {@code data-id} attribute, the id in PHP's string form ({@code true} gives {@code "1"}, {@code false} {@code ""}, a
 * list or an object {@code "Array"}) escaped as an attribute value ({@code esc_attr}). The image renderer escapes it
 * again when it writes it, as WordPress does, so {@code "a&b"} prints {@code data-id="a&amp;amp;b"}. The value is never
 * looked up. Like WordPress's filter, it runs whether the gallery type is registered or not.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10)
public class GalleryDataFilter implements BlockDataFilter {

    static final String GALLERY = "core/gallery";

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        if (!GALLERY.equals(parsed.name()) || parsed.innerBlocks().isEmpty()) {
            return parsed;
        }
        List<Block> inner = new ArrayList<>(parsed.innerBlocks().size());
        boolean changed = false;
        for (Block child : parsed.innerBlocks()) {
            Block updated = withDataId(child);
            changed |= updated != child;
            inner.add(updated);
        }
        return changed ? parsed.withInnerContent(inner, parsed.innerContent()) : parsed;
    }

    /** {@code image} with its {@code data-id}, or {@code image} itself when it gets none. */
    private static Block withDataId(Block image) {
        if (!ImageRenderer.NAME.equals(image.name())) {
            return image;
        }
        JsonNode id = image.attribute("id");
        JsonNode dataId = image.attribute("data-id");
        if (id == null || id.isNull() || (dataId != null && !dataId.isNull())) {
            return image;
        }
        String text = id.isContainerNode() ? "Array" : PhpValues.scalarString(id);
        return image.withAttribute("data-id", TextNode.valueOf(Kses.escAttr(text)));
    }
}
