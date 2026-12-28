package org.quarkword.theme.deployment;

import org.quarkword.testing.wporacle.StyleElementDigest;

/**
 * The digest lines of the {@code global-styles} elements WordPress printed for the test themes: an expected page
 * holds the line (and the line feed after it) where WordPress printed the element, and the page printed here is
 * digested the same way before the comparison, so no WordPress CSS is kept in a test while every byte is compared.
 */
final class GlobalStylesDigests {

    private GlobalStylesDigests() {}

    /** The id of WordPress's global styles element. */
    static final String ID = "global-styles-inline-css";

    /** On a block canvas of a test theme without global styles of its own: the core data's only. */
    static final String CORE = "<!-- global-styles-inline-css 10309 "
            + "dc1a9295e0581203c48e96940921ab27e591fe6c3a7954d84519e4b542997e76 -->\n";

    /** As {@link #CORE}, on a page whose post template queued its style: its block item added. */
    static final String LOOP = "<!-- global-styles-inline-css 10430 "
            + "0ad22d2c4786f7bb5aed0f9b50e83c06c3bd5b868a60b1645ef691569d27bbea -->\n";

    /** As {@link #CORE}, on a page whose image used the duotone preset {@code dark-grayscale}. */
    static final String DUOTONE = "<!-- global-styles-inline-css 10387 "
            + "f6463d0e91e0c4ef402abaf73ea2c56dd16c02e2e5bfa927663a7c69c612f4ef -->\n";

    /** On a classic theme's page of a test theme without a {@code theme.json} and without global styles of its own. */
    static final String CLASSIC = "<!-- global-styles-inline-css 9380 "
            + "eb1ad712e78e435b91fd7245eaf768125f397677d1077d92a1ffb4f2e9eb57df -->\n";

    /** {@code page} with its {@code global-styles} element written as its digest line. */
    static String digested(String page) {
        return StyleElementDigest.digest(page, ID);
    }
}
