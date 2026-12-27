package org.quarkword.globalstyles.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.PageGlobalStyles;

/**
 * The global styles the current site's front-end pages print: the front styles its own resolved styles keep per page
 * address, so they go when the site's styles change. Outside a resolved site, the default theme's front styles
 * without user data, built on each call and never kept, so no site reads them later.
 */
@ApplicationScoped
public class ResolvedPageGlobalStyles implements PageGlobalStyles {

    private final GlobalStylesResolver resolver;

    @Inject
    public ResolvedPageGlobalStyles(GlobalStylesResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public FrontStyles front(String siteUrl) {
        return resolver.current().front(siteUrl);
    }
}
