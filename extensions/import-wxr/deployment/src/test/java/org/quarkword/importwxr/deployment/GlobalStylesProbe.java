package org.quarkword.importwxr.deployment;

import io.quarkus.arc.Arc;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.runtime.UserStylesPosts;

/**
 * What the global styles import tests ask of the global styles module itself, kept in a class of its own: only those
 * tests load it, in the run whose class path holds the module.
 */
final class GlobalStylesProbe {

    private GlobalStylesProbe() {}

    /** Seeds the user global styles post of {@code stylesheet} on {@code site}, as the module does for a new theme. */
    static PostId seed(SiteId site, String stylesheet) throws Exception {
        return Identities.onSite(
                        site,
                        Identities.system(),
                        () -> Arc.container()
                                .instance(UserStylesPosts.class)
                                .get()
                                .seed(stylesheet, Optional.empty()))
                .orElseThrow();
    }
}
