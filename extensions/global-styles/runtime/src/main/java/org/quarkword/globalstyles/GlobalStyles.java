package org.quarkword.globalstyles;

/** Each site's global styles: the theme.json data of its active theme and its user post, merged. */
public interface GlobalStyles {

    /** The current site's resolved global styles; without a resolved site, the default theme's without user data. */
    ResolvedStyles current();
}
