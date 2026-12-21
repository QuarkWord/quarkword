package org.quarkword.core.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeMods;
import org.quarkword.core.theme.Themes;

/**
 * The theme mods of the current site, read from its options on every call through {@link SiteContext#options()}, with
 * the names and the active theme of {@link Themes}. Nothing is kept between calls, so each site reads its own mods.
 */
@ApplicationScoped
public class OptionThemeMods implements ThemeMods {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final String CUSTOM_LOGO = "custom_logo";

    private final SiteContext site;
    private final Themes themes;

    @Inject
    public OptionThemeMods(SiteContext site, Themes themes) {
        this.site = site;
        this.themes = themes;
    }

    @Override
    public ObjectNode all() {
        if (!site.isResolved()) {
            return NODES.objectNode();
        }
        SiteOptions options = site.options();
        Optional<JsonNode> stylesheet = option(options, "stylesheet");
        String slug = stylesheet.isPresent()
                ? PhpValues.toPhpString(stylesheet.get())
                : themes.active().stylesheet();
        Optional<JsonNode> mods = option(options, "theme_mods_" + slug);
        if (mods.isEmpty()) {
            Optional<JsonNode> current = option(options, "current_theme");
            String name;
            if (current.isPresent()) {
                name = PhpValues.toPhpString(current.get());
            } else if (stylesheet.isPresent() && themes.find(slug).isEmpty()) {
                // WordPress's theme object for a stylesheet that is not installed carries the stylesheet as its Name
                name = slug;
            } else {
                name = themes.active().theme().header("Name");
            }
            mods = option(options, "mods_" + name);
        }
        return mods.map(OptionThemeMods::asMods).orElseGet(NODES::objectNode);
    }

    @Override
    public Optional<JsonNode> get(String name) {
        return stored(name).filter(value -> !(value.isBoolean() && !value.booleanValue()));
    }

    @Override
    public JsonNode get(String name, String fallback, String siteUrl) {
        Optional<JsonNode> stored = stored(name);
        if (stored.isPresent()) {
            return stored.get();
        }
        return fallback == null ? NODES.nullNode() : TextNode.valueOf(formatted(fallback, siteUrl));
    }

    @Override
    public JsonNode get(String name, JsonNode fallback, String siteUrl) {
        if (fallback != null && fallback.isTextual()) {
            return get(name, fallback.textValue(), siteUrl);
        }
        Optional<JsonNode> stored = stored(name);
        if (stored.isPresent()) {
            return stored.get();
        }
        return fallback == null ? NODES.nullNode() : fallback.deepCopy();
    }

    /**
     * The value {@code get_theme_mod} finds before its default: {@code site_logo} for {@code custom_logo} whenever that
     * option exists, else the mod when it is set ({@code null} is not).
     */
    private Optional<JsonNode> stored(String name) {
        if (name == null || !site.isResolved()) {
            return Optional.empty();
        }
        if (CUSTOM_LOGO.equals(name)) {
            Optional<JsonNode> logo = option(site.options(), "site_logo");
            if (logo.isPresent()) {
                return logo;
            }
        }
        JsonNode value = all().get(name);
        return value == null || value.isNull() ? Optional.empty() : Optional.of(value);
    }

    /** The default formatted with the active theme's directory URIs, as {@code get_theme_mod} formats a text default. */
    private String formatted(String fallback, String siteUrl) {
        if (!hasTextConversion(fallback)) {
            return fallback;
        }
        ActiveTheme active = themes.active();
        return PhpSprintf.format(
                        withoutTrailingPercent(fallback),
                        List.of(active.templateDirectoryUri(siteUrl), active.stylesheetDirectoryUri(siteUrl)))
                .orElse(fallback);
    }

    /**
     * Whether the text holds a {@code %} that does not follow another {@code %}, then optional digits (with an
     * optional {@code $} after them), then {@code s}.
     */
    static boolean hasTextConversion(String text) {
        int n = text.length();
        for (int i = 0; i < n; i++) {
            if (text.charAt(i) != '%' || (i > 0 && text.charAt(i - 1) == '%')) {
                continue;
            }
            int j = i + 1;
            while (j < n && text.charAt(j) >= '0' && text.charAt(j) <= '9') {
                j++;
            }
            if (j > i + 1 && j < n && text.charAt(j) == '$') {
                j++;
            }
            if (j < n && text.charAt(j) == 's') {
                return true;
            }
        }
        return false;
    }

    /**
     * The text without one {@code %} that does not follow another {@code %} at its end, or just before a line feed
     * that ends it (where a pattern's end also matches).
     */
    static String withoutTrailingPercent(String text) {
        int n = text.length();
        int at = -1;
        if (n >= 1 && text.charAt(n - 1) == '%') {
            at = n - 1;
        } else if (n >= 2 && text.charAt(n - 1) == '\n' && text.charAt(n - 2) == '%') {
            at = n - 2;
        }
        if (at < 0 || (at > 0 && text.charAt(at - 1) == '%')) {
            return text;
        }
        return text.substring(0, at) + text.substring(at + 1);
    }

    /**
     * An option as {@code get_option} answers it: absent when not stored or stored as {@code false}, {@code ""} when
     * stored as {@code null}. A name no option can have (built from a stored value: too long, or holding NUL) names
     * none.
     */
    private static Optional<JsonNode> option(SiteOptions options, String name) {
        try {
            OptionNames.normalize(name);
        } catch (IllegalArgumentException noSuchName) {
            return Optional.empty();
        }
        Optional<JsonNode> value = options.get(name);
        if (value.isEmpty() || (value.get().isBoolean() && !value.get().booleanValue())) {
            return Optional.empty();
        }
        return value.get().isNull() ? Optional.of(TextNode.valueOf("")) : value;
    }

    /** A stored mods value as PHP reads it: an object as it is, a list by index, anything else as no mods. */
    private static ObjectNode asMods(JsonNode value) {
        if (value.isObject()) {
            return (ObjectNode) value.deepCopy();
        }
        ObjectNode mods = NODES.objectNode();
        if (value.isArray()) {
            for (int i = 0; i < value.size(); i++) {
                mods.set(Integer.toString(i), value.get(i).deepCopy());
            }
        }
        return mods;
    }
}
