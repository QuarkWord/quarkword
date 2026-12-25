package org.quarkword.it.coreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ClassicGlobalSettings;
import org.quarkword.testing.wprenderparity.WordPressRenderSite;

/**
 * Test scaffolding, not part of any API: the global settings of the default theme's comparison, selected only by
 * {@link PageParityDbTest.Profile}. QuarkWord does not resolve a theme's {@code theme.json} yet, so that run stands
 * WordPress's own resolved settings in for it: once {@link #use} is given what WordPress's warm-up request recorded for
 * the run's theme ({@code wp_get_global_settings()}, {@code wp_get_global_styles()} and
 * {@code wp_theme_has_theme_json()}), it answers them, so the comparison shows what the theme engine and the blocks
 * print, not the missing resolver. Before that it answers what blocks-render's {@link ClassicGlobalSettings} answers.
 * Every other run of the application keeps the theme engine's own bean.
 */
@Alternative
@ApplicationScoped
public class RecordedGlobalSettings implements GlobalSettings {

    private final GlobalSettings classic = new ClassicGlobalSettings();

    private volatile WordPressRenderSite.GlobalSettingsDump recorded;

    /** Answers WordPress's recorded settings, styles and theme.json flag from now on. */
    public void use(WordPressRenderSite.GlobalSettingsDump dump) {
        Objects.requireNonNull(dump, "dump");
        if (!dump.settings().isObject() || !dump.styles().isObject()) {
            throw new IllegalArgumentException("the recorded settings and styles must be objects");
        }
        recorded = dump;
    }

    @Override
    public JsonNode settings() {
        WordPressRenderSite.GlobalSettingsDump dump = recorded;
        return dump == null ? classic.settings() : dump.settings().deepCopy();
    }

    @Override
    public JsonNode styles() {
        WordPressRenderSite.GlobalSettingsDump dump = recorded;
        return dump == null ? classic.styles() : dump.styles().deepCopy();
    }

    @Override
    public Optional<JsonNode> setting(String... path) {
        WordPressRenderSite.GlobalSettingsDump dump = recorded;
        return dump == null ? classic.setting(path) : at(dump.settings(), path);
    }

    @Override
    public Optional<JsonNode> style(String... path) {
        WordPressRenderSite.GlobalSettingsDump dump = recorded;
        return dump == null ? classic.style(path) : at(dump.styles(), path);
    }

    @Override
    public boolean themeHasThemeJson() {
        WordPressRenderSite.GlobalSettingsDump dump = recorded;
        return dump == null ? classic.themeHasThemeJson() : dump.themeHasThemeJson();
    }

    /** The node at {@code path}, copied; empty when a step is missing or not an object. */
    private static Optional<JsonNode> at(JsonNode tree, String... path) {
        JsonNode node = tree;
        for (String step : path) {
            if (node == null || !node.isObject()) {
                return Optional.empty();
            }
            node = node.get(step);
        }
        return Optional.ofNullable(node).map(JsonNode::deepCopy);
    }
}
