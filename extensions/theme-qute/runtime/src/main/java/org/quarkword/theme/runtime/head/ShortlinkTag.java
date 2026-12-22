package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.front.FrontLinks;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * WordPress's shortlink at priority 10, after the canonical link: {@code <link rel='shortlink' href='...' />} (single
 * quotes, as WordPress writes it) and a line feed with the request's shortlink ({@link FrontLinks#shortlink}), escaped
 * as {@code esc_url} escapes it; nothing when the request has none.
 */
@ApplicationScoped
public class ShortlinkTag implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(10, 50);

    @Inject
    FrontLinks links;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        return links.shortlink(page.request())
                .map(url -> "<link rel='shortlink' href='" + Kses.wordPress().escUrl(url) + "' />\n")
                .orElse("");
    }
}
