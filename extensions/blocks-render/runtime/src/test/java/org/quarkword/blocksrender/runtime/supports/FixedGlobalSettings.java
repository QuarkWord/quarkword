package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import org.quarkword.blocksrender.GlobalSettings;

/** The merged settings and styles WordPress dumped for one theme ({@link ThemeFixture}), served read-only. */
public final class FixedGlobalSettings implements GlobalSettings {

    private final JsonNode settings;
    private final JsonNode styles;
    private final boolean hasThemeJson;

    public FixedGlobalSettings(JsonNode settings, JsonNode styles, boolean hasThemeJson) {
        this.settings = Objects.requireNonNull(settings, "settings").deepCopy();
        this.styles = Objects.requireNonNull(styles, "styles").deepCopy();
        this.hasThemeJson = hasThemeJson;
    }

    @Override
    public JsonNode settings() {
        return settings.deepCopy();
    }

    @Override
    public JsonNode styles() {
        return styles.deepCopy();
    }

    @Override
    public boolean themeHasThemeJson() {
        return hasThemeJson;
    }
}
