package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.lib.wpthemejson.UserContent;

/**
 * The global styles data of the current site's active theme, as the block editor's REST routes read it: the theme's
 * data without the user's styles, its style variations, the site's user post, a post content read as WordPress shows
 * it, and the site's settings with every origin merged.
 */
@ApplicationScoped
public class ResolvedGlobalStylesData implements GlobalStylesData {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final GlobalStylesResolver resolver;

    @Inject
    public ResolvedGlobalStylesData(GlobalStylesResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public ThemeStyles themeStyles() {
        ThemeJson theme = resolver.activeBundle().mergedUpToTheme();
        return new ThemeStyles(theme.settings(), object(theme.rawData().get("styles")));
    }

    @Override
    public List<JsonNode> styleVariations() {
        return resolver.activeBundle().styleVariations().stream()
                .map(StyleVariation::data)
                .toList();
    }

    @Override
    public Optional<PostId> userPostId() {
        return resolver.current().userPostId();
    }

    /**
     * The content read as the user origin is read, the caps first: content past them, content not flagged as user
     * global styles and content that does not decode give two empty objects. The guard is not applied: this is the
     * post as stored, not what a page prints.
     */
    @Override
    public ThemeStyles userStyles(String postContent) {
        Objects.requireNonNull(postContent, "postContent");
        ThemeJsonEnvironment environment = resolver.activeBundle().environment();
        PhpArrays.Decoded decoded = PhpArrays.decode(postContent);
        if (decoded.value().flatMap(environment.limits()::check).isPresent()) {
            return new ThemeStyles(NODES.objectNode(), NODES.objectNode());
        }
        JsonNode data = UserContent.read(environment, postContent).data().rawData();
        return new ThemeStyles(object(data.get("settings")), object(data.get("styles")));
    }

    @Override
    public JsonNode globalSettings() {
        return resolver.currentSite().resolution().settings();
    }

    /** An object node as it is; anything else, or nothing, as an empty object. */
    private static JsonNode object(JsonNode node) {
        return node != null && node.isObject() ? node : NODES.objectNode();
    }
}
