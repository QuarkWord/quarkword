package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.ContentPass;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.AutopOptions;

/**
 * {@code wpautop} where WordPress's {@code _restore_wpautop_hook} re-adds it: at the end of priority 10, after
 * {@code shortcode_unautop}, {@code prepend_attachment} and {@code wp_replace_insecure_home_url}. Once a block post
 * has passed through {@code the_content} in a request, every later pass of that request runs wpautop here, so a lone
 * shortcode keeps its paragraph; before that, this step does nothing and {@link AutopFilter} runs it in the
 * registered place. The guard and the output limit are {@link AutopFilter}'s.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 5)
public class RestoredAutopFilter implements ContentFilter {

    private final AutopOptions options;

    public RestoredAutopFilter() {
        this(AutopOptions.defaults());
    }

    /** With the given autop settings (the output limit), for callers outside the container. */
    public RestoredAutopFilter(AutopOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        ContentPass pass = ContentPass.current();
        if (!pass.autopMoved()) {
            return html;
        }
        return AutopFilter.autop(html, pass, options);
    }
}
