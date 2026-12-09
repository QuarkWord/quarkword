package org.quarkword.coreblocks.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wpscenario.WordPressTree;

/**
 * The global settings and theme supports of one of the markup comparison's themes, as WordPress 7.1.3 answers them
 * for that theme: the driver's {@code settings} dump ({@code src/test/php/markup-driver.php}), taken with php when the
 * test application is built and handed to it as a resource. The bean replaces the module's default
 * {@link GlobalSettings} and {@link ThemeSupports} beans. Nothing of the dump is committed.
 */
@ApplicationScoped
public class RecordedThemeSettings implements GlobalSettings, ThemeSupports {

    /** The resource the dump is handed to the application as. */
    static final String RESOURCE = "org/quarkword/coreblocks/deployment/recorded-theme-settings.json";

    /** The markup comparison's driver. */
    static final Path DRIVER = Path.of("src", "test", "php", "markup-driver.php");

    private final JsonNode settings;
    private final JsonNode styles;
    private final boolean themeHasThemeJson;
    private final boolean blockTheme;
    private final List<String> features;
    private final Optional<List<String>> html5;
    private final OptionalInt contentWidth;
    private final String stylesheet;

    public RecordedThemeSettings() {
        JsonNode dump = load();
        this.settings = dump.path("settings");
        this.styles = dump.path("styles");
        if (!settings.isObject() || !styles.isObject()) {
            throw new IllegalStateException(RESOURCE + " holds no settings and styles objects");
        }
        this.themeHasThemeJson = dump.path("theme_has_theme_json").asBoolean();
        this.blockTheme = dump.path("block_theme").asBoolean();
        JsonNode supports = dump.path("supports");
        this.features = texts(supports.path("features"));
        this.html5 = supports.path("html5").isArray() ? Optional.of(texts(supports.path("html5"))) : Optional.empty();
        this.contentWidth = supports.path("content_width").isInt()
                ? OptionalInt.of(supports.path("content_width").intValue())
                : OptionalInt.empty();
        this.stylesheet = supports.path("stylesheet").asText();
    }

    /**
     * {@code app} with the dump of {@code theme} as its resource. php runs only when the parity profile is on
     * ({@code wp.version} is set); otherwise the application gets no dump and this bean cannot be built, as no test
     * that uses it runs then.
     */
    static QuarkusExtensionTest install(String theme, Class<?>... classes) {
        Optional<String> dump = dump(theme);
        List<Class<?>> all = new ArrayList<>(List.of(classes));
        all.add(RecordedThemeSettings.class);
        return CoreBlocksApp.with(
                jar -> dump.ifPresent(json -> jar.addAsResource(new StringAsset(json), RESOURCE)),
                all.toArray(Class<?>[]::new));
    }

    /** WordPress's settings dump for {@code theme}, as JSON text; empty without the parity profile. */
    static Optional<String> dump(String theme) {
        String version = System.getProperty("wp.version", "");
        if (version.isBlank()) {
            return Optional.empty();
        }
        try {
            Path wordpress = WordPressTree.ensure(version);
            ObjectNode in = OracleJson.MAPPER.createObjectNode().put("fn", "settings");
            Map<String, JsonNode> out = PhpOracle.create(wordpress)
                    .withEnvironment("QW_THEME", theme)
                    .run(DRIVER, List.of(new PhpOracle.Case("settings-" + theme, in)));
            return Optional.of(OracleJson.MAPPER.writeValueAsString(out.get("settings-" + theme)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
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
        return themeHasThemeJson;
    }

    @Override
    public boolean has(String feature) {
        Objects.requireNonNull(feature, "feature");
        return features.contains(feature);
    }

    @Override
    public boolean has(String feature, String argument) {
        Objects.requireNonNull(argument, "argument");
        if ("html5".equals(feature)) {
            return html5.map(kinds -> kinds.contains(argument)).orElse(false);
        }
        return has(feature);
    }

    @Override
    public OptionalInt contentWidth() {
        return contentWidth;
    }

    @Override
    public String stylesheet() {
        return stylesheet;
    }

    @Override
    public boolean blockTheme() {
        return blockTheme;
    }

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

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(node -> out.add(node.asText()));
        return List.copyOf(out);
    }

    private static JsonNode load() {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + RESOURCE + ": the application was built without"
                        + " WordPress's settings dump (run with -Pwp-parity)");
            }
            return new ObjectMapper().readTree(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
