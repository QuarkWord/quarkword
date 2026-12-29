package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.styles.PageGlobalStylesItems;

/**
 * WordPress's font faces at {@code wp_head} 50 ({@code wp_print_font_faces}), on every kind of page: the
 * {@code <style class="wp-fonts-local">} element of the font families of the current site's global settings, as the
 * global styles write it for the page's address ({@link PageGlobalStylesItems#fontFaces}). WordPress strips tags from
 * the faces before printing them, so the element holds no tag and no theme or user value can end it. Nothing prints
 * when no face survives, when the site's global styles cannot be written, and outside a request (there is no page).
 */
@ApplicationScoped
public class FontFacesStyle implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(50, 0);

    @Inject
    PageGlobalStylesItems items;

    @Inject
    BlockRenders renders;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        try {
            renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render there is no page to print them on
            return "";
        }
        return items.fontFaces(page);
    }
}
