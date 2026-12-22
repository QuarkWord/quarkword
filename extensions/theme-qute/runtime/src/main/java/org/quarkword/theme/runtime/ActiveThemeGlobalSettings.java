package org.quarkword.theme.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ClassicGlobalSettings;
import org.quarkword.theme.ThemeRegistry;

/**
 * The global settings the block supports read while the theme module is present. Whether the theme has a
 * {@code theme.json} ({@code wp_theme_has_theme_json()}) follows the current site's active theme: true when the theme
 * or its parent has one, so a group block, for one, prints no inner container under such a theme. The merged settings
 * and styles are still WordPress's defaults for a theme without {@code theme.json}; merging the theme's own is not
 * done yet.
 */
@ApplicationScoped
public class ActiveThemeGlobalSettings implements GlobalSettings {

    private final GlobalSettings defaults = new ClassicGlobalSettings();

    @Inject
    ThemeRegistry registry;

    @Override
    public JsonNode settings() {
        return defaults.settings();
    }

    @Override
    public JsonNode styles() {
        return defaults.styles();
    }

    @Override
    public Optional<JsonNode> setting(String... path) {
        return defaults.setting(path);
    }

    @Override
    public Optional<JsonNode> style(String... path) {
        return defaults.style(path);
    }

    @Override
    public boolean themeHasThemeJson() {
        return registry.active().themeJsonLists().present();
    }
}
