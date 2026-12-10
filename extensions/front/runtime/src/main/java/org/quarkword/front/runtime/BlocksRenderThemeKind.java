package org.quarkword.front.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.blocksrender.ThemeSupports;

/**
 * The theme kind as the blocks-render module's theme declares it (left out of an application without that module).
 */
@ApplicationScoped
public class BlocksRenderThemeKind implements ThemeKind {

    @Inject
    ThemeSupports theme;

    @Override
    public boolean blockTheme() {
        return theme.blockTheme();
    }
}
