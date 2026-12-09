package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.lib.wpformatting.AutopOptions;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpformatting.FormattingLimitException;

/**
 * {@code core/shortcode}: WordPress's render callback runs {@code wpautop} over the saved text and nothing else; the
 * shortcodes in it expand later, when {@code the_content} runs {@code do_shortcode}. When the paragraphs would grow
 * beyond the output limit of its {@link AutopOptions} (by default the larger of 16 MiB and 64 × the text, in
 * characters), the text is returned as saved, with a warning; WordPress builds the paragraphs however long it takes
 * and runs out of memory on larger text.
 */
@ApplicationScoped
public class ShortcodeBlockRenderer implements BlockRenderer {

    static final String NAME = "core/shortcode";

    private static final Logger LOG = Logger.getLogger(ShortcodeBlockRenderer.class);

    private final AutopOptions options;

    public ShortcodeBlockRenderer() {
        this(AutopOptions.defaults());
    }

    /** With the given autop settings (the output limit), for callers outside the container. */
    public ShortcodeBlockRenderer(AutopOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        try {
            return Formatting.autop(content, options);
        } catch (FormattingLimitException e) {
            LOG.warnf(
                    "wpautop of a shortcode block skipped: %s; the block's text is passed on as saved", e.getMessage());
            return content;
        }
    }
}
