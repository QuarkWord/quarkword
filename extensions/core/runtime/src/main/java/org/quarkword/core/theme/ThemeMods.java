package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Optional;

/**
 * The current site's theme mods, as WordPress's {@code get_theme_mods()} and {@code get_theme_mod()} read them. They
 * are read from the site's options on every call and never written.
 *
 * <ul>
 *   <li>The mods are the option {@code theme_mods_{stylesheet}}, where stylesheet is the site's raw {@code stylesheet}
 *       option (even when it names no installed theme), else the active theme's stylesheet.
 *   <li>When that option does not exist, the older option {@code mods_{name}} is read, where name is the site's
 *       {@code current_theme} option, else the {@code stylesheet} option itself when it names no installed theme
 *       (WordPress's theme object for a missing theme carries the stylesheet as its Name), else the active theme's
 *       {@code Name}.
 *   <li>A value that is not an array reads as no mods. A PHP list is an array: its items are the mods {@code 0},
 *       {@code 1}, ...
 *   <li>An option stored as {@code false} counts as absent, one stored as {@code null} reads as {@code ""}.
 *   <li>The {@code custom_logo} mod is the site's {@code site_logo} option whenever that option exists, whatever it
 *       holds; only without it does the stored mod show.
 * </ul>
 */
public interface ThemeMods {

    /**
     * {@code get_theme_mods()}: the mods, by name; empty when none are stored, when the stored value is not an array
     * and without a current site. A copy.
     */
    ObjectNode all();

    /**
     * {@code get_theme_mod(name)} with no default: the stored value, or for {@code custom_logo} the {@code site_logo}
     * option whenever it exists; empty for WordPress's {@code false} (not stored, stored as {@code null} or
     * {@code false}).
     */
    Optional<JsonNode> get(String name);

    /**
     * {@code get_theme_mod(name, fallback)} with a text default: the stored value (which wins even when it is
     * {@code false}, {@code 0} or {@code ""}, and is never formatted), else {@code fallback}. A fallback holding
     * {@code %s}, {@code %1$s} or {@code %2$s} (a {@code %} not after another {@code %}, optional digits and
     * {@code $}, then {@code s}) is formatted as PHP's {@code sprintf} does with the template directory URI and the
     * stylesheet directory URI built on {@code siteUrl} (the caller's {@code LinkBuilder.siteUrl()}), after one
     * trailing {@code %} not after another is dropped. A fallback PHP's {@code sprintf} would fail on (a third
     * argument, an unknown conversion, argument number 0) comes back unformatted. A null fallback gives
     * {@code null} when nothing is stored.
     */
    JsonNode get(String name, String fallback, String siteUrl);

    /**
     * {@code get_theme_mod(name, fallback)} with any default: a text default as {@link #get(String, String, String)}
     * formats it; any other value (a number, a list, a boolean) comes back as it is.
     */
    JsonNode get(String name, JsonNode fallback, String siteUrl);
}
