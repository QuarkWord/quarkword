package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code render_block_data} filter of the latest posts, second at priority 10: a saved
 * {@code categories} that is a text PHP reads as non-empty (not {@code ""} or {@code "0"}) becomes the list of one
 * category, {@code [{"id": absint(text)}]}, as the block saved its categories before they were a list ({@code "3"} and
 * {@code "3abc"} name category 3, {@code " "} names none). Any other value is left as saved. Like WordPress's filter,
 * it runs whether the block type is registered or not.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 1)
public class LatestPostsCategoriesFilter implements BlockDataFilter {

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        if (!LatestPostsRenderer.NAME.equals(parsed.name())) {
            return parsed;
        }
        JsonNode categories = parsed.attribute("categories");
        if (categories == null || !categories.isTextual() || !PhpValues.truthy(categories)) {
            return parsed;
        }
        long id = PhpValues.toLong(categories);
        // absint: the absolute value, the integer range's top for its bottom (PHP's float there names no category)
        long absolute = id == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(id);
        ArrayNode list = JsonNodeFactory.instance.arrayNode();
        list.addObject().put("id", absolute);
        return parsed.withAttribute("categories", list);
    }
}
