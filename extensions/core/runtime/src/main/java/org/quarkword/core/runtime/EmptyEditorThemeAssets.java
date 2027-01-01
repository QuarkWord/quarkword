package org.quarkword.core.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Objects;
import org.quarkword.core.theme.EditorThemeAssets;

/** The editor's theme assets when no theme module gives them: a theme without editor styles, block styles or fonts. */
@ApplicationScoped
@DefaultBean
public class EmptyEditorThemeAssets implements EditorThemeAssets {

    /** No file. */
    @Override
    public List<EditorStyleFile> editorStyles(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        return List.of();
    }

    /** No element. */
    @Override
    public String iframeStyles(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        return "";
    }

    /** No block style. */
    @Override
    public List<BlockStyleRegistration> declaredBlockStyles() {
        return List.of();
    }
}
