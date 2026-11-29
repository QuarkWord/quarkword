package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.CapitalPMode;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * WordPress's {@code capital_P_dangit} on {@code the_content}, priority 11, before {@code do_shortcode}: a
 * {@code Wordpress} after a space, {@code >}, {@code (} or an opening curly quote becomes {@code WordPress}; shortcode
 * output, which comes later, is left alone.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 11 - 0)
public class CapitalPDangitFilter implements ContentFilter {

    @Override
    public String apply(String html, RenderContext ctx) {
        return Formatting.capitalPDangit(Objects.requireNonNull(html, "html"), CapitalPMode.JUDICIOUS);
    }
}
