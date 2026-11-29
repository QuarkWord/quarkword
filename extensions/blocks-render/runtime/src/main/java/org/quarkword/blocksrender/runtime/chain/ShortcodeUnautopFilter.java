package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.CoreShortcodes;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpshortcode.Shortcodes;

/**
 * WordPress's {@code shortcode_unautop} on {@code the_content}, priority 10: a paragraph holding nothing but one
 * registered shortcode loses its {@code <p>} tags.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 2)
public class ShortcodeUnautopFilter implements ContentFilter {

    private final Shortcodes shortcodes;

    @Inject
    public ShortcodeUnautopFilter(CoreShortcodes shortcodes) {
        this.shortcodes = Objects.requireNonNull(shortcodes, "shortcodes").shortcodes();
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        return shortcodes.unautop(Objects.requireNonNull(html, "html"));
    }
}
