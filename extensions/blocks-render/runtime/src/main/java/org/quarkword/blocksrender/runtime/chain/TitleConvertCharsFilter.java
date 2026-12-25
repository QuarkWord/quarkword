package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.core.RenderContext;
import org.quarkword.core.TitleFilter;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * WordPress's {@code convert_chars} on {@code the_title}, priority 10, after {@code wptexturize}: lone ampersands
 * become {@code &#038;}.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 1)
public class TitleConvertCharsFilter implements TitleFilter {

    @Override
    public String apply(String title, RenderContext ctx) {
        return Formatting.convertChars(Objects.requireNonNull(title, "title"));
    }
}
