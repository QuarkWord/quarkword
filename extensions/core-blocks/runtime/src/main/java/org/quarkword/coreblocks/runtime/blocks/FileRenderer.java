package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * {@code core/file}, as WordPress's render callback writes it.
 *
 * <ul>
 *   <li>Without a truthy {@code displayPreview} (the prepared attribute, read as PHP reads it) the content comes back
 *       as saved.
 *   <li>With one, the view module {@value #VIEW_MODULE} is queued, whatever follows. The content's first tag gets
 *       {@code data-wp-interactive="core/file"}, and the first {@code object} after it gets
 *       {@code data-wp-bind--hidden="!state.hasPdfPreview"}, a bare {@code hidden} and an {@code aria-label}:
 *       {@code Embed of <label>.} for a saved label, or {@code PDF embed} when the saved label is missing, has no
 *       value, is {@code ""} or {@code "0"} (empty as PHP reads it), or is {@code PDF embed} itself.
 *   <li>Content without a tag, or without an {@code object} after its first tag, comes back as saved: the
 *       {@code data-wp-interactive} attribute is not kept, the module stays queued.
 * </ul>
 *
 * Without JavaScript the PDF stays hidden; the link and the download button work.
 */
@ApplicationScoped
public class FileRenderer implements BlockRenderer {

    static final String NAME = "core/file";

    static final String VIEW_MODULE = "@wordpress/block-library/file/view";

    private static final String DEFAULT_LABEL = "PDF embed";

    private final BlockRenders renders;

    @Inject
    public FileRenderer(BlockRenders renders) {
        this.renders = Objects.requireNonNull(renders, "renders");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        if (!PhpValues.truthy(context.attributes().get("displayPreview"))) {
            return content;
        }
        renders.scope().assets().enqueueScriptModule(VIEW_MODULE);
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        processor.setAttribute("data-wp-interactive", "core/file");
        if (!processor.nextTag("object")) {
            return content;
        }
        processor.setAttribute("data-wp-bind--hidden", "!state.hasPdfPreview");
        processor.setAttribute("hidden", true);
        String label = processor.getAttribute("aria-label");
        boolean plain = label == null || label.isEmpty() || label.equals("0") || label.equals(DEFAULT_LABEL);
        processor.setAttribute("aria-label", plain ? DEFAULT_LABEL : "Embed of " + label + ".");
        return processor.getUpdatedHtml();
    }
}
