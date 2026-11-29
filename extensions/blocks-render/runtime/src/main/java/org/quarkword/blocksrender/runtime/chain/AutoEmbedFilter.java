package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code WP_Embed::autoembed} on {@code the_content}, priority 8: URLs alone on a line become embeds. A
 * pass-through until autoembed lands; its place in the chain is fixed here.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 8 - 2)
public class AutoEmbedFilter implements ContentFilter {

    @Override
    public String apply(String html, RenderContext ctx) {
        return Objects.requireNonNull(html, "html");
    }
}
