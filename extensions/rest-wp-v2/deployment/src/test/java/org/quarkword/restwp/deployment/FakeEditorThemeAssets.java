package org.quarkword.restwp.deployment;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.List;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.core.theme.Themes;

/**
 * The editor assets of QuarkWord's own test themes, as the theme module gives them (php runs of the edit screen on the
 * themes' twins): {@code qwrest}'s {@code assets/editor.css}, which its child {@code qwrestkid} gets from the parent's
 * folder, the block library's inline CSS of {@code qwrest}'s declared block style and the three block style
 * registrations (the declared style, then the two style partials), the same for the child; {@code qwedclassic}'s
 * {@code editor.css} and its link to the block library's theme sheet (it supports {@code wp-block-styles}); nothing for
 * the other themes. The active theme is the site's, through core's theme interface.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FakeEditorThemeAssets implements EditorThemeAssets {

    static final String REST_CSS = ".editor-styles-wrapper{color:#111111}\n";

    static final String CLASSIC_CSS = "body{color:#123456}\n";

    /** {@code qwrest}'s canvas element: the inline CSS of its declared block style. */
    static final String REST_IFRAME = "<style id=\"wp-block-library-inline-css\">\n"
            + ".is-style-qwrest-check{list-style:square}\n/*# sourceURL=wp-block-library-inline-css */\n</style>\n";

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

    @Override
    public String iframeStyles(String siteUrl) {
        return switch (themes.active().stylesheet()) {
            case "qwrest", "qwrestkid" -> REST_IFRAME;
            case "qwedclassic" -> classicLink(siteUrl);
            default -> "";
        };
    }

    /** {@code qwedclassic}'s canvas element: the block library's theme sheet under the site's URL. */
    static String classicLink(String siteUrl) {
        return "<link rel='stylesheet' id='wp-block-library-theme-css' href='" + siteUrl
                + "/wp-includes/css/dist/block-library/theme.min.css?ver=7.1.3' media='all' />\n";
    }

    @Override
    public List<BlockStyleRegistration> declaredBlockStyles() {
        return switch (themes.active().stylesheet()) {
            case "qwrest", "qwrestkid" ->
                List.of(
                        registration("core/list", "qwrest-check", "Check"),
                        registration("core/group", "card", "Card"),
                        registration("core/group", "band", "Band"));
            default -> List.of();
        };
    }

    private static BlockStyleRegistration registration(String block, String name, String label) {
        return new BlockStyleRegistration(
                block, JsonNodeFactory.instance.objectNode().put("name", name).put("label", label));
    }
}
