package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.TemplateNames;
import org.quarkword.core.theme.TemplateNames.DefaultTemplateType;
import org.quarkword.core.theme.TemplateNames.TemplatePartArea;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.ThemeUrls;
import org.quarkword.lib.wprestschema.RestSchema;
import org.quarkword.lib.wprestschema.Sanitized;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestUrls;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.taxonomy.ThemeTermPosts;

/**
 * A theme's record and links as WordPress's themes routes answer them.
 *
 * <ul>
 *   <li>The plain fields are the theme's {@code style.css} header values; each rich field's {@code raw} is that value
 *       and its {@code rendered} the value WordPress displays (marked up, texturised; {@code Anonymous} for no author).
 *   <li>The active theme alone has its {@code theme_supports} (the 24 features WordPress shows, in its order, each
 *       as WordPress's schema sanitises the feature's first argument), WordPress's default template types and template
 *       part areas, and directory URLs from the active theme (so a child's {@code template_uri} is its parent's).
 *   <li>Every URL is under the site URL the caller passes, in the request's scheme; the stylesheet is encoded in the
 *       directory URLs and left as it is in the links, as WordPress writes them.
 *   <li>The links: the theme itself and the collection; its user global styles when a published global-styles post of
 *       the theme exists on the site (never created on a read: the global styles module seeds the active theme's post
 *       when the theme is activated, which the editor's preload map names too, where WordPress creates it on the first
 *       read); the export of the active block theme, whose target hints allow GET to a caller who may export and
 *       nothing to anyone else.
 * </ul>
 */
@ApplicationScoped
class ThemeRecords {

    private static final String USER_GLOBAL_STYLES = "https://api.w.org/user-global-styles";

    private static final String EXPORT_THEME = "https://api.w.org/export-theme";

    @Inject
    ThemeTermPosts themePosts;

    @Inject
    ThemePermissions permissions;

    /** WordPress's default template types and template part areas, as core's data gives them, made at start-up. */
    private ObjectNode defaults;

    /** The lists are read when the application starts, so a broken resource fails the start. */
    void start(@Observes StartupEvent started) {
        defaults = defaults();
    }

    /**
     * The theme's record without its links, in WordPress's field order: {@code active} is the current site's active
     * theme when {@code theme} is that theme (its active-only fields are then added), else empty; {@code siteUrl} is
     * the request's site URL.
     */
    ObjectNode record(ThemeInfo theme, Optional<ActiveTheme> active, String siteUrl) {
        ObjectNode record = RestJson.NODES.objectNode();
        record.put("stylesheet", theme.stylesheet());
        record.put("template", theme.template());
        record.put("requires_php", theme.header("RequiresPHP"));
        record.put("requires_wp", theme.header("RequiresWP"));
        record.put("textdomain", theme.header("TextDomain"));
        record.put("version", theme.header("Version"));
        record.put(
                "screenshot",
                theme.screenshot()
                        .map(file -> ThemeUrls.file(ThemeUrls.directory(siteUrl, theme.stylesheet()), file))
                        .orElse(""));
        record.set("author", rich(theme, "Author"));
        record.set("author_uri", rich(theme, "AuthorURI"));
        record.set("description", rich(theme, "Description"));
        record.set("name", rich(theme, "Name"));
        ObjectNode tags = record.putObject("tags");
        tags.set("raw", theme.tags());
        tags.put("rendered", displayed(theme, "Tags"));
        record.set("theme_uri", rich(theme, "ThemeURI"));
        record.put("status", active.isPresent() ? "active" : "inactive");
        if (active.isPresent()) {
            record.set("theme_supports", supports(active.get().supports()));
        }
        record.put("is_block_theme", theme.blockTheme());
        if (active.isPresent()) {
            record.put("stylesheet_uri", active.get().stylesheetDirectoryUri(siteUrl));
            record.put("template_uri", active.get().templateDirectoryUri(siteUrl));
            record.set(
                    "default_template_types",
                    defaults.get("default_template_types").deepCopy());
            record.set(
                    "default_template_part_areas",
                    defaults.get("default_template_part_areas").deepCopy());
        } else {
            record.put("stylesheet_uri", ThemeUrls.directory(siteUrl, theme.stylesheet()));
            record.put("template_uri", ThemeUrls.directory(siteUrl, theme.template()));
        }
        return record;
    }

    /**
     * The theme's links for {@code request}: itself (the caller's target hints are added when rendered), the collection,
     * its user global styles when their post exists, and the export when it is the active block theme.
     */
    Links links(ThemeInfo theme, boolean active, RestRequest request, RestUrls urls) {
        Links links = Links.none()
                .add("self", urls.route("/wp/v2/themes/" + theme.stylesheet()))
                .add("collection", urls.route("/wp/v2/themes"));
        Optional<Long> styles = themePosts
                .newestPublished("wp_global_styles", theme.stylesheet())
                .map(post -> post.value());
        if (styles.isPresent()) {
            links = links.add(USER_GLOBAL_STYLES, urls.route("/wp/v2/global-styles/" + styles.get()));
        }
        if (active && theme.blockTheme()) {
            ObjectNode hints = RestJson.NODES.objectNode();
            ArrayNode allow = hints.putArray("allow");
            if (permissions.mayExport(request)) {
                allow.add("GET");
            }
            links = links.add(EXPORT_THEME, urls.route("/wp-block-editor/v1/export"), Map.of("targetHints", hints));
        }
        return links;
    }

    private static ObjectNode rich(ThemeInfo theme, String header) {
        ObjectNode value = RestJson.NODES.objectNode();
        value.put("raw", theme.header(header));
        value.put("rendered", displayed(theme, header));
        return value;
    }

    private static String displayed(ThemeInfo theme, String header) {
        String value = theme.display().get(header);
        return value == null ? "" : value;
    }

    /**
     * The 24 features in WordPress's order, each as WordPress shows it: an unsupported feature its schema default
     * (false, or {@code ["standard"]} for the post formats); a supported boolean feature true; the post formats
     * {@code standard} followed by the theme's formats; any other feature its first argument (or its stored
     * {@code true}) sanitised by the feature's schema. A value the sanitising cannot give (WordPress stops on it with
     * a PHP error, or it is not a finite number) shows the default.
     */
    static ObjectNode supports(ThemeSupportSet set) {
        ObjectNode features = RestJson.NODES.objectNode();
        JsonNode properties = ThemesController.SCHEMA.at("/properties/theme_supports/properties");
        properties.properties().forEach(property -> {
            String name = property.getKey();
            JsonNode schema = property.getValue();
            String feature = name.equals("formats") ? "post-formats" : name;
            features.set(name, support(set, feature, schema));
        });
        return features;
    }

    private static JsonNode support(ThemeSupportSet set, String feature, JsonNode schema) {
        JsonNode fallback = schema.get("default").deepCopy();
        Optional<JsonNode> stored = set.has(feature) ? set.get(feature) : Optional.empty();
        if (stored.isEmpty()) {
            return fallback;
        }
        if (feature.equals("post-formats")) {
            return formats(stored.get());
        }
        if (schema.path("type").isTextual() && schema.path("type").textValue().equals("boolean")) {
            return BooleanNode.TRUE;
        }
        JsonNode first =
                stored.get().isArray() && !stored.get().isEmpty() ? stored.get().get(0) : stored.get();
        Sanitized sanitized = RestSchema.sanitize(first, schema);
        if (sanitized.isError() || !finite(sanitized.value())) {
            return fallback;
        }
        return phpArrays(sanitized.value());
    }

    /**
     * The value with every empty map as an empty list: each value here is a PHP array, which PHP's encoder writes as
     * {@code []} when empty.
     */
    private static JsonNode phpArrays(JsonNode value) {
        if (value.isObject() && value.isEmpty()) {
            return RestJson.NODES.arrayNode();
        }
        if (value.isObject()) {
            ObjectNode copy = RestJson.NODES.objectNode();
            value.properties().forEach(entry -> copy.set(entry.getKey(), phpArrays(entry.getValue())));
            return copy;
        }
        if (value.isArray()) {
            ArrayNode copy = RestJson.NODES.arrayNode();
            value.forEach(item -> copy.add(phpArrays(item)));
            return copy;
        }
        return value;
    }

    /** {@code standard} followed by the values of the first argument, in order (a map's values, its keys dropped). */
    private static ArrayNode formats(JsonNode stored) {
        ArrayNode formats = RestJson.NODES.arrayNode();
        formats.add("standard");
        JsonNode first = stored.isArray() && !stored.isEmpty() ? stored.get(0) : null;
        if (first != null && first.isContainerNode()) {
            first.forEach(format -> formats.add(format.deepCopy()));
        }
        return formats;
    }

    /** Whether every number in the value is finite: PHP's JSON encoder refuses the others. */
    private static boolean finite(JsonNode value) {
        if (value.isNumber()) {
            return !value.isFloatingPointNumber() || Double.isFinite(value.doubleValue());
        }
        for (JsonNode child : value) {
            if (!finite(child)) {
                return false;
            }
        }
        return true;
    }

    /** The two lists in WordPress's field order: each type's title, description and slug; each area's fields. */
    private static ObjectNode defaults() {
        ObjectNode lists = RestJson.NODES.objectNode();
        ArrayNode types = lists.putArray("default_template_types");
        for (DefaultTemplateType type : TemplateNames.defaultTypes().values()) {
            ObjectNode entry = types.addObject();
            entry.put("title", type.title());
            entry.put("description", type.description());
            entry.put("slug", type.slug());
        }
        ArrayNode areas = lists.putArray("default_template_part_areas");
        for (TemplatePartArea area : TemplateNames.defaultPartAreas()) {
            ObjectNode entry = areas.addObject();
            entry.put("area", area.area());
            entry.put("label", area.label());
            entry.put("description", area.description());
            entry.put("icon", area.icon());
            entry.put("area_tag", area.areaTag());
        }
        return lists;
    }
}
