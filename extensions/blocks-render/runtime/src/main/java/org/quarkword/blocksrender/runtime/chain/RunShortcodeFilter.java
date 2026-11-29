package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code WP_Embed::run_shortcode} on {@code the_content}, priority 8: the {@code [embed]} shortcode run
 * on its own, before wpautop, ignoring HTML. A pass-through until the embed shortcode lands; its place in the chain is
 * fixed here.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 8 - 1)
public class RunShortcodeFilter implements ContentFilter {

    @Override
    public String apply(String html, RenderContext ctx) {
        return Objects.requireNonNull(html, "html");
    }
}
