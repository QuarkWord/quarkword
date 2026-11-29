package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.CoreShortcodes;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.Texturize;

/**
 * WordPress's {@code wptexturize} on {@code the_content}, priority 10: curly quotes, dashes and the other
 * replacements, leaving the text of {@code pre}, {@code code}, {@code kbd}, {@code style}, {@code script} and
 * {@code tt} elements, the tags of the registered shortcodes and the content of {@code [code]} alone.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 0)
public class TexturizeFilter implements ContentFilter {

    private final Texturize texturize;

    @Inject
    public TexturizeFilter(CoreShortcodes shortcodes) {
        Objects.requireNonNull(shortcodes, "shortcodes");
        this.texturize =
                Texturize.builder().registeredShortcodes(shortcodes.names()).build();
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        return texturize.apply(Objects.requireNonNull(html, "html"));
    }
}
