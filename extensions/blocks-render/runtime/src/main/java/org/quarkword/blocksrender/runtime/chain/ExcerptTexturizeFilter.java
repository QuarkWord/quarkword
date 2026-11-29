package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/** WordPress's {@code wptexturize} on {@code the_excerpt}, priority 10, first: the same texturize as the content's. */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 0)
public class ExcerptTexturizeFilter implements ExcerptFilter {

    private final TexturizeFilter texturize;

    @Inject
    public ExcerptTexturizeFilter(TexturizeFilter texturize) {
        this.texturize = Objects.requireNonNull(texturize, "texturize");
    }

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        return texturize.apply(Objects.requireNonNull(excerpt, "excerpt"), ctx);
    }
}
