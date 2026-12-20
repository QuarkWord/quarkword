package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * One installed theme, as WordPress's {@code WP_Theme} answers it.
 *
 * @param stylesheet the theme's directory below the theme root; it may hold one {@code /} (a theme in a group
 *     directory)
 * @param template the parent theme's stylesheet, or {@code stylesheet} itself when the theme has no parent
 * @param headers the {@code style.css} header values as {@code WP_Theme::get()} gives them, by key: {@code Name},
 *     {@code ThemeURI}, {@code Description}, {@code Author}, {@code AuthorURI}, {@code Version}, {@code Template},
 *     {@code Status}, {@code TextDomain}, {@code DomainPath}, {@code RequiresWP}, {@code RequiresPHP} and
 *     {@code UpdateURI}
 * @param display the values {@code WP_Theme::display()} gives with markup: {@code Name}, {@code ThemeURI},
 *     {@code Description}, {@code Author}, {@code AuthorURI} and {@code Tags}
 * @param tags {@code get('Tags')}: an array, or an object when WordPress's indexes have gaps
 * @param blockTheme whether WordPress's {@code is_block_theme()} is true for it
 * @param hasThemeJson whether this theme's or its parent's {@code theme.json} exists
 * @param screenshot the screenshot's file name in this theme's own directory (a child does not inherit its
 *     parent's)
 * @param compatibleWith the stylesheet of the theme whose user templates this one accepts, when declared
 */
public record ThemeInfo(
        String stylesheet,
        String template,
        Map<String, String> headers,
        Map<String, String> display,
        JsonNode tags,
        boolean blockTheme,
        boolean hasThemeJson,
        Optional<String> screenshot,
        Optional<String> compatibleWith) {

    /** Copies the maps and the tags, so the record never changes. */
    public ThemeInfo {
        stylesheet = stylesheet == null ? "" : stylesheet;
        template = template == null ? stylesheet : template;
        headers = copy(headers);
        display = copy(display);
        tags = tags == null ? JsonNodeFactory.instance.arrayNode() : tags.deepCopy();
        screenshot = screenshot == null ? Optional.empty() : screenshot;
        compatibleWith = compatibleWith == null ? Optional.empty() : compatibleWith;
    }

    /** {@code get('Tags')}, a copy. */
    @Override
    public JsonNode tags() {
        return tags.deepCopy();
    }

    /** A header value as {@code WP_Theme::get()} gives it; {@code ""} for a header the theme does not set. */
    public String header(String key) {
        if (key == null) {
            return "";
        }
        String value = headers.get(key);
        return value == null ? "" : value;
    }

    /** The {@code Version} header; {@code ""} when not set. */
    public String version() {
        return header("Version");
    }

    /** Whether this theme is a child theme: its template names another theme. */
    public boolean child() {
        return !template.equals(stylesheet);
    }

    private static Map<String, String> copy(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return Map.of();
        }
        Map<String, String> copy = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            if (key != null && value != null) {
                copy.put(key, value);
            }
        });
        return Collections.unmodifiableMap(copy);
    }
}
