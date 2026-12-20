package org.quarkword.core.runtime;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The synthetic theme QuarkWord serves when no theme module is installed. By default it declares nothing, so it has
 * exactly what WordPress gives a classic theme declaring nothing: the {@code core-block-patterns} and
 * {@code widgets-block-editor} features. Each key below declares one feature, as the theme's
 * {@code add_theme_support} call would. These keys apply only when no theme module is installed.
 */
@ConfigMapping(prefix = "quarkword.theme.synthetic")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface SyntheticThemeConfig {

    /** The theme's directory name: WordPress's {@code stylesheet} and {@code template}. */
    @WithDefault("quarkword")
    String stylesheet();

    /**
     * Whether the theme is a block theme. A block theme first gets the features WordPress adds to every block theme
     * ({@code post-thumbnails}, {@code responsive-embeds}, {@code editor-styles}, {@code html5} and
     * {@code automatic-feed-links}), then the ones declared here.
     */
    @WithDefault("false")
    boolean blockTheme();

    /** The theme's {@code $content_width} in pixels; unset by default. */
    OptionalInt contentWidth();

    /**
     * The HTML5 markup the theme opts into ({@code html5}): any of {@code search-form}, {@code comment-form},
     * {@code comment-list}, {@code gallery}, {@code caption}, {@code script}, {@code style}, in the order given. Unset,
     * the feature is not declared.
     */
    Optional<List<String>> html5();

    /**
     * The post formats beyond {@code standard} the theme supports ({@code post-formats}): any of {@code aside},
     * {@code chat}, {@code gallery}, {@code link}, {@code image}, {@code quote}, {@code status}, {@code video},
     * {@code audio}, in the order given. Unset, the feature is not declared.
     */
    Optional<List<String>> postFormats();

    /** Wide and full alignments ({@code align-wide}). */
    @WithDefault("false")
    boolean alignWide();

    /** Feed links in the page head ({@code automatic-feed-links}). */
    @WithDefault("false")
    boolean automaticFeedLinks();

    /** Selective refresh of widgets in the Customizer ({@code customize-selective-refresh-widgets}). */
    @WithDefault("false")
    boolean customizeSelectiveRefreshWidgets();

    /** The dark editor style ({@code dark-editor-style}). */
    @WithDefault("false")
    boolean darkEditorStyle();

    /** No custom colours in the editor ({@code disable-custom-colors}). */
    @WithDefault("false")
    boolean disableCustomColors();

    /** No custom font sizes in the editor ({@code disable-custom-font-sizes}). */
    @WithDefault("false")
    boolean disableCustomFontSizes();

    /** No custom gradients in the editor ({@code disable-custom-gradients}). */
    @WithDefault("false")
    boolean disableCustomGradients();

    /** No generated layout styles ({@code disable-layout-styles}). */
    @WithDefault("false")
    boolean disableLayoutStyles();

    /** The editor styles wrapper ({@code editor-styles}). */
    @WithDefault("false")
    boolean editorStyles();

    /** Featured images for every post type ({@code post-thumbnails}). */
    @WithDefault("false")
    boolean postThumbnails();

    /** Responsive embedded content ({@code responsive-embeds}). */
    @WithDefault("false")
    boolean responsiveEmbeds();

    /** The document title tag ({@code title-tag}). */
    @WithDefault("false")
    boolean titleTag();

    /** WordPress's default block styles on the front end ({@code wp-block-styles}). */
    @WithDefault("false")
    boolean wpBlockStyles();
}
