package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;
import org.quarkword.theme.runtime.styles.HoistedStyles;

/**
 * WordPress's {@code wp_print_styles} at {@code wp_head} priority 8, in the layout of the page: on a block theme, the
 * block canvas's style queue ({@link BlockCanvasStyles#head}) or, for a page a Qute template prints, the styles taken
 * when the shell printed {@code {head}} ({@link BlockCanvasStyles#slotHead}), as WordPress's head prints before a PHP
 * template's content; on a classic theme, canvas or Qute page alike, the hoisted shape ({@link HoistedStyles#classic}).
 */
@ApplicationScoped
public class PrintStyles implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(8, 0);

    @Inject
    BlockCanvasStyles canvas;

    @Inject
    HoistedStyles hoisted;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        if (!page.blockTheme()) {
            return hoisted.classic(page);
        }
        return page.canvas() ? canvas.head(page) : canvas.slotHead(page);
    }
}
