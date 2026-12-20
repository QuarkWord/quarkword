package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Optional;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.ThemeUrls;
import org.quarkword.core.theme.Themes;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostTypes;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestUrls;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.security.Capabilities;

/**
 * The theme QuarkWord tells the block editor about: a classic theme named {@code quarkword} that exists only as the
 * record the themes routes serve, since no theme is installed. Its header fields are what WordPress answers for a
 * theme whose style sheet declares a name and a description only (the author rendered "Anonymous", the other fields
 * empty); its features are the active theme's ({@link Themes}, read on every request: without a theme module the
 * synthetic theme of {@code quarkword.theme.synthetic.*}), answered under the 24 feature keys WordPress shows, in
 * WordPress's order, each undeclared feature at its default (false, or {@code ["standard"]} for the post formats);
 * its directory URL is that of {@code quarkword} under the current site's URL, in the request's scheme; the default
 * template types and template part areas are WordPress's own lists, which do not depend on the theme. It links its
 * user global styles and the theme export to nobody: there are no global styles routes, and only a block theme
 * exports.
 *
 * <p>Who may view it is WordPress's rule: a caller who switches themes (or manages the network's) sees every theme,
 * and a caller who may edit posts of some type sees the active one.
 */
@ApplicationScoped
public class SyntheticTheme {

    @Inject
    LinkBuilder permalinks;

    /** The theme's directory name, its {@code stylesheet} and {@code template}. */
    public static final String STYLESHEET = "quarkword";

    /** The file holding WordPress's default template types and template part areas. */
    static final String DEFAULTS = "/org/quarkword/restwp/theme-template-defaults.json";

    private static final String NAME = "QuarkWord";

    private static final String DESCRIPTION = "The synthetic theme QuarkWord serves to the block editor.";

    @Inject
    Themes themes;

    @Inject
    Capabilities capabilities;

    @Inject
    PostTypes types;

    @Inject
    PostPermissions permissions;

    /** WordPress's default template types and template part areas, read from the class path when it starts. */
    private ObjectNode defaults;

    /** The recorded lists are read when the application starts, so a broken resource fails the start. */
    void start(@Observes StartupEvent started) {
        defaults = readDefaults();
    }

    /** Whether the caller may see every theme: {@code switch_themes} or {@code manage_network_themes}. */
    public boolean managesThemes(RestRequest request) {
        return capabilities.can(request.identity(), "switch_themes", Optional.empty())
                || capabilities.can(request.identity(), "manage_network_themes", Optional.empty());
    }

    /** Whether the caller may see the active theme: a theme manager, or anyone who may edit posts of some type. */
    public boolean mayViewActive(RestRequest request) {
        return managesThemes(request) || EditorAccess.canEditAnyType(request, types, permissions);
    }

    /** The theme's record without its links, in WordPress's field order, for the site {@code urls} serves. */
    public ObjectNode record(RestUrls urls) {
        ObjectNode theme = RestJson.NODES.objectNode();
        theme.put("stylesheet", STYLESHEET);
        theme.put("template", STYLESHEET);
        theme.put("requires_php", "");
        theme.put("requires_wp", "");
        theme.put("textdomain", "");
        theme.put("version", "");
        theme.put("screenshot", "");
        theme.set("author", rendered("", "Anonymous"));
        theme.set("author_uri", rendered("", ""));
        theme.set("description", rendered(DESCRIPTION, DESCRIPTION));
        theme.set("name", rendered(NAME, NAME));
        ObjectNode tags = theme.putObject("tags");
        tags.putArray("raw");
        tags.put("rendered", "");
        theme.set("theme_uri", rendered("", ""));
        theme.put("status", "active");
        ActiveTheme active = themes.active();
        theme.set("theme_supports", supports(active.supports()));
        theme.put("is_block_theme", active.blockTheme());
        String siteUrl = permalinks.siteUrl();
        // the directory of the record's own stylesheet, so the record agrees with its name and its self link
        String directory = ThemeUrls.directory(siteUrl, STYLESHEET);
        theme.put("stylesheet_uri", directory);
        theme.put("template_uri", directory);
        ObjectNode lists = defaults;
        theme.set("default_template_types", lists.get("default_template_types").deepCopy());
        theme.set(
                "default_template_part_areas",
                lists.get("default_template_part_areas").deepCopy());
        return theme;
    }

    /** The theme's links: itself (the caller's target hints are added when rendered) and the collection. */
    public Links links(RestUrls urls) {
        return Links.none()
                .add("self", urls.route("/wp/v2/themes/" + STYLESHEET))
                .add("collection", urls.route("/wp/v2/themes"));
    }

    private static ObjectNode rendered(String raw, String rendered) {
        ObjectNode value = RestJson.NODES.objectNode();
        value.put("raw", raw);
        value.put("rendered", rendered);
        return value;
    }

    /**
     * The 24 feature keys in WordPress's order: a boolean feature is whether the theme supports it; {@code html5} its
     * markup kinds, else false; {@code formats} {@code standard} followed by the supported formats;
     * {@code post-thumbnails} true for every type, its post types, or false; a feature whose argument is a list of
     * settings or presets its first argument, else false.
     */
    static ObjectNode supports(ThemeSupportSet set) {
        ObjectNode features = RestJson.NODES.objectNode();
        flag(features, set, "align-wide");
        flag(features, set, "automatic-feed-links");
        flag(features, set, "block-templates");
        flag(features, set, "block-template-parts");
        argument(features, set, "custom-background");
        argument(features, set, "custom-header");
        argument(features, set, "custom-logo");
        flag(features, set, "customize-selective-refresh-widgets");
        flag(features, set, "dark-editor-style");
        flag(features, set, "disable-custom-colors");
        flag(features, set, "disable-custom-font-sizes");
        flag(features, set, "disable-custom-gradients");
        flag(features, set, "disable-layout-styles");
        argument(features, set, "editor-color-palette");
        argument(features, set, "editor-font-sizes");
        argument(features, set, "editor-gradient-presets");
        argument(features, set, "editor-spacing-sizes");
        flag(features, set, "editor-styles");
        Optional<JsonNode> html5 = set.get("html5").map(SyntheticTheme::firstArgument);
        if (html5.isPresent()) {
            features.set("html5", values(html5.get()));
        } else {
            features.put("html5", false);
        }
        ArrayNode formats = RestJson.NODES.arrayNode();
        formats.add("standard");
        set.get("post-formats").map(SyntheticTheme::firstArgument).ifPresent(list -> formats.addAll(values(list)));
        features.set("formats", formats);
        Optional<JsonNode> thumbnails = set.get("post-thumbnails");
        if (thumbnails.isEmpty()) {
            features.put("post-thumbnails", false);
        } else if (thumbnails.get().isArray() && !thumbnails.get().isEmpty()) {
            features.set("post-thumbnails", values(thumbnails.get().get(0)));
        } else {
            features.put("post-thumbnails", true);
        }
        flag(features, set, "responsive-embeds");
        flag(features, set, "title-tag");
        flag(features, set, "wp-block-styles");
        return features;
    }

    private static void flag(ObjectNode features, ThemeSupportSet set, String feature) {
        features.put(feature, set.has(feature));
    }

    private static void argument(ObjectNode features, ThemeSupportSet set, String feature) {
        Optional<JsonNode> value = set.get(feature).map(SyntheticTheme::firstArgument);
        if (value.isPresent()) {
            features.set(feature, value.get());
        } else {
            features.put(feature, false);
        }
    }

    /** The first argument of a stored value; an empty list when there is none. */
    private static JsonNode firstArgument(JsonNode stored) {
        return stored.isArray() && !stored.isEmpty() ? stored.get(0) : RestJson.NODES.arrayNode();
    }

    /** The values of a list, or of an array with gaps in its indexes (stored as an object), in order. */
    private static ArrayNode values(JsonNode list) {
        ArrayNode values = RestJson.NODES.arrayNode();
        if (list.isArray() || list.isObject()) {
            list.forEach(value -> values.add(value.deepCopy()));
        }
        return values;
    }

    private static ObjectNode readDefaults() {
        try (InputStream in = SyntheticTheme.class.getResourceAsStream(DEFAULTS)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + DEFAULTS);
            }
            return (ObjectNode) RestJson.READER.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
