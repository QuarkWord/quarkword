package org.quarkword.theme.runtime.footer;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.styles.PrintedStyles;

/**
 * The duotone support's SVG filters, WordPress's {@code WP_Duotone::output_footer_assets} at {@code wp_footer} priority
 * 10: hooked when WordPress loads, so after the speculation rules and before every item the page's blocks added at
 * that priority while rendering (the image lightbox's overlay). Each filter the page's blocks used before the shell
 * printed its footer prints once, first use first, on any theme (a block rendered after it adds none, as WordPress's
 * footer has run); {@code ""} outside a request and outside any render.
 */
@ApplicationScoped
public class DuotoneFilters implements FooterContributor {

    static final PagePosition POSITION = new PagePosition(10, 10);

    @Inject
    BlockRenders renders;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String footer(PageContext page) {
        RenderScope scope;
        try {
            scope = renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return "";
        }
        // the filters of the blocks rendered before the shell printed its footer: later ones print nowhere
        return PrintedStyles.of(scope)
                .duotoneFiltersAtFooter(DuotoneState.of(scope).svgMarkup(scope.scriptDebug()));
    }
}
