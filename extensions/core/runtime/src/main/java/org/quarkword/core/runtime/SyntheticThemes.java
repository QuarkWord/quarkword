package org.quarkword.core.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.quarkus.arc.DefaultBean;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.configuration.ConfigurationException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;

/**
 * The installed themes when no theme module is installed: one synthetic classic theme, named {@code QuarkWord}, active
 * on every site. Its features are the ones {@code quarkword.theme.synthetic.*} declares, after the two every
 * WordPress theme has; by default it declares nothing. It reads no option and no request, so every site and the
 * start-up see the same theme. The configuration is checked when the application starts: a value WordPress does not
 * know fails the start, naming the key and the value.
 */
@ApplicationScoped
@DefaultBean
public class SyntheticThemes implements Themes {

    /** The configuration prefix, for the start-up messages. */
    static final String PREFIX = "quarkword.theme.synthetic.";

    /** The values of {@code html5} WordPress knows. */
    static final List<String> HTML5 =
            List.of("search-form", "comment-form", "comment-list", "gallery", "caption", "script", "style");

    /** The post formats beyond {@code standard}, in WordPress's order. */
    static final List<String> POST_FORMATS =
            List.of("aside", "chat", "gallery", "link", "image", "quote", "status", "video", "audio");

    private static final String NAME = "QuarkWord";

    private static final String DESCRIPTION = "The synthetic theme QuarkWord serves to the block editor.";

    private final ActiveTheme active;

    /** Builds the theme from the configuration; a value WordPress does not know fails here. */
    @Inject
    public SyntheticThemes(SyntheticThemeConfig config) {
        this.active = build(config);
    }

    /** Observing the start creates the bean, so the constructor's check fails the start, not the first request. */
    void start(@Observes StartupEvent started) {
        // nothing more: the constructor has built and checked the theme
    }

    @Override
    public List<ThemeInfo> installed() {
        return List.of(active.theme());
    }

    @Override
    public Optional<ThemeInfo> find(String stylesheet) {
        return active.stylesheet().equals(stylesheet) ? Optional.of(active.theme()) : Optional.empty();
    }

    @Override
    public ActiveTheme active() {
        return active;
    }

    private static ActiveTheme build(SyntheticThemeConfig config) {
        List<String> problems = new ArrayList<>();
        checkKnown(problems, "html5", config.html5(), HTML5);
        checkKnown(problems, "post-formats", config.postFormats(), POST_FORMATS);
        if (!problems.isEmpty()) {
            throw new ConfigurationException("quarkword-core: " + String.join("; ", problems));
        }
        return new ActiveTheme(theme(config), Optional.empty(), supports(config), config.contentWidth());
    }

    private static void checkKnown(
            List<String> problems, String key, Optional<List<String>> values, List<String> known) {
        for (String value : values.orElse(List.of())) {
            if (!known.contains(value)) {
                problems.add(PREFIX + key + " names " + value + ", which is not one of " + String.join(", ", known));
            }
        }
    }

    private static ThemeInfo theme(SyntheticThemeConfig config) {
        String stylesheet = config.stylesheet();
        Map<String, String> headers = new LinkedHashMap<>();
        for (String key : List.of(
                "Name",
                "ThemeURI",
                "Description",
                "Author",
                "AuthorURI",
                "Version",
                "Template",
                "Status",
                "TextDomain",
                "DomainPath",
                "RequiresWP",
                "RequiresPHP",
                "UpdateURI")) {
            headers.put(key, "");
        }
        headers.put("Name", NAME);
        headers.put("Description", DESCRIPTION);
        headers.put("Status", "publish");
        Map<String, String> display = new LinkedHashMap<>();
        display.put("Name", NAME);
        display.put("ThemeURI", "");
        display.put("Description", DESCRIPTION);
        display.put("Author", "Anonymous");
        display.put("AuthorURI", "");
        display.put("Tags", "");
        return new ThemeInfo(
                stylesheet,
                stylesheet,
                headers,
                display,
                JsonNodeFactory.instance.arrayNode(),
                config.blockTheme(),
                false,
                Optional.empty(),
                Optional.empty());
    }

    /**
     * The two features every theme has, then WordPress's block-theme defaults for a block theme ({@code block-templates}
     * included, as WordPress adds it to every block theme), then each declared
     * feature in the configuration's order: {@code html5}, {@code post-formats} and the flags.
     */
    private static ThemeSupportSet supports(SyntheticThemeConfig config) {
        ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
        if (config.blockTheme()) {
            supports.blockThemeDefaults(true);
        }
        list(supports, "html5", config.html5());
        list(supports, "post-formats", config.postFormats());
        flag(supports, "align-wide", config.alignWide());
        flag(supports, "automatic-feed-links", config.automaticFeedLinks());
        flag(supports, "customize-selective-refresh-widgets", config.customizeSelectiveRefreshWidgets());
        flag(supports, "dark-editor-style", config.darkEditorStyle());
        flag(supports, "disable-custom-colors", config.disableCustomColors());
        flag(supports, "disable-custom-font-sizes", config.disableCustomFontSizes());
        flag(supports, "disable-custom-gradients", config.disableCustomGradients());
        flag(supports, "disable-layout-styles", config.disableLayoutStyles());
        flag(supports, "editor-styles", config.editorStyles());
        flag(supports, "post-thumbnails", config.postThumbnails());
        flag(supports, "responsive-embeds", config.responsiveEmbeds());
        flag(supports, "title-tag", config.titleTag());
        flag(supports, "wp-block-styles", config.wpBlockStyles());
        return supports.build();
    }

    private static void list(ThemeSupportSet.Builder supports, String feature, Optional<List<String>> values) {
        if (values.isEmpty() || values.get().isEmpty()) {
            return;
        }
        ArrayNode list = JsonNodeFactory.instance.arrayNode();
        values.get().forEach(list::add);
        supports.add(feature, List.<JsonNode>of(list));
    }

    private static void flag(ThemeSupportSet.Builder supports, String feature, boolean declared) {
        if (declared) {
            supports.add(feature, List.of());
        }
    }
}
