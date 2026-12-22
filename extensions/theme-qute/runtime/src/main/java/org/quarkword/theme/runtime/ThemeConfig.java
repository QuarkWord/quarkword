package org.quarkword.theme.runtime;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.util.Optional;

/** Theme settings read when the application starts. */
@ConfigMapping(prefix = "quarkword.theme")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface ThemeConfig {

    /**
     * The {@code Cache-Control} header sent with every theme file served under {@code /wp-content/themes/}. Theme
     * file URLs carry the theme's version ({@code ?ver=}), so they may be cached for long. An empty value sends no
     * {@code Cache-Control} header.
     */
    @WithDefault("public, max-age=31536000, immutable")
    Optional<String> assetCacheControl();

    /**
     * The most bytes of stylesheets a page prints inline in place of links, WordPress's
     * {@code styles_inline_size_limit}: the queued stylesheets that may be inlined are taken smallest first while their
     * total stays within it. {@code 0} links every stylesheet. At least 0; a negative value stops the start.
     */
    @WithDefault("40000")
    int inlineStylesLimit();
}
