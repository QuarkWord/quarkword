package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.AutopOptions;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpformatting.FormattingLimitException;

/**
 * WordPress's {@code wpautop} on {@code the_excerpt}, priority 10, after {@code convert_chars}. The excerpt hook has
 * its own registration, untouched by the {@code do_blocks} guard of {@code the_content}, so every excerpt gets its
 * paragraphs. When the text would grow beyond the configured output limit (WordPress has no limit and runs out of
 * memory), the input is returned unchanged and a warning logged.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 3)
public class ExcerptAutopFilter implements ExcerptFilter {

    private static final Logger LOG = Logger.getLogger(ExcerptAutopFilter.class);

    private final AutopOptions options;

    public ExcerptAutopFilter() {
        this(AutopOptions.defaults());
    }

    /** With the given autop settings (the output limit), for callers outside the container. */
    public ExcerptAutopFilter(AutopOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        Objects.requireNonNull(excerpt, "excerpt");
        try {
            return Formatting.autop(excerpt, options);
        } catch (FormattingLimitException e) {
            LOG.warnf(
                    "wpautop skipped on the excerpt: %s; the excerpt is passed on without paragraphs", e.getMessage());
            return excerpt;
        }
    }
}
