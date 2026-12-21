package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.Themes;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeRegistry;

/**
 * Core's theme interface answered by the installed themes: it replaces the synthetic theme whenever the theme module
 * is present. Every answer comes from {@link ThemeRegistry}, so each site gets its own active theme.
 */
@ApplicationScoped
public class RegistryThemes implements Themes {

    private final ThemeRegistry registry;

    @Inject
    public RegistryThemes(ThemeRegistry registry) {
        this.registry = registry;
    }

    @Override
    public List<ThemeInfo> installed() {
        return registry.all().stream().map(InstalledTheme::info).toList();
    }

    @Override
    public Optional<ThemeInfo> find(String stylesheet) {
        return registry.find(stylesheet).map(InstalledTheme::info);
    }

    @Override
    public ActiveTheme active() {
        return registry.active().active();
    }
}
