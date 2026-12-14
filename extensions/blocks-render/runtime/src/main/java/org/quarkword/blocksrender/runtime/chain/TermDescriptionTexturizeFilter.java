package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.core.RenderContext;
import org.quarkword.core.TermDescriptionFilter;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code wptexturize} on {@code term_description}, priority 10, first: the same texturize as the content's,
 * which leaves the tags of the registered shortcodes alone.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 0)
public class TermDescriptionTexturizeFilter implements TermDescriptionFilter {

    private final TexturizeFilter texturize;

    @Inject
    public TermDescriptionTexturizeFilter(TexturizeFilter texturize) {
        this.texturize = Objects.requireNonNull(texturize, "texturize");
    }

    @Override
    public String apply(String description, RenderContext ctx) {
        return texturize.apply(Objects.requireNonNull(description, "description"), ctx);
    }
}
