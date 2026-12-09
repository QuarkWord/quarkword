package org.quarkword.coreblocks.runtime;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.ThemeSupports;

/**
 * The style handles WordPress registers, as far as QuarkWord's rendering enqueues them: the handles of the core
 * blocks for the active theme's kind (the per-block {@code -theme} handles only under a block theme, which loads core
 * block assets separately from {@code init} on), the shared block library handles, and WordPress's own styles that
 * QuarkWord's renderers enqueue ({@link #WORDPRESS_STYLES}). The theme's kind is asked on every call, so a theme that
 * changes, or differs per site, is followed. It replaces blocks-render's default registry, which counts every handle as
 * registered; without the WordPress core data it answers as that default does.
 */
@Singleton
public class CoreStyleRegistry implements StyleRegistry {

    /**
     * WordPress's own style handles that QuarkWord's renderers enqueue, with the stylesheet WordPress registers for
     * each: the audio and video players' style.
     */
    static final Map<String, String> WORDPRESS_STYLES =
            Map.of("wp-mediaelement", "wp-includes/js/mediaelement/wp-mediaelement.min.css");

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

    /**
     * The handles registered for the active theme's kind, each with its stylesheet's path relative to the site root
     * (empty for a handle WordPress registers without one); empty without the WordPress core data, where every handle
     * counts as registered.
     */
    public Map<String, Optional<String>> handles() {
        return isBlockTheme.getAsBoolean() ? blockTheme : classic;
    }
}
