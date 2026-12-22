package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.front.FrontLinks;
import org.quarkword.front.FrontUrls;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * WordPress's REST API links, first at priority 10: {@code <link rel="https://api.w.org/" href="..." />} with the API's
 * root on every page, then {@code <link rel="alternate" title="JSON" type="application/json" href="..." />} with the
 * route of what the request is about ({@link FrontLinks#restRoute}) when it has one. Neither ends with a line feed, so
 * the next item of the head follows on the same line, as in WordPress without the RSD link. The URLs are escaped as
 * WordPress's {@code esc_url} escapes them.
 */
@ApplicationScoped
public class RestLinks implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(10, 0);

    @Inject
    FrontUrls urls;

    @Inject
    FrontLinks links;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        Kses kses = Kses.wordPress();
        StringBuilder out = new StringBuilder("<link rel=\"https://api.w.org/\" href=\"")
                .append(kses.escUrl(urls.rest("/")))
                .append("\" />");
        links.restRoute(page.request())
                .ifPresent(
                        route -> out.append("<link rel=\"alternate\" title=\"JSON\" type=\"application/json\" href=\"")
                                .append(kses.escUrl(urls.rest(route)))
                                .append("\" />"));
        return out.toString();
    }
}
