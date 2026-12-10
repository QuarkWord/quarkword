package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * {@code core/accordion}, as WordPress's render callback writes it. Content that is empty or {@code "0"} (empty as PHP
 * reads it) comes back as it is. Otherwise the first tag of any name with the class {@code wp-block-accordion} gets
 * {@code data-wp-context='{ "autoclose": <true|false>, "accordionItems": [] }'} (WordPress's own spacing, the prepared
 * {@code autoclose} read as PHP reads it) and {@code data-wp-interactive="core/accordion"}, each replacing a value the
 * tag has; content without such a tag comes back as it is. The view module is queued from the block type's data, as for
 * every block.
 */
@ApplicationScoped
public class AccordionRenderer implements BlockRenderer {

    static final String NAME = "core/accordion";

    /** The store namespace of the accordion and its items. */
    static final String NAMESPACE = "core/accordion";

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        if (isEmpty(content)) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag(TagQuery.ofClass("wp-block-accordion"))) {
            return content;
        }
        boolean autoclose = PhpValues.truthy(context.attributes().get("autoclose"));
        processor.setAttribute("data-wp-context", "{ \"autoclose\": " + autoclose + ", \"accordionItems\": [] }");
        processor.setAttribute("data-wp-interactive", NAMESPACE);
        return processor.getUpdatedHtml();
    }

    /** PHP's {@code empty} of a string: {@code ""} or {@code "0"}. */
    static boolean isEmpty(String content) {
        return content.isEmpty() || content.equals("0");
    }
}
