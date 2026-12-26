package org.quarkword.core.theme;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The {@code wp_theme} term names whose rows belong to a theme (its saved templates, template parts and global styles):
 * its stylesheet, then the stylesheet it declares itself compatible with, when that is another, non-empty name. Only
 * the theme's own declaration counts, never its parent's.
 */
public final class ThemeTermNames {

    private ThemeTermNames() {}

    /** The theme's term names, its stylesheet first; {@code compatible} is the stylesheet it declares compatible. */
    public static List<String> of(String stylesheet, Optional<String> compatible) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(compatible, "compatible");
        return compatible
                .filter(name -> !name.isEmpty() && !name.equals(stylesheet))
                .map(name -> List.of(stylesheet, name))
                .orElseGet(() -> List.of(stylesheet));
    }
}
