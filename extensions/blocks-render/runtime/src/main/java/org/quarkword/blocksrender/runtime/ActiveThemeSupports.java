package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.theme.Themes;

/**
 * The theme supports of the current site's active theme, read from core's {@link Themes} on every call, so each site
 * renders with its own theme. Without a theme module that is the synthetic theme of {@code
 * quarkword.theme.synthetic.*}.
 */
@ApplicationScoped
@DefaultBean
public class ActiveThemeSupports implements ThemeSupports {

    private final Themes themes;

    @Inject
    public ActiveThemeSupports(Themes themes) {
        this.themes = themes;
    }

    @Override
    public boolean has(String feature) {
        return themes.active().supports().has(feature);
    }

    @Override
    public boolean has(String feature, String argument) {
        return themes.active().supports().has(feature, argument);
    }

    @Override
    public Optional<JsonNode> support(String feature, String key) {
        return themes.active().supports().get(feature, key);
    }

    @Override
    public OptionalInt contentWidth() {
        return themes.active().contentWidth();
    }

    @Override
    public String stylesheet() {
        return themes.active().stylesheet();
    }

    @Override
    public boolean blockTheme() {
        return themes.active().blockTheme();
    }
}
