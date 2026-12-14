package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.core.RenderContext;
import org.quarkword.core.TermDescriptionFilter;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpformatting.FormattingLimitException;

/**
 * WordPress's {@code wpautop} on {@code term_description}, priority 10, after {@code convert_chars}. When the text
 * would grow beyond the output limit (WordPress has no limit and runs out of memory), the description is passed on
 * without paragraphs and a warning logged.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 2)
public class TermDescriptionAutopFilter implements TermDescriptionFilter {

    private static final Logger LOG = Logger.getLogger(TermDescriptionAutopFilter.class);

    @Override
    public String apply(String description, RenderContext ctx) {
        Objects.requireNonNull(description, "description");
        try {
            return Formatting.autop(description);
        } catch (FormattingLimitException e) {
            LOG.warnf("wpautop skipped on a term description: %s", e.getMessage());
            return description;
        }
    }
}
