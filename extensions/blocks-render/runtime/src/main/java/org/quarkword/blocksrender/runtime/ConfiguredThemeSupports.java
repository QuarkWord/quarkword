package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ThemeSupports;

/**
 * The theme supports of QuarkWord's synthetic theme, read from {@code quarkword.blocks-render.theme.*}: by default
 * the html5 markup kinds a current classic theme declares (comment form and list, search form, gallery, caption,
 * style and script), responsive embeds and wide alignments, no appearance tools, layout styles on, no content
 * width, the stylesheet {@code quarkword}, not a block theme.
 */
@ApplicationScoped
@DefaultBean
public class ConfiguredThemeSupports implements ThemeSupports {

    private final List<String> html5;
    private final boolean responsiveEmbeds;
    private final boolean alignWide;
    private final boolean appearanceTools;
    private final boolean disableLayoutStyles;
    private final OptionalInt contentWidth;
    private final String stylesheet;
    private final boolean blockTheme;

    @Inject
    public ConfiguredThemeSupports(BlocksRenderConfig config) {
        BlocksRenderConfig.Theme theme = config.theme();
        this.html5 = List.copyOf(theme.html5());
        this.responsiveEmbeds = theme.responsiveEmbeds();
        this.alignWide = theme.alignWide();
        this.appearanceTools = theme.appearanceTools();
        this.disableLayoutStyles = theme.disableLayoutStyles();
        this.contentWidth = theme.contentWidth();
        this.stylesheet = theme.stylesheet();
        this.blockTheme = theme.blockTheme();
    }

    @Override
    public boolean has(String feature) {
        Objects.requireNonNull(feature, "feature");
        return switch (feature) {
            case "html5" -> !html5.isEmpty();
            case "responsive-embeds" -> responsiveEmbeds;
            case "align-wide" -> alignWide;
            case "appearance-tools" -> appearanceTools;
            case "disable-layout-styles" -> disableLayoutStyles;
            default -> false;
        };
    }

    @Override
    public boolean has(String feature, String argument) {
        Objects.requireNonNull(argument, "argument");
        if ("html5".equals(feature)) {
            return html5.contains(argument);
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
}
