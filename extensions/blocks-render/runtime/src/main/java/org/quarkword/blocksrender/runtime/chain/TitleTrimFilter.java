package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.core.RenderContext;
import org.quarkword.core.TitleFilter;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * PHP's {@code trim} on {@code the_title}, priority 10, last: spaces, tabs, line feeds, carriage returns, NULs and
 * vertical tabs at both ends go.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 2)
public class TitleTrimFilter implements TitleFilter {

    @Override
    public String apply(String title, RenderContext ctx) {
        return Formatting.phpTrim(Objects.requireNonNull(title, "title"));
    }
}
