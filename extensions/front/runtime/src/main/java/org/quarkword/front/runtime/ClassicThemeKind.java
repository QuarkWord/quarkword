package org.quarkword.front.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;

/** The theme kind of an application without the blocks-render module: never a block theme. */
@DefaultBean
@ApplicationScoped
public class ClassicThemeKind implements ThemeKind {

    @Override
    public boolean blockTheme() {
        return false;
    }
}
