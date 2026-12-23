package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.styles.HoistedStyles;

/**
 * The late styles a classic theme's page prints just before {@code </head>}, after every other head item, as
 * WordPress's hoist inserts them there ({@link HoistedStyles#beforeHeadEnd}); nothing on a block theme's page.
 */
@ApplicationScoped
public class HeadEndStyles implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(Integer.MAX_VALUE, 0);

    @Inject
    HoistedStyles hoisted;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        return page.blockTheme() ? "" : hoisted.beforeHeadEnd(page);
    }
}
