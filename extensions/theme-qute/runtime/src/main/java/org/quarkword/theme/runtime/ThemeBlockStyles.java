package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeRegistry;

/**
 * The block styles of the current site, WordPress's {@code WP_Block_Styles_Registry}: the {@code blockStyles} of the
 * active theme's {@code quarkword-theme.json} and of its parent's, as WordPress runs a child theme's
 * {@code functions.php} before its parent's, then the styles the theme's style partials register, as the site's global
 * styles resolved them ({@link ResolvedStyles#blockStyleRegistry()}); never a type's own {@code block.json} styles,
 * which WordPress does not register. The inline CSS ({@link #inlineStyles}) is the declarations': a style a later
 * declaration registers again for the same block replaces the earlier one in its place, as WordPress's registry
 * replaces it.
 *
 * <p>Each answer reads the current site's active theme ({@link ThemeRegistry#active()}) and resolved styles
 * ({@link GlobalStyles#current()}); what is kept is the installed themes' immutable declarations, never anything per
 * site. Outside a site the default theme answers. When the site's global styles cannot be resolved, {@link #has}
 * answers from the declarations alone.
 */
@ApplicationScoped
public class ThemeBlockStyles implements RegisteredBlockStyles {

    private static final Logger LOG = Logger.getLogger(ThemeBlockStyles.class);

    private final ThemeRegistry themes;
    private final GlobalStyles globalStyles;

    @Inject
    public ThemeBlockStyles(ThemeRegistry themes, GlobalStyles globalStyles) {
        this.themes = Objects.requireNonNull(themes, "themes");
        this.globalStyles = Objects.requireNonNull(globalStyles, "globalStyles");
    }

    @Override
    public boolean has(String blockName, String styleName) {
        if (blockName == null || styleName == null) {
            return false;
        }
        List<String> registered;
        try {
            registered = globalStyles.current().blockStyleRegistry().get(blockName);
        } catch (RuntimeException e) {
            // the page keeps the theme's declared styles rather than failing
            LOG.debugf(e, "The block style registry of the site could not be read; the declared styles answer");
            return declared(blockName).containsKey(styleName);
        }
        return registered != null && registered.contains(styleName);
    }

    @Override
    public List<String> inlineStyles(String blockName) {
        if (blockName == null) {
            return List.of();
        }
        List<String> css = new ArrayList<>();
        for (Optional<String> inline : declared(blockName).values()) {
            inline.ifPresent(css::add);
        }
        return List.copyOf(css);
    }

    /**
     * The inline CSS of every style the active theme and its parent declare, by block type in the order WordPress's
     * registry lists them (each block where its first style was registered, its styles in registration order, a style
     * registered again keeping its first place); only the block types with any inline CSS. WordPress adds this CSS to
     * each type's generated style handle when it is registered, else to {@code wp-block-library}.
     */
    public Map<String, List<String>> inlineStylesByBlock() {
        Map<String, Map<String, Optional<String>>> byBlock = new LinkedHashMap<>();
        for (InstalledTheme theme : themes.active().chain()) {
            for (ThemeDeclaration.BlockStyle style : theme.declaration().blockStyles()) {
                byBlock.computeIfAbsent(style.block(), block -> new LinkedHashMap<>())
                        .put(style.name(), style.inlineStyle());
            }
        }
        Map<String, List<String>> css = new LinkedHashMap<>();
        byBlock.forEach((block, styles) -> {
            List<String> inline = new ArrayList<>();
            styles.values().forEach(value -> value.ifPresent(inline::add));
            if (!inline.isEmpty()) {
                css.put(block, List.copyOf(inline));
            }
        });
        return Collections.unmodifiableMap(css);
    }

    /** The styles the active theme and its parent declare for {@code blockName}, by name in registration order. */
    private Map<String, Optional<String>> declared(String blockName) {
        Map<String, Optional<String>> styles = new LinkedHashMap<>();
        for (InstalledTheme theme : themes.active().chain()) {
            for (ThemeDeclaration.BlockStyle style : theme.declaration().blockStyles()) {
                if (style.block().equals(blockName)) {
                    styles.put(style.name(), style.inlineStyle());
                }
            }
        }
        return styles;
    }
}
