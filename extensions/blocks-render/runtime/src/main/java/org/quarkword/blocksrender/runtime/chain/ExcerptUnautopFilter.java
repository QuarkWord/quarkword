package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.CoreShortcodes;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpshortcode.Shortcodes;

/**
 * WordPress's {@code shortcode_unautop} on {@code the_excerpt}, priority 10, last: a paragraph holding nothing but
 * one registered shortcode loses its {@code <p>} tags. The excerpt hook has no {@code do_shortcode}, so the shortcode
 * then prints as text.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 4)
public class ExcerptUnautopFilter implements ExcerptFilter {

    private final Shortcodes shortcodes;

    @Inject
    public ExcerptUnautopFilter(CoreShortcodes shortcodes) {
        this.shortcodes = Objects.requireNonNull(shortcodes, "shortcodes").shortcodes();
    }

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        return shortcodes.unautop(Objects.requireNonNull(excerpt, "excerpt"));
    }
}
