package org.quarkword.globalstyles;

/** The global styles the current site's front-end pages print. */
public interface PageGlobalStyles {

    /**
     * The current site's front styles for pages of {@code siteUrl} ({@link FrontStyles#items} gives one page's
     * items), built once per version of the site's styles and page address and kept with them. Without a resolved
     * site, or while the site's user styles cannot be read, the default theme's front styles without user data,
     * built on each call and never kept.
     */
    FrontStyles front(String siteUrl);
}
