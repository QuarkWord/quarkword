package org.quarkword.theme.runtime.footer;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;

/**
 * WordPress's {@code print_late_styles} at {@code wp_footer} priority 20 on a block theme's page: the handles queued
 * that the head did not print ({@link BlockCanvasStyles#late}), after every footer item of a lower priority (the
 * speculation rules, the duotone SVG filters and the items the page's blocks added at priority 10), so a handle one
 * of them queued prints here too. The handles the body queued may be inlined with the whole budget, as
 * {@code wp_maybe_inline_styles} runs again at {@code wp_footer} priority 1; the others stay files. A classic theme's
 * page prints none here: its late styles are in its head.
 */
@ApplicationScoped
public class LateStyles implements FooterContributor {

    static final PagePosition POSITION = new PagePosition(20, 0);

    @Inject
    BlockCanvasStyles styles;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String footer(PageContext page) {
        return page.blockTheme() ? styles.late(page) : "";
    }
}
