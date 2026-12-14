package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.core.RenderContext;
import org.quarkword.core.TermDescriptionFilter;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code shortcode_unautop} on {@code term_description}, priority 10, last: a paragraph holding nothing
 * but one registered shortcode loses its {@code <p>} tags.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 3)
public class TermDescriptionShortcodeUnautopFilter implements TermDescriptionFilter {

    private final ShortcodeUnautopFilter unautop;

    @Inject
    public TermDescriptionShortcodeUnautopFilter(ShortcodeUnautopFilter unautop) {
        this.unautop = Objects.requireNonNull(unautop, "unautop");
    }

    @Override
    public String apply(String description, RenderContext ctx) {
        return unautop.apply(Objects.requireNonNull(description, "description"), ctx);
    }
}
