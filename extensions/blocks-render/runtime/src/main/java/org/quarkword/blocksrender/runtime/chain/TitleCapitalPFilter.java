package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.core.RenderContext;
import org.quarkword.core.TitleFilter;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.CapitalPMode;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * WordPress's {@code capital_P_dangit} on {@code the_title}, priority 11: every {@code Wordpress} becomes
 * {@code WordPress}, inside words too.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 11 - 0)
public class TitleCapitalPFilter implements TitleFilter {

    @Override
    public String apply(String title, RenderContext ctx) {
        return Formatting.capitalPDangit(Objects.requireNonNull(title, "title"), CapitalPMode.SIMPLE);
    }
}
