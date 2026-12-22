package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.theme.DocumentTitle;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * The page's {@code <title>}: {@code <title>} + {@link DocumentTitle#title} + {@code </title>} and a line feed.
 *
 * <ul>
 *   <li>On the block canvas (a block template, or no template at all) it always prints, at priority 1 after the robots
 *       meta: WordPress's block template registers its title callback after every default one.
 *   <li>On a Qute page it prints only when the theme supports {@code title-tag}, first at priority 1: WordPress's
 *       classic title callback is registered before the others of that priority.
 * </ul>
 */
@ApplicationScoped
public class TitleTag implements HeadContributor {

    /** The position on a Qute page: first of priority 1. */
    static final PagePosition QUTE = new PagePosition(1, 0);

    /** The position on the block canvas: after the robots meta. */
    static final PagePosition CANVAS = new PagePosition(1, 50);

    @Inject
    DocumentTitle title;

    @Override
    public PagePosition position(PageContext page) {
        return page.canvas() ? CANVAS : QUTE;
    }

    @Override
    public String head(PageContext page) {
        if (!page.canvas() && !page.theme().active().supports().has("title-tag")) {
            return "";
        }
        return "<title>" + title.title(page.request()) + "</title>\n";
    }
}
