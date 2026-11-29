package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code wp_render_typography_support}, the first {@code render_block} callback: it runs for every block,
 * with or without typography support, on the block's saved attributes. A truthy {@code fitText} attribute enqueues the
 * fit-text script module and puts the interactivity directives on the first tag (a bare {@code data-wp-interactive}
 * unless the tag has a bare one or a value other than {@code ""} and {@code "0"}, then the context, init and style
 * directives), and nothing else happens. Otherwise a custom
 * {@code style.typography.fontSize} that fluid typography turns into a different value is rewritten once in the
 * content ({@link FontSizeRewrite}); a size the theme leaves alone, a preset class, a size that is not text or a
 * number, and content without that size stay as they are.
 */
@ApplicationScoped
@Priority(SupportOrder.TYPOGRAPHY)
public class TypographyFilter implements BlockOutputFilter {

    static final String FIT_TEXT_MODULE = "@wordpress/block-editor/utils/fit-text-frontend";

    private static final Logger LOG = Logger.getLogger(TypographyFilter.class);

    private final FluidTypography fluidTypography;

    @Inject
    public TypographyFilter(FluidTypography fluidTypography) {
        this.fluidTypography = Objects.requireNonNull(fluidTypography, "fluidTypography");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        JsonNode attributes = parsed.attributes();
        if (Supports.truthy(attributes.get("fitText"))) {
            scope.assets().enqueueScriptModule(FIT_TEXT_MODULE);
            if (content.isEmpty()) {
                return content;
            }
            return Supports.firstTag(content, processor -> {
                // a bare attribute (present, no value: hasAttribute tells it from a missing one) and a value PHP
                // reads as true stay; a missing one, "" and "0" become the bare attribute
                String interactive = processor.getAttribute("data-wp-interactive");
                boolean bare = interactive == null && processor.hasAttribute("data-wp-interactive");
                if (!bare && (interactive == null || interactive.isEmpty() || "0".equals(interactive))) {
                    processor.setAttribute("data-wp-interactive", true);
                }
                processor.setAttribute("data-wp-context---core-fit-text", "core/fit-text::{\"fontSize\":\"\"}");
                processor.setAttribute("data-wp-init---core-fit-text", "core/fit-text::callbacks.init");
                processor.setAttribute("data-wp-style--font-size", "core/fit-text::context.fontSize");
            });
        }
        JsonNode custom = attributes.path("style").path("typography").path("fontSize");
        if (!Supports.isSet(custom)) {
            return content;
        }
        if (!(custom.isTextual() || custom.isNumber())) {
            // WordPress's size reader refuses it with a notice and the size comes back as it was: nothing to rewrite
            LOG.debugf(
                    "wp_render_typography_support: the custom font size of %s is not a string or a number",
                    parsed.name());
            return content;
        }
        String customText = PhpText.scalar(custom);
        Optional<String> fluid = fluidTypography.fontSizeValue(
                JsonNodeFactory.instance.objectNode().set("size", custom), NullNode.getInstance());
        if (fluid.isEmpty()
                || fluid.get().isEmpty()
                || "0".equals(fluid.get())
                || fluid.get().equals(customText)) {
            return content;
        }
        return FontSizeRewrite.rewriteFirst(content, customText, fluid.get());
    }
}
