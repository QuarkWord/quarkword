package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Optional;
import org.quarkword.blocksrender.GlobalSettings;

/**
 * WordPress 7.1.3's merged global settings and styles for a classic theme that has no theme.json and declares no
 * theme supports: WordPress's own theme.json defaults (the twelve-colour palette, the gradients, the duotone
 * presets, the font and spacing sizes, the root block gap of 24px) plus the block.json data of the core blocks,
 * as the resource {@code classic-global-settings.json} holds them. The resource names its source.
 */
@ApplicationScoped
@DefaultBean
public class ClassicGlobalSettings implements GlobalSettings {

    static final String RESOURCE = "/org/quarkword/blocksrender/classic-global-settings.json";

    private final JsonNode settings;
    private final JsonNode styles;

    public ClassicGlobalSettings() {
        JsonNode tree = load();
        this.settings = tree.path("settings");
        this.styles = tree.path("styles");
        if (!settings.isObject() || !styles.isObject()) {
            throw new IllegalStateException(RESOURCE + " holds no settings and styles objects");
        }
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
    public Optional<JsonNode> setting(String... path) {
        return at(settings, path);
    }

    @Override
    public Optional<JsonNode> style(String... path) {
        return at(styles, path);
    }

    @Override
    public boolean themeHasThemeJson() {
        return false;
    }

    /** Walks the shared tree and copies only the node found. */
    private static Optional<JsonNode> at(JsonNode tree, String... path) {
        JsonNode node = tree;
        for (String step : path) {
            if (!node.isObject()) {
                return Optional.empty();
            }
            node = node.get(step);
            if (node == null) {
                return Optional.empty();
            }
        }
        return Optional.of(node.deepCopy());
    }

    private static JsonNode load() {
        try (InputStream in = ClassicGlobalSettings.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + RESOURCE);
            }
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
