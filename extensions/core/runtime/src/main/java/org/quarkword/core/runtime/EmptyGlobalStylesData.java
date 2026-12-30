package org.quarkword.core.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.theme.GlobalStylesData;

/**
 * The global styles data when no module resolves it: a site without theme data. Every answer is a new empty value, so
 * a caller may change what it gets.
 */
@ApplicationScoped
@DefaultBean
public class EmptyGlobalStylesData implements GlobalStylesData {

    /** Two empty objects. */
    @Override
    public ThemeStyles themeStyles() {
        return empty();
    }

    /** No variation. */
    @Override
    public List<JsonNode> styleVariations() {
        return List.of();
    }

    /** No user post. */
    @Override
    public Optional<PostId> userPostId() {
        return Optional.empty();
    }

    /** Two empty objects, whatever the content. */
    @Override
    public ThemeStyles userStyles(String postContent) {
        Objects.requireNonNull(postContent, "postContent");
        return empty();
    }

    /** An empty object. */
    @Override
    public JsonNode globalSettings() {
        return JsonNodeFactory.instance.objectNode();
    }

    /** False: nothing resolves the data. */
    @Override
    public boolean resolved() {
        return false;
    }

    /** No link. */
    @Override
    public List<ThemeFileLink> themeFileLinks(JsonNode data, String siteUrl) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(siteUrl, "siteUrl");
        return List.of();
    }

    /** No entry. */
    @Override
    public List<EditorStyleEntry> editorGlobalStyles(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        return List.of();
    }

    /** Two empty texts. */
    @Override
    public EditorDuotone editorDuotone() {
        return new EditorDuotone("", "");
    }

    /** Two empty elements. */
    @Override
    public FontElements iframeFontElements(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        return new FontElements("", "");
    }

    private static ThemeStyles empty() {
        return new ThemeStyles(JsonNodeFactory.instance.objectNode(), JsonNodeFactory.instance.objectNode());
    }
}
