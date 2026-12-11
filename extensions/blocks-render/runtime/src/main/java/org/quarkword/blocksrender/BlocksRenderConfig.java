package org.quarkword.blocksrender;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.util.List;
import java.util.OptionalInt;

/** Settings of the content renderer, read when the application starts. */
@ConfigMapping(prefix = "quarkword.blocks-render")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface BlocksRenderConfig {

    /** Whether rendering wants unminified assets, WordPress's {@code SCRIPT_DEBUG}. */
    @WithDefault("false")
    boolean scriptDebug();

    /**
     * How many images and iframes of the main loop load eagerly in one request before the rest get
     * {@code loading="lazy"}, WordPress's {@code wp_omit_loading_attr_threshold}.
     */
    @WithDefault("3")
    int omitLoadingThreshold();

    /**
     * Whether content images and iframes get {@code loading="lazy"} at all, WordPress's
     * {@code wp_lazy_loading_enabled}.
     */
    @WithDefault("true")
    boolean lazyLoading();

    /**
     * How deep blocks may nest in the content the renderer parses (1 to 1,024, the parser's own cap). Rendering
     * recurses once per level, so the depth bounds the thread stack a render needs: at the default about 540 KB once C1
     * compiles the render (about 320 KB interpreted, less once C2 compiles it), which with the JVM's guard zones fits a
     * 1 MB worker thread but not half of one. Content nested deeper is left as stored, with a warning, by the
     * block-hooks pass (whose wrapper takes one level), {@code do_blocks} and the excerpt's block removal. The same
     * number of levels bounds every block render of one request, however started: a nested block takes one, a
     * renderer's re-entry (its own {@code do_blocks}, {@code BlockInstance.render}, {@code BlockRenders}) 32, and a
     * render past the limit gives {@code ""} with one warning per request.
     */
    @WithDefault("512")
    int maxDepth();

    /** What the active theme declares, for the default {@link ThemeSupports} bean. */
    Theme theme();

    /** The content's embeds ({@code [embed]} and URLs alone on a line). */
    Embed embed();

    interface Embed {

        /**
         * How many oEmbed provider exchanges one request may start; an embed beyond them gets the fallback (a link,
         * or the URL as written) and nothing is cached for it.
         */
        @WithDefault("20")
        int maxFetches();
    }

    interface Theme {

        /**
         * The HTML5 markup the theme opts into ({@code html5}): {@code comment-form}, {@code comment-list},
         * {@code search-form}, {@code gallery}, {@code caption}, {@code style}, {@code script}. An empty list
         * declares nothing.
         */
        @WithDefault("comment-form,comment-list,search-form,gallery,caption,style,script")
        List<String> html5();

        /** Responsive embed wrappers ({@code responsive-embeds}). */
        @WithDefault("true")
        boolean responsiveEmbeds();

        /** Wide and full alignments ({@code align-wide}). */
        @WithDefault("true")
        boolean alignWide();

        /** No generated layout styles ({@code disable-layout-styles}). */
        @WithDefault("false")
        boolean disableLayoutStyles();

        /** The theme's {@code $content_width} in pixels; unset by default. */
        OptionalInt contentWidth();

        /** The active stylesheet (theme directory name). */
        @WithDefault("quarkword")
        String stylesheet();

        /** Whether the theme is a block theme. */
        @WithDefault("false")
        boolean blockTheme();
    }
}
