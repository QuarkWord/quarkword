package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.runtime.supports.DuotoneSvg;
import org.quarkword.core.PostId;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.lib.wpthemejson.DuotoneRoot;
import org.quarkword.lib.wpthemejson.EditorStyle;
import org.quarkword.lib.wpthemejson.FontFaces;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeFileUris;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.lib.wpthemejson.UserContent;

/**
 * The global styles data of the current site's active theme, as the block editor's REST routes and the editor read it:
 * the theme's data without the user's styles, its style variations, the site's user post, a post content read as
 * WordPress shows it, the site's settings with every origin merged, the theme file links of any data, the editor's
 * global styles and duotone entries and the iframe's font elements. Nothing it answers writes anything.
 */
@ApplicationScoped
public class ResolvedGlobalStylesData implements GlobalStylesData {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final GlobalStylesResolver resolver;
    private final ThemeSourceFiles files;

    @Inject
    public ResolvedGlobalStylesData(GlobalStylesResolver resolver, ThemeSourceFiles files) {
        this.resolver = resolver;
        this.files = files;
    }

    @Override
    public ThemeStyles themeStyles() {
        ThemeJson theme = resolver.activeBundle().mergedUpToTheme();
        return new ThemeStyles(theme.settings(), object(theme.rawData().get("styles")));
    }

    /**
     * The theme scope of the active theme's style variations: the files whose {@code blockTypes} WordPress does not
     * see as set, decided on each file as read, before the theme.json reading; the block scope (block style
     * partials) is left out.
     */
    @Override
    public List<JsonNode> styleVariations() {
        return resolver.activeBundle().styleVariations().stream()
                .filter(variation -> !variation.blockScope())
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

    /** True: the global styles module resolves the data. */
    @Override
    public boolean resolved() {
        return true;
    }

    /** The links against the active theme's files, the child's file when it has one, as the front resolves them. */
    @Override
    public List<ThemeFileLink> themeFileLinks(JsonNode data, String siteUrl) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(siteUrl, "siteUrl");
        String stylesheet = resolver.activeBundle().stylesheet();
        List<ThemeFileLink> links = new ArrayList<>();
        for (ThemeFileUris.Link link :
                ThemeFileUris.links(data, path -> files.themeFileUri(stylesheet, siteUrl, path))) {
            links.add(new ThemeFileLink(link.name(), link.target(), link.href()));
        }
        return List.copyOf(links);
    }

    /** The current site's editor entries, kept per editor address with its styles; the user origin guarded. */
    @Override
    public List<EditorStyleEntry> editorGlobalStyles(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        List<EditorStyleEntry> entries = new ArrayList<>();
        for (EditorStyle entry : resolver.current().editorEntries(siteUrl)) {
            entries.add(new EditorStyleEntry(entry.css(), entry.type(), entry.isGlobalStyles()));
        }
        return List.copyOf(entries);
    }

    /**
     * Every duotone preset of the current site's merged settings: their minified SVG filters, as WordPress prints them
     * without script debugging, and their {@code :root} variables. Not the front's used presets.
     */
    @Override
    public EditorDuotone editorDuotone() {
        ThemeJson merged = resolver.current().merged();
        StringBuilder svgs = new StringBuilder();
        for (DuotoneRoot.PresetFilter filter : DuotoneRoot.allPresetFilters(merged)) {
            svgs.append(DuotoneSvg.markup(filter.id(), filter.colors()));
        }
        return new EditorDuotone(svgs.toString(), DuotoneRoot.allPresetsCss(merged));
    }

    /** The current site's font faces' element and its theme style variations' element. */
    @Override
    public FontElements iframeFontElements(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        ResolvedStyles styles = resolver.current();
        return new FontElements(FontFaces.element(styles.fontFaces(siteUrl)), styles.variationFontFaces(siteUrl));
    }

    /** An object node as it is; anything else, or nothing, as an empty object. */
    private static JsonNode object(JsonNode node) {
        return node != null && node.isObject() ? node : NODES.objectNode();
    }
}
