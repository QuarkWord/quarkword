package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.runtime.ContentPass;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.AutopOptions;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpformatting.FormattingLimitException;

/**
 * WordPress's {@code wpautop} on {@code the_content}, priority 10, where WordPress registers it: after
 * {@code wptexturize} and before {@code shortcode_unautop}. It returns its input when {@code do_blocks} removed it
 * for this pass (block content) and clears that flag; once WordPress's restoring hook has re-added wpautop at the end
 * of priority 10 in this request, this step does nothing and {@link RestoredAutopFilter} runs it there. When the text
 * would grow beyond the configured output limit (WordPress has no limit and runs out of memory), the input is
 * returned unchanged and a warning logged.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 1)
public class AutopFilter implements ContentFilter {

    private static final Logger LOG = Logger.getLogger(AutopFilter.class);

    private final AutopOptions options;

    public AutopFilter() {
        this(AutopOptions.defaults());
    }

    /** With the given autop settings (the output limit), for callers outside the container. */
    public AutopFilter(AutopOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        ContentPass pass = ContentPass.current();
        if (pass.autopMoved()) {
            return html;
        }
        return autop(html, pass, options);
    }

    /** {@code wpautop} under the guard: the input when this pass skips it (clearing the flag), else the paragraphs. */
    static String autop(String html, ContentPass pass, AutopOptions options) {
        if (pass.skipAutop()) {
            pass.skipAutop(false);
            return html;
        }
        try {
            return Formatting.autop(html, options);
        } catch (FormattingLimitException e) {
            LOG.warnf("wpautop skipped: %s; the content is passed on without paragraphs", e.getMessage());
            return html;
        }
    }
}
