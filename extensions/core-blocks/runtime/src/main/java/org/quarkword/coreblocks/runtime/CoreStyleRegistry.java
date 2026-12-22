package org.quarkword.coreblocks.runtime;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.blocksrender.ThemeSupports;

/**
 * The style handles WordPress registers, as far as QuarkWord's pages enqueue them: the handles of the core blocks for
 * the active theme's kind (the per-block {@code -theme} handles only under a block theme, which loads core block assets
 * separately from {@code init} on), the shared block library handles, and WordPress's own styles that QuarkWord's
 * pages enqueue ({@link #WORDPRESS_STYLES}). The theme's kind is asked on every call, so a theme that changes, or
 * differs per site, is followed. It replaces blocks-render's default registry, which counts every handle as
 * registered; without the WordPress core data it answers as that default does.
 *
 * <p>It is also the {@link StyleSource} of those handles, registered as WordPress registers them: a core block's
 * stylesheet under the page's site URL ({@code {site}/wp-includes/blocks/{name}/style.min.css}), the other
 * stylesheets from the site's root ({@code /wp-includes/...}), WordPress's version as their {@code ver} and their
 * dependencies. No stylesheet is ever printed inline: WordPress's CSS files are not part of QuarkWord.
 */
@Singleton
public class CoreStyleRegistry implements StyleRegistry, StyleSource {

    /**
     * WordPress's own style handles, not in the core block data, that QuarkWord's pages enqueue, with the stylesheet
     * WordPress registers for each: the audio and video players' styles, the classic theme styles and the empty
     * template alert's style.
     */
    static final Map<String, String> WORDPRESS_STYLES = orderedMap(
            "mediaelement", "wp-includes/js/mediaelement/mediaelementplayer-legacy.min.css",
            "wp-mediaelement", "wp-includes/js/mediaelement/wp-mediaelement.min.css",
            "classic-theme-styles", "wp-includes/css/classic-themes.min.css",
            "wp-empty-template-alert", "wp-includes/css/wp-empty-template-alert.min.css");

    /** The dependencies WordPress registers for core handles; every other core handle has none. */
    static final Map<String, List<String>> DEPENDENCIES = Map.of(
            "wp-mediaelement", List.of("mediaelement"),
            "wp-block-editor", List.of("wp-components", "wp-preferences"),
            "wp-block-editor-content", List.of("wp-components"));

    /** The versions WordPress registers that are not its own version. */
    static final Map<String, String> VERSIONS = Map.of("mediaelement", "4.2.17");

    /** Where the core block stylesheets are, the ones registered with the site's URL in front. */
    private static final String BLOCKS = "wp-includes/blocks/";

    private final String version;

    private final boolean present;
    private final Map<String, Optional<String>> classic;
    private final Map<String, Optional<String>> blockTheme;
    private final BooleanSupplier isBlockTheme;

    @Inject
    public CoreStyleRegistry(ClasspathCoreAssetData data, ThemeSupports theme) {
        this(data, theme::blockTheme);
    }

    /** The registry of an application that asks {@code isBlockTheme} whether the active theme is a block theme. */
    public CoreStyleRegistry(ClasspathCoreAssetData data, BooleanSupplier isBlockTheme) {
        this.present = data.present();
        this.version = data.wordPressVersion();
        this.classic = handles(data, false);
        this.blockTheme = handles(data, true);
        this.isBlockTheme = Objects.requireNonNull(isBlockTheme, "isBlockTheme");
    }

    private static Map<String, Optional<String>> handles(ClasspathCoreAssetData data, boolean blockTheme) {
        Map<String, Optional<String>> registered = new LinkedHashMap<>();
        if (data.present()) {
            registered.putAll(data.styleHandles(blockTheme));
            WORDPRESS_STYLES.forEach((handle, path) -> registered.putIfAbsent(handle, Optional.of(path)));
        }
        return Collections.unmodifiableMap(registered);
    }

    @Override
    public boolean registered(String handle) {
        Objects.requireNonNull(handle, "handle");
        return !present || handles().containsKey(handle);
    }

    @Override
    public List<String> dependencies(String handle) {
        return registered(handle) ? DEPENDENCIES.getOrDefault(handle, List.of()) : List.of();
    }

    /**
     * The registration of a core handle for the active theme's kind: its stylesheet's address (empty for a handle
     * registered without one), its dependencies, WordPress's version (another for a few bundled libraries), media
     * {@code all}, never a file to inline. Empty for any other handle, and without the WordPress core data.
     */
    @Override
    public Optional<RegisteredStyle> style(String handle, String siteUrl) {
        if (handle == null || !present) {
            return Optional.empty();
        }
        Optional<String> path = handles().get(handle);
        if (path == null) {
            return Optional.empty();
        }
        Optional<String> src =
                path.map(file -> file.startsWith(BLOCKS) ? (siteUrl == null ? "" : siteUrl) + "/" + file : "/" + file);
        return Optional.of(new RegisteredStyle(
                handle,
                src,
                DEPENDENCIES.getOrDefault(handle, List.of()),
                Optional.of(VERSIONS.getOrDefault(handle, version)),
                "all",
                Optional.empty()));
    }

    /**
     * The handles registered for the active theme's kind, each with its stylesheet's path relative to the site root
     * (empty for a handle WordPress registers without one); empty without the WordPress core data, where every handle
     * counts as registered.
     */
    public Map<String, Optional<String>> handles() {
        return isBlockTheme.getAsBoolean() ? blockTheme : classic;
    }

    private static Map<String, String> orderedMap(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }
}
