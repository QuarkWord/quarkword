package org.quarkword.blocksrender.runtime.supports;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code wp_render_custom_css_class_name}: when the parsed {@code className} is text with a class starting
 * with {@code wp-custom-css-} (found as the elements class filter finds its own), the first tag gets
 * {@code has-custom-css} and then that class, on any block; a class already on the tag is not repeated.
 */
@ApplicationScoped
@Priority(SupportOrder.CUSTOM_CSS_CLASS)
public class CustomCssClassFilter implements BlockOutputFilter {

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        String found = ElementsClassFilter.firstClass(parsed.attribute("className"), CustomCssDataFilter.PREFIX);
        if (found == null) {
            return content;
        }
        return Supports.firstTag(content, processor -> {
            processor.addClass("has-custom-css");
            processor.addClass(found);
        });
    }
}
