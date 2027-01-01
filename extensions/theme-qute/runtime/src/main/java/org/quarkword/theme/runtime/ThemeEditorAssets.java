package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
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
 * <p>Each answer reads the current site's active theme ({@link ThemeRegistry#active()}); nothing is kept. Outside a
 * site the default theme answers.
 */
@ApplicationScoped
public class ThemeEditorAssets implements EditorThemeAssets {

    private final ThemeRegistry themes;

    @Inject
    public ThemeEditorAssets(ThemeRegistry themes) {
        this.themes = Objects.requireNonNull(themes, "themes");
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
}
