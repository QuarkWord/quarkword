package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;

/**
 * One theme as WordPress 7.1.3 saw it in the block-supports recordings: the resource
 * {@code /supports-themes/<theme>.json}, written by the parity driver's {@code dump_theme} (see
 * {@code src/test/php/supports-driver.php}), holding the merged global settings and styles, the theme supports, the
 * registered block styles and whether the theme has a theme.json. The eleven themes are the nine test themes of the bs-<theme>.jsonl
 * recordings, Twenty Twenty-Five (the bt.jsonl recording's default) and the harness's own {@code qwclassic}.
 */
public final class ThemeFixture {

    /** Every dumped theme. */
    public static final List<String> THEMES = List.of(
            "classic",
            "classicsup",
            "nolayout",
            "tjmin",
            "gapfalse",
            "block",
            "fluid2",
            "fluidwide",
            "viewport",
            "twentytwentyfive",
            "qwclassic");

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String theme;
    private final JsonNode json;
    private final FixedGlobalSettings settings;
    private final FixedThemeSupports supports;
    private final RegisteredBlockStyles blockStyles;

    private ThemeFixture(String theme, JsonNode json) {
        this.theme = theme;
        this.json = json;
        this.settings = new FixedGlobalSettings(
                json.path("settings"),
                json.path("styles"),
                json.path("hasThemeJson").asBoolean());
        JsonNode width = json.path("contentWidth");
        this.supports = new FixedThemeSupports(
                json.path("themeSupports"),
                json.path("stylesheet").asText(theme),
                json.path("blockTheme").asBoolean(),
                width.isIntegralNumber() ? OptionalInt.of(width.intValue()) : OptionalInt.empty());
        JsonNode styles = json.path("blockStyles");
        this.blockStyles = (blockName, styleName) -> {
            for (JsonNode name : styles.path(blockName)) {
                if (name.isTextual() && name.textValue().equals(styleName)) {
                    return true;
                }
            }
            return false;
        };
    }

    /** Loads {@code /supports-themes/<theme>.json}. */
    public static ThemeFixture load(String theme) {
        Objects.requireNonNull(theme, "theme");
        String resource = "/supports-themes/" + theme + ".json";
        try (InputStream in = ThemeFixture.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalArgumentException("no theme fixture " + resource);
            }
            JsonNode json = JSON.readTree(in);
            if (!json.path("settings").isObject() || !json.path("styles").isObject()) {
                throw new IllegalStateException(resource + " holds no settings and styles objects");
            }
            return new ThemeFixture(theme, json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String theme() {
        return theme;
    }

    /** The whole dump, as the driver's {@code dump_theme} answers it. */
    public JsonNode json() {
        return json.deepCopy();
    }

    public FixedGlobalSettings globalSettings() {
        return settings;
    }

    public FixedThemeSupports themeSupports() {
        return supports;
    }

    public RegisteredBlockStyles blockStyles() {
        return blockStyles;
    }
}
