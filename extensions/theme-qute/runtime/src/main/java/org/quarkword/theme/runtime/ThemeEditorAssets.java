package org.quarkword.theme.runtime;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.StyleTags;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;

/**
 * The current site's active theme as the block editor shows it: the {@code editorStyles} of the theme's
 * {@code quarkword-theme.json}, then of its parent's (WordPress runs the child's {@code functions.php} first), each
 * looked up as WordPress's {@code get_theme_file_path} looks it up (the theme's own path when the theme has the name,
 * else its parent's) and left out when that path is no file (a directory of the theme, or a name neither has), each
 * given with its text and WordPress's {@code get_theme_file_uri} as its URL; none unless the active theme supports
 * {@code editor-styles}. A file declared twice is given twice.
 *
 * <p>The editor canvas's theme elements are those WordPress prints among its core style sheets: the inline CSS of the
 * block styles the theme and its parent declare, in the registry's order, in the {@code wp-block-library-inline-css}
 * element (the editor loads the block library as one sheet, so every such CSS goes there; a {@code </style} in it is
 * written with CSS escapes); the {@code wp-block-library-theme-css} link to WordPress's core file when the theme
 * supports {@code wp-block-styles}; then the site's two font elements ({@link GlobalStylesData#iframeFontElements}).
 * The block style registrations are the declared styles, then the styles the theme's style partials register, as the
 * site's global styles resolved them ({@link ResolvedStyles#blockStylePartials()}), each as {@code {name, label}}.
 *
 * <p>Each answer reads the current site's active theme ({@link ThemeRegistry#active()}) and global styles; nothing is
 * kept. Outside a site the default theme answers. When the site's global styles cannot be read, the partials and the
 * fonts are left out and the declared styles still answer.
 */
@ApplicationScoped
public class ThemeEditorAssets implements EditorThemeAssets {

    private static final Logger LOG = Logger.getLogger(ThemeEditorAssets.class);

    private static final Kses KSES = Kses.wordPress();

    /** The block library's handle, whose inline element holds the block styles' CSS in the editor. */
    static final String BLOCK_LIBRARY = "wp-block-library";

    /** WordPress's core sheet of the block library's opinionated styles, below the site's URL. */
    static final String BLOCK_LIBRARY_THEME_FILE = "/wp-includes/css/dist/block-library/theme.min.css";

    /** The WordPress release whose core files QuarkWord names. */
    static final String WORDPRESS_VERSION = "7.1.3";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final ThemeRegistry themes;
    private final ThemeBlockStyles blockStyles;
    private final GlobalStyles globalStyles;
    private final GlobalStylesData globalStylesData;

    @Inject
    public ThemeEditorAssets(
            ThemeRegistry themes,
            ThemeBlockStyles blockStyles,
            GlobalStyles globalStyles,
            GlobalStylesData globalStylesData) {
        this.themes = Objects.requireNonNull(themes, "themes");
        this.blockStyles = Objects.requireNonNull(blockStyles, "blockStyles");
        this.globalStyles = Objects.requireNonNull(globalStyles, "globalStyles");
        this.globalStylesData = Objects.requireNonNull(globalStylesData, "globalStylesData");
    }

    @Override
    public List<EditorStyleFile> editorStyles(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        ActiveThemeView view = themes.active();
        if (!view.active().supports().has("editor-styles")) {
            return List.of();
        }
        List<EditorStyleFile> files = new ArrayList<>();
        for (InstalledTheme theme : view.chain()) {
            for (String path : theme.declaration().editorStyles()) {
                Optional<ThemeFile> file = view.themeFilePath(path);
                if (file.isPresent()) {
                    files.add(new EditorStyleFile(file.get().text(), view.fileUri(siteUrl, path)));
                }
            }
        }
        return List.copyOf(files);
    }

    @Override
    public String iframeStyles(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        ActiveThemeView view = themes.active();
        StringBuilder html = new StringBuilder();
        List<String> inline = new ArrayList<>();
        blockStyles.inlineStylesByBlock().values().forEach(inline::addAll);
        html.append(StyleTags.inline(BLOCK_LIBRARY, inline));
        if (view.active().supports().has("wp-block-styles")) {
            html.append("<link rel='stylesheet' id='")
                    .append(Kses.escAttr(BLOCK_LIBRARY + "-theme-css"))
                    .append("' href='")
                    .append(KSES.escUrl(siteUrl + BLOCK_LIBRARY_THEME_FILE + "?ver=" + WORDPRESS_VERSION))
                    .append("' media='all' />\n");
        }
        try {
            GlobalStylesData.FontElements fonts = globalStylesData.iframeFontElements(siteUrl);
            html.append(fonts.merged()).append(fonts.variations());
        } catch (RuntimeException e) {
            // the canvas keeps the theme's other elements rather than failing
            LOG.debugf(e, "The font faces of the site could not be read; the editor canvas gets none");
        }
        return html.toString();
    }

    @Override
    public List<BlockStyleRegistration> declaredBlockStyles() {
        // WordPress's registry: per block type in first registration order, a name registered again keeping its place
        Map<String, Map<String, String>> registry = new LinkedHashMap<>();
        for (InstalledTheme theme : themes.active().chain()) {
            for (ThemeDeclaration.BlockStyle style : theme.declaration().blockStyles()) {
                registry.computeIfAbsent(style.block(), block -> new LinkedHashMap<>())
                        .put(style.name(), style.label());
            }
        }
        try {
            globalStyles.current().blockStylePartials().forEach((block, partials) -> {
                Map<String, String> names = registry.computeIfAbsent(block, name -> new LinkedHashMap<>());
                for (ResolvedStyles.BlockStyleLabel partial : partials) {
                    names.put(partial.name(), partial.label());
                }
            });
        } catch (RuntimeException e) {
            // the editor keeps the theme's declared styles rather than failing
            LOG.debugf(e, "The block style partials of the site could not be read; the declared styles answer");
        }
        List<BlockStyleRegistration> registrations = new ArrayList<>();
        registry.forEach((block, names) -> names.forEach((name, label) -> {
            ObjectNode style = NODES.objectNode();
            style.put("name", name);
            style.put("label", label);
            registrations.add(new BlockStyleRegistration(block, style));
        }));
        return List.copyOf(registrations);
    }
}
