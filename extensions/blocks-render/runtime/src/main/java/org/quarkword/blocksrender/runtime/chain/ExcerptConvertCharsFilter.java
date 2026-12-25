package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * WordPress's {@code convert_chars} on {@code the_excerpt}, priority 10, after {@code convert_smilies}: lone ampersands
 * become {@code &#038;}.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 2)
public class ExcerptConvertCharsFilter implements ExcerptFilter {

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        return Formatting.convertChars(Objects.requireNonNull(excerpt, "excerpt"));
    }
}
