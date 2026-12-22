package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.front.FrontLinks;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * WordPress's canonical link at priority 10, after the REST links: {@code <link rel="canonical" href="..." />} and a
 * line feed with the request's canonical URL ({@link FrontLinks#canonical}), escaped as {@code esc_url} escapes it;
 * nothing when the request has none.
 */
@ApplicationScoped
public class CanonicalLink implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(10, 40);

    @Inject
    FrontLinks links;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        return links.canonical(page.request())
                .map(url -> "<link rel=\"canonical\" href=\"" + Kses.wordPress().escUrl(url) + "\" />\n")
                .orElse("");
    }
}
