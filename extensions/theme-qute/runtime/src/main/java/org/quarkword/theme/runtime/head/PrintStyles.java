package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;

/**
 * WordPress's {@code wp_print_styles} at {@code wp_head} priority 8: on the block canvas of a block theme, the page's
 * style queue ({@link BlockCanvasStyles}). Other pages print nothing here yet.
 */
@ApplicationScoped
public class PrintStyles implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(8, 0);

    @Inject
    BlockCanvasStyles canvas;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        return page.canvas() && page.blockTheme() ? canvas.head(page) : "";
    }
}
