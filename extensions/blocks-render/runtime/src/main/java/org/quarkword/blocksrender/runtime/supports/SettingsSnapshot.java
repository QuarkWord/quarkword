package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;

/**
 * The merged theme.json data as the block supports read it during one request: WordPress fetches
 * {@code wp_get_global_settings()} and {@code wp_get_global_styles()} once and keeps them in a static for the rest of
 * the PHP process; here they are read once per {@link RenderScope} (through {@link RenderScope#slot}) so that every
 * support of every block rendered in the request sees the same trees. The trees are this snapshot's own copies and are
 * not to be modified.
 */
public final class SettingsSnapshot {

    private final JsonNode settings;
    private final JsonNode styles;
    private final boolean themeHasThemeJson;
    /** The held trees behind the {@link GlobalSettings} interface, for its path lookups. */
    private final GlobalSettings view;

    private SettingsSnapshot(GlobalSettings source) {
        this.settings = source.settings();
        this.styles = source.styles();
        this.themeHasThemeJson = source.themeHasThemeJson();
        this.view = new GlobalSettings() {
            @Override
            public JsonNode settings() {
                return settings;
            }

            @Override
            public JsonNode styles() {
                return styles;
            }

            @Override
            public boolean themeHasThemeJson() {
                return themeHasThemeJson;
            }
        };
    }

    /**
     * The snapshot of {@code scope}, read from {@code source} on the scope's first call; later calls, with any
     * source, return the one already held.
     */
    public static SettingsSnapshot of(RenderScope scope, GlobalSettings source) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(source, "source");
        return scope.slot(SettingsSnapshot.class, () -> new SettingsSnapshot(source));
    }

    /**
     * The snapshot of {@code scope}, read on the scope's first call from the application's {@link GlobalSettings}
     * bean.
     *
     * @throws IllegalStateException on the first call when no CDI container is running
     */
    public static SettingsSnapshot of(RenderScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.slot(SettingsSnapshot.class, () -> new SettingsSnapshot(containerSettings()));
    }

    private static GlobalSettings containerSettings() {
        ArcContainer container = Arc.container();
        if (container == null) {
            throw new IllegalStateException("no GlobalSettings: no CDI container is running; use of(scope, source)");
        }
        if (container.select(GlobalSettings.class).isUnsatisfied()) {
            throw new IllegalStateException("no GlobalSettings bean in the container");
        }
        return container.select(GlobalSettings.class).get();
    }

    /** The merged settings tree ({@code wp_get_global_settings()}); read only. */
    public JsonNode settings() {
        return settings;
    }

    /** The merged styles tree ({@code wp_get_global_styles()}); read only. */
    public JsonNode styles() {
        return styles;
    }

    /** WordPress's {@code wp_theme_has_theme_json()} for the active theme. */
    public boolean themeHasThemeJson() {
        return themeHasThemeJson;
    }

    /**
     * The settings node at {@code path}; empty when a step is missing, a JSON null when the tree holds null there (a
     * setting present but unset), as {@link GlobalSettings#setting}.
     */
    public Optional<JsonNode> setting(String... path) {
        return view.setting(path);
    }

    /** The styles node at {@code path}, as {@link #setting}. */
    public Optional<JsonNode> style(String... path) {
        return view.style(path);
    }
}
