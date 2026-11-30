package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code wp_render_block_style_variation_class_name}: the first instance class of a block style variation
 * in the parsed {@code className} ({@code is-style-}, a name, {@code --} and digits, as the variation styles filter
 * appends it) is added to the first tag of the block's non-empty content. Any class string holding such a token gets
 * it, with or without variation styles, registered block or not; a class already on the tag is not repeated.
 */
@ApplicationScoped
@Priority(SupportOrder.VARIATION_CLASS)
public class VariationClassFilter implements BlockOutputFilter {

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (content.isEmpty()) {
            return content;
        }
        JsonNode className = parsed.attribute("className");
        if (className == null || !className.isTextual() || Supports.phpEmpty(className)) {
            return content;
        }
        String instance = VariationNames.instanceClass(className.textValue());
        if (instance == null) {
            return content;
        }
        return Supports.firstTag(content, processor -> processor.addClass(instance));
    }
}
