package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.blocksrender.GlobalSettings;

/**
 * The global settings the block supports read: the current site's resolved global styles, every origin merged
 * ({@code wp_get_global_settings()} and {@code wp_get_global_styles()}), and whether its active theme has a
 * {@code theme.json}. Path lookups walk the resolved trees and copy only the node found.
 */
@ApplicationScoped
public class ResolvedGlobalSettings implements GlobalSettings {

    private final GlobalStylesResolver resolver;

    @Inject
    public ResolvedGlobalSettings(GlobalStylesResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public JsonNode settings() {
        return resolver.currentSite().resolution().settings();
    }

    @Override
    public JsonNode styles() {
        return resolver.currentSite().resolution().styles();
    }

    @Override
    public Optional<JsonNode> setting(String... path) {
        return at(resolver.currentSite().resolution().settingsTree(), path);
    }

    @Override
    public Optional<JsonNode> style(String... path) {
        return at(resolver.currentSite().resolution().stylesTree(), path);
    }

    @Override
    public boolean themeHasThemeJson() {
        return resolver.currentSite().resolution().bundle().themeHasThemeJson();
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
}
