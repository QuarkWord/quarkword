package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * The viewport meta WordPress prints for a block template, at priority 0: {@code <meta name="viewport"
 * content="width=device-width, initial-scale=1" />} and a line feed. Only the block canvas (a block template, or no
 * template at all) gets it; a Qute page gets none, and a theme that wants one writes it in its
 * {@code qute/document.html}.
 */
@ApplicationScoped
public class ViewportMeta implements HeadContributor {

    static final String META = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n";

    static final PagePosition POSITION = new PagePosition(0, 10);

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        return page.canvas() ? META : "";
    }
}
