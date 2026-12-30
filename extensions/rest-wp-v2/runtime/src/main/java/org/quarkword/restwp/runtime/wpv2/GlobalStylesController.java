package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.core.theme.Themes;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Fields;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestUrls;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.ContextFilter;
import org.quarkword.restwp.runtime.LinkRenderer;
import org.quarkword.restwp.runtime.PhpValues;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.security.Capabilities;

/**
 * WordPress's global styles routes, read-only, at the place of the {@code wp_global_styles} post type in the posts
 * controller's pass (after the revisions routes, when the revisions module is present):
 *
 * <ul>
 *   <li>{@code /<base>/themes/<stylesheet>/variations} and {@code /<base>/themes/<stylesheet>}: the current site's
 *       active theme's style variations and its theme data ({@link GlobalStylesData}), for a caller who may edit posts
 *       of some type shown in REST or the theme's options ({@code rest_cannot_read_global_styles} otherwise); a
 *       stylesheet other than the active one, compared exactly as the request path decoded it, is
 *       {@code rest_theme_not_found}. Each answers the theme's file links ({@code wp:theme-file});
 *   <li>{@code /<base>/<id>}: any global styles post of the site (else {@code rest_global_styles_not_found}, before any
 *       capability), its edit context for a caller with {@code edit_post} on it, then {@code read_post}; its content
 *       read as user global styles, with WordPress's links. POST, PUT and PATCH check their arguments, then the post
 *       and {@code edit_post} ({@code rest_cannot_edit}), then answer 501 {@code rest_not_implemented}: nothing is
 *       written, and no read writes either.
 * </ul>
 */
@ApplicationScoped
class GlobalStylesController implements TypeRoutes {

    /** The post type whose routes these are. */
    static final String TYPE = "wp_global_styles";

    private static final String VARIATIONS_STYLESHEET = "(?P<stylesheet>[\\/\\s%\\w\\.\\(\\)\\[\\]\\@_\\-]+)";

    private static final String STYLESHEET = "(?P<stylesheet>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)";

    private static final String CANNOT_READ = "Sorry, you are not allowed to access the global styles on this site.";

    @Inject
    GlobalStylesData data;

    @Inject
    Themes themes;

    @Inject
    PostTypes types;

    @Inject
    PostPermissions permissions;

    @Inject
    Capabilities capabilities;

    @Inject
    TemplatePermissions templatePermissions;

    @Inject
    PostRepository rows;

    @Inject
    SiteContext site;

    @Inject
    RestUrls urls;

    @Inject
    LinkBuilder permalinks;

    @Inject
    PostFields postFields;

    /** The revisions routes; a bean only while the revisions module is present. */
    @Inject
    Instance<GlobalStylesRevisionRoutes> revisionRoutes;

    /** The revision count of the item's link; a bean only while the revisions module is present. */
    @Inject
    Instance<RevisionHistory> history;

    /** The caller's file types; a bean only while the media module is present. */
    @Inject
    Instance<EditorMedia> media;

    @Override
    public Set<String> postTypes() {
        return Set.of(TYPE);
    }

    @Override
    public void register(RouteRegistry routes, String postType) {
        PostTypeDefinition type = types.find(postType).orElseThrow();
        String namespace = TypeExtras.of(postType).restNamespace();
        String base = "/" + PostRoutes.base(type);
        if (revisionRoutes.isResolvable()) {
            revisionRoutes.get().register(routes, namespace, base.substring(1));
        }
        routes.route(namespace, base + "/themes/" + VARIATIONS_STYLESHEET + "/variations")
                .endpoint(Endpoint.of("GET")
                        .arg(GlobalStylesRecords.stylesheetArg())
                        .permission(this::mayReadTheme)
                        .handler(request -> variations(request))
                        .declareBatch(false)
                        .build())
                .register();
        routes.route(namespace, base + "/themes/" + STYLESHEET)
                .endpoint(Endpoint.of("GET")
                        .arg(GlobalStylesRecords.stylesheetArg())
                        .permission(this::mayReadTheme)
                        .handler(request -> themeItem(request, namespace, base))
                        .declareBatch(false)
                        .build())
                .register();
        routes.route(namespace, base + "/(?P<id>[\\/\\d+]+)")
                .schema(() -> GlobalStylesRecords.SCHEMA)
                .endpoint(Endpoint.of("GET")
                        .arg(GlobalStylesRecords.idArg())
                        .permission(this::mayRead)
                        .handler(request -> item(request, namespace, base))
                        .declareBatch(false)
                        .build())
                .endpoint(Endpoint.of("POST", "PUT", "PATCH")
                        .args(GlobalStylesRecords.writeArgs())
                        .permission(this::mayEdit)
                        .handler(request -> {
                            throw new RestException(GlobalStylesRecords.readOnly());
                        })
                        .declareBatch(false)
                        .build())
                .register();
    }

    // ---- permissions

    /** The theme routes' check: the theme's options, or editing posts of some type shown in REST. */
    private PermissionResult mayReadTheme(RestRequest request) {
        if (capabilities.can(request.identity(), "edit_theme_options", Optional.empty())) {
            return PermissionResult.allowed();
        }
        return templatePermissions.mayRead(request, "rest_cannot_read_global_styles", CANNOT_READ);
    }

    /**
     * The item's read checks in WordPress's order: the post, the edit context's {@code edit_post}, then
     * {@code read_post}.
     */
    private PermissionResult mayRead(RestRequest request) {
        Optional<PostSnapshot> found = post(request);
        if (found.isEmpty()) {
            return PermissionResult.denied(GlobalStylesRecords.notFound());
        }
        if (request.isEditContext() && !permissions.can(request.identity(), "edit_post", found.get())) {
            return PermissionResult.denied(RestError.of(
                    "rest_forbidden_context",
                    "Sorry, you are not allowed to edit this global style.",
                    request.authCode()));
        }
        if (!permissions.can(request.identity(), "read_post", found.get())) {
            return PermissionResult.denied(RestError.of(
                    "rest_cannot_view", "Sorry, you are not allowed to view this global style.", request.authCode()));
        }
        return PermissionResult.allowed();
    }

    /** The write checks: the post, then {@code edit_post} on it. */
    private PermissionResult mayEdit(RestRequest request) {
        Optional<PostSnapshot> found = post(request);
        if (found.isEmpty()) {
            return PermissionResult.denied(GlobalStylesRecords.notFound());
        }
        if (!permissions.can(request.identity(), "edit_post", found.get())) {
            return PermissionResult.denied(RestError.of(
                    "rest_cannot_edit", "Sorry, you are not allowed to edit this global style.", request.authCode()));
        }
        return PermissionResult.allowed();
    }

    // ---- handlers

    private RestResponse themeItem(RestRequest request, String namespace, String base) {
        // the request path was decoded once already, which is WordPress's one decoding of the item's stylesheet
        String stylesheet = TypesController.text(request.param("stylesheet"));
        if (!stylesheet.equals(themes.active().stylesheet())) {
            throw new RestException(RestError.of("rest_theme_not_found", "Theme not found.", 404));
        }
        Fields.Selection fields = Fields.forResponse(request, GlobalStylesRecords.SCHEMA);
        GlobalStylesData.ThemeStyles theme = data.themeStyles();
        ObjectNode body = RestJson.NODES.objectNode();
        if (fields.includes("settings")) {
            body.set("settings", theme.settings().deepCopy());
        }
        if (fields.includes("styles")) {
            body.set("styles", theme.styles().deepCopy());
        }
        RestResponse response =
                RestResponse.ok(ContextFilter.apply(body, GlobalStylesRecords.SCHEMA, request.context()));
        if (fields.includes("_links") || fields.includes("_embedded")) {
            Links links = Links.none().add("self", urls.route("/" + namespace + base + "/themes/" + stylesheet));
            links = GlobalStylesRecords.withThemeFiles(
                    links,
                    data.themeFileLinks(GlobalStylesRecords.withStyles(theme.styles()), permalinks.siteUrl()),
                    fileTypes());
            response = response.withLinks(links);
        }
        return response;
    }

    private RestResponse variations(RestRequest request) {
        String stylesheet = TypesController.text(request.param("stylesheet"));
        if (!stylesheet.equals(themes.active().stylesheet())) {
            throw new RestException(RestError.of("rest_theme_not_found", "Theme not found.", 404));
        }
        String siteUrl = permalinks.siteUrl();
        List<Map.Entry<String, String>> types = fileTypes();
        ArrayNode list = RestJson.NODES.arrayNode();
        for (JsonNode variation : data.styleVariations()) {
            JsonNode element = variation.deepCopy();
            Links links =
                    GlobalStylesRecords.withThemeFiles(Links.none(), data.themeFileLinks(variation, siteUrl), types);
            if (!links.isEmpty() && element instanceof ObjectNode object) {
                object.set("_links", LinkRenderer.render(links, request));
            }
            list.add(element);
        }
        return RestResponse.ok(list);
    }

    private RestResponse item(RestRequest request, String namespace, String base) {
        PostSnapshot post = post(request).orElseThrow(() -> new RestException(GlobalStylesRecords.notFound()));
        Fields.Selection fields = Fields.forResponse(request, GlobalStylesRecords.SCHEMA);
        GlobalStylesData.ThemeStyles user = data.userStyles(post.content());
        ObjectNode body = RestJson.NODES.objectNode();
        if (fields.includes("id")) {
            body.put("id", post.id().value());
        }
        if (fields.includes("title")) {
            ObjectNode title = body.putObject("title");
            if (fields.includes("title.raw")) {
                title.put("raw", post.title());
            }
            if (fields.includes("title.rendered")) {
                title.put("rendered", postFields.renderedTitle(post, request));
            }
        }
        if (fields.includes("settings")) {
            body.set("settings", user.settings().deepCopy());
        }
        if (fields.includes("styles")) {
            body.set("styles", user.styles().deepCopy());
        }
        RestResponse response =
                RestResponse.ok(ContextFilter.apply(body, GlobalStylesRecords.SCHEMA, request.context()));
        if (fields.includes("_links") || fields.includes("_embedded")) {
            response = response.withLinks(itemLinks(post, user, request, namespace, base));
        }
        return response;
    }

    /**
     * The item's links in WordPress's order: itself, its type, its revision history (the count of its revisions), the
     * theme files its styles name, then publishing for a caller with the type's {@code publish_posts} and the custom
     * CSS for one with {@code edit_css}, both pointing at the item.
     */
    private Links itemLinks(
            PostSnapshot post, GlobalStylesData.ThemeStyles user, RestRequest request, String namespace, String base) {
        String self = urls.route("/" + namespace + base + "/" + post.id().value());
        long count = history.isResolvable() ? history.get().of(post.id()).count() : 0;
        Links links = Links.none()
                .add("self", self)
                .add("about", urls.route("/" + namespace + "/types/" + TYPE))
                .add(
                        "version-history",
                        urls.route("/" + namespace + base + "/" + post.id().value() + "/revisions"),
                        Map.of("count", LongNode.valueOf(count)));
        links = GlobalStylesRecords.withThemeFiles(
                links,
                data.themeFileLinks(GlobalStylesRecords.withStyles(user.styles()), permalinks.siteUrl()),
                fileTypes());
        if (permissions.canType(request.identity(), "publish_posts", TYPE)) {
            links = links.add("https://api.w.org/action-publish", self);
        }
        if (capabilities.can(request.identity(), "edit_css", Optional.empty())) {
            links = links.add("https://api.w.org/action-edit-css", self);
        }
        return links;
    }

    /** The caller's file types, WordPress's list for them; none without the media module. */
    private List<Map.Entry<String, String>> fileTypes() {
        return media.isResolvable() ? media.get().allowedTypes() : List.of();
    }

    /**
     * The global styles post of this site whose id is the request's {@code id} as PHP reads it as a number, read
     * without any capability check; none for an id that is not positive or names a post of another type.
     */
    private Optional<PostSnapshot> post(RestRequest request) {
        long id = request.param("id").map(PhpValues::toLong).orElse(0L);
        if (id <= 0) {
            return Optional.empty();
        }
        return rows.findPost(site.siteId(), PostId.of(id))
                .map(PostEntity::toSnapshot)
                .filter(post -> post.type().equals(TYPE));
    }
}
