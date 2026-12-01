package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.ContentPass;
import org.quarkword.blocksrender.runtime.SecureRendering;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * The first step of {@code the_content}: it clears the pass flags of the wpautop guard ({@link ContentPass}) so that
 * a pass that stopped early leaves nothing behind. It runs before every WordPress priority and changes nothing.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * -999 - 0)
public class ContentPassStart implements ContentFilter {

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        ContentPass.current().startPass();
        SecureRendering.note(ctx);
        return html;
    }
}
