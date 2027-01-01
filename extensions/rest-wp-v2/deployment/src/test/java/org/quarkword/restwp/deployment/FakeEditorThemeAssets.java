package org.quarkword.restwp.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.List;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.core.theme.Themes;

/**
 * The editor style files of QuarkWord's own test themes, as the theme module gives them (php run of the edit screen on
 * the themes' twins): {@code qwrest}'s {@code assets/editor.css}, which its child {@code qwrestkid} gets from the
 * parent's folder, and {@code qwedclassic}'s {@code editor.css}; none for the other themes. The active theme is the
 * site's, through core's theme interface.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FakeEditorThemeAssets implements EditorThemeAssets {

    static final String REST_CSS = ".editor-styles-wrapper{color:#111111}\n";

    static final String CLASSIC_CSS = "body{color:#123456}\n";

    @Inject
    Themes themes;

    @Override
    public List<EditorStyleFile> editorStyles(String siteUrl) {
        return switch (themes.active().stylesheet()) {
            case "qwrest", "qwrestkid" ->
                List.of(new EditorStyleFile(REST_CSS, siteUrl + "/wp-content/themes/qwrest/assets/editor.css"));
            case "qwedclassic" ->
                List.of(new EditorStyleFile(CLASSIC_CSS, siteUrl + "/wp-content/themes/qwedclassic/editor.css"));
            default -> List.of();
        };
    }
}
