package org.quarkword.globalstyles.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.ThemeUrls;
import org.quarkword.core.theme.Themes;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;

/**
 * The themes when no theme module supplies their files: core's installed themes (the synthetic theme without a theme
 * module), each without files. The active theme carries its supports; any other theme none.
 */
@ApplicationScoped
@DefaultBean
public class DefaultThemeSourceFiles implements ThemeSourceFiles {

    private final Themes themes;

    @Inject
    public DefaultThemeSourceFiles(Themes themes) {
        this.themes = themes;
    }

    @Override
    public String activeStylesheet() {
        return themes.active().stylesheet();
    }

    @Override
    public Map<String, Optional<String>> installed() {
        Map<String, Optional<String>> installed = new LinkedHashMap<>();
        for (ThemeInfo theme : themes.installed()) {
            installed.putIfAbsent(theme.stylesheet(), theme.compatibleWith());
        }
        return Collections.unmodifiableMap(installed);
    }

    @Override
    public Optional<ThemeSourceSet> read(String stylesheet) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Optional<ThemeInfo> found = themes.find(stylesheet);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ThemeInfo theme = found.get();
        ActiveTheme active = themes.active();
        ThemeSupportSet supports = active.stylesheet().equals(theme.stylesheet())
                ? active.supports()
                : ThemeSupportSet.builder().build();
        return Optional.of(new ThemeSourceSet(
                theme.stylesheet(),
                theme.template(),
                theme.blockTheme(),
                false,
                theme.compatibleWith(),
                supports,
                Optional.empty(),
                false,
                Optional.empty(),
                List.of(),
                List.of(),
                Map.of()));
    }

    @Override
    public String themeFileUri(String stylesheet, String siteUrl, String path) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(siteUrl, "siteUrl");
        Objects.requireNonNull(path, "path");
        return ThemeUrls.file(ThemeUrls.directory(siteUrl, stylesheet), path);
    }
}
