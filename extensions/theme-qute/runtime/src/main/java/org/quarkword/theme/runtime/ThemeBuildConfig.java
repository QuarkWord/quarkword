package org.quarkword.theme.runtime;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithName;
import java.util.List;
import java.util.Optional;

/** Theme settings fixed when the application is built: where the installed themes are, and which one is the default. */
@ConfigMapping(prefix = "quarkword.theme")
@ConfigRoot(phase = ConfigPhase.BUILD_TIME)
public interface ThemeBuildConfig {

    /**
     * Directories on disk that hold themes, as WordPress's {@code wp-content/themes} does: each sub-directory with a
     * {@code style.css} is a theme, and one without is a group of themes. Their files are read from disk when the
     * application runs. Themes packaged under {@code META-INF/quarkword/themes/} in the application or in a dependency
     * are always installed as well.
     */
    Optional<List<String>> directories();

    /**
     * The directory name (stylesheet) of the theme a site uses when its {@code stylesheet} option names no installed
     * theme, and the theme new sites start with. Needed only when more than one theme is installed.
     */
    @WithName("default")
    Optional<String> defaultTheme();
}
