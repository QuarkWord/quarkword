package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.PatternResolver;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TitleFilter;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.BlockTemplatesView.TemplateQuery;
import org.quarkword.core.theme.BlockTemplatesView.TemplateView;
import org.quarkword.core.theme.Themes;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostTypes;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Fields;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.Paging;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.PhpObjectNode;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestUrls;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.CollectionItems;
import org.quarkword.restwp.runtime.PhpValues;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.security.Capabilities;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;

/**
 * WordPress's template and template part routes, read-only, each base at its post type's turn in the posts
 * controller's pass, after the routes {@link TemplateSubRoutes} beans register below it (the revisions, then the
 * autosaves): {@code /<base>} (the list, and POST), {@code /<base>/lookup} and {@code /<base>/<id>} (the item, with
 * POST, PUT, PATCH and DELETE), where the base is {@code templates} or {@code template-parts}. The templates come from
 * {@link BlockTemplatesView}, the current site's rows and active theme.
 *
 * <p>Reads need {@code edit_posts}, or the {@code edit_posts} capability of some post type shown in REST
 * ({@code rest_cannot_manage_templates} otherwise), checked after the arguments. The list holds the view's templates
 * of the base's type with its filters ({@code wp_id}, {@code area}, {@code post_type}); an item is the template of its
 * id, read as WordPress reads it (a {@code +} as a space, a single last slash doubled), from the files alone with
 * {@code source=theme} or {@code source=plugin}, else {@code rest_template_not_found}; the lookup is the template a
 * slug resolves to, serialised by the asking base, or {@code {}}. Writes check their arguments, then the caller's
 * {@code edit_theme_options}, then answer 501 {@code rest_not_implemented}: nothing is written, and no read writes
 * either.
 */
@ApplicationScoped
class TemplatesController implements TypeRoutes {

    /** The post type of block templates. */
    static final String TEMPLATE = BlockTemplatesView.TEMPLATE;

    /** The post type of template parts. */
    static final String PART = BlockTemplatesView.PART;

    /** WordPress's template id: a theme name of one or two segments, then the rest of the id. */
    static final String ID = "(?P<id>([^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)[\\/\\w%-]+)";

    @Inject
    BlockTemplatesView view;

    @Inject
    PostTypes types;

    @Inject
    PostPermissions permissions;

    @Inject
    Capabilities capabilities;

    @Inject
    TemplatePermissions templatePermissions;

    @Inject
    Themes themes;

    @Inject
    UserProfiles profiles;

    @Inject
    SiteContext site;

    @Inject
    RestUrls urls;

    @Inject
    PatternResolver patterns;

    /** The routes registered below each base first; beans only while the modules serving them are present. */
    @Inject
    Instance<TemplateSubRoutes> subRoutes;

    /** The revision count of a stored template's links; a bean only while the revisions module is present. */
    @Inject
    Instance<RevisionHistory> history;

    @Inject
    @All
    List<InstanceHandle<TitleFilter>> titleHandles;

    private List<TitleFilter> titleFilters;

    @PostConstruct
    void orderFilters() {
        titleFilters = Filters.ordered(titleHandles);
    }

    @Override
    public Set<String> postTypes() {
        return Set.of(TEMPLATE, PART);
    }

    @Override
    public void register(RouteRegistry routes, String postType) {
        PostTypeDefinition type = types.find(postType).orElseThrow();
        String namespace = TypeExtras.of(postType).restNamespace();
        String base = PostRoutes.base(type);
        List<TemplateSubRoutes> below = new ArrayList<>();
        subRoutes.forEach(below::add);
        below.sort(Comparator.comparingInt(TemplateSubRoutes::order));
        for (TemplateSubRoutes sub : below) {
            sub.register(routes, base, postType);
        }
        Arg id = TemplateSchema.idArg(TemplatesController::sanitizeId);
        routes.route(namespace, "/" + base)
                .schema(() -> TemplateSchema.of(postType))
                .endpoint(Endpoint.of("GET")
                        .args(TemplateSchema.listArgs(TemplateSchema.of(postType)))
                        .permission(this::mayRead)
                        .handler(request -> list(request, namespace, base, postType))
                        .build())
                .endpoint(Endpoint.of("POST")
                        .args(TemplateSchema.writeArgs(TemplateSchema.of(postType), true))
                        .permission(this::mayWrite)
                        .handler(request -> {
                            throw new RestException(TemplateRecords.readOnly());
                        })
                        .build())
                .register();
        routes.route(namespace, "/" + base + "/lookup")
                .endpoint(Endpoint.of("GET")
                        .args(TemplateSchema.lookupArgs())
                        .permission(this::mayRead)
                        .handler(request -> lookup(request, namespace, base, postType))
                        .build())
                .register();
        List<Arg> update = new ArrayList<>();
        update.add(id);
        update.addAll(TemplateSchema.writeArgs(TemplateSchema.of(postType), false));
        routes.route(namespace, "/" + base + "/" + ID)
                .schema(() -> TemplateSchema.of(postType))
                .endpoint(Endpoint.of("GET")
                        .arg(id)
                        .arg(Paging.contextArg(TemplateSchema.of(postType)))
                        .permission(this::mayRead)
                        .handler(request -> item(request, namespace, base, postType))
                        .build())
                .endpoint(Endpoint.of("POST", "PUT", "PATCH")
                        .args(update)
                        .permission(this::mayWrite)
                        .handler(request -> {
                            throw new RestException(TemplateRecords.readOnly());
                        })
                        .build())
                .endpoint(Endpoint.of("DELETE")
                        .args(TemplateSchema.deleteArgs(id))
                        .permission(this::mayWrite)
                        .handler(request -> {
                            throw new RestException(TemplateRecords.readOnly());
                        })
                        .build())
                .register();
    }

    /** A route's template id as WordPress's id sanitiser reads it; any other value as it is. */
    static JsonNode sanitizeId(JsonNode value) {
        return value.isTextual() ? TextNode.valueOf(TemplateRecords.sanitizeId(value.textValue())) : value;
    }

    // ---- permissions

    private PermissionResult mayRead(RestRequest request) {
        return templatePermissions.mayRead(
                request,
                "rest_cannot_manage_templates",
                "Sorry, you are not allowed to access the templates on this site.");
    }

    /** Writes need the caller's {@code edit_theme_options}, the capability every template capability maps to. */
    PermissionResult mayWrite(RestRequest request) {
        if (capabilities.can(request.identity(), "edit_theme_options", Optional.empty())) {
            return PermissionResult.allowed();
        }
        return PermissionResult.denied(TemplateRecords.cannotManage(request.authCode()));
    }

    // ---- handlers

    private RestResponse list(RestRequest request, String namespace, String base, String postType) {
        Optional<Long> asked = request.param("wp_id").map(PhpValues::toLong);
        Optional<PostId> wpId = asked.filter(value -> value > 0).map(PostId::of);
        // a wp_id of zero or less still limits the list to stored templates, as WordPress's query does
        TemplateQuery query = new TemplateQuery(
                wpId,
                request.param("area").map(PhpValues::toPhpString),
                request.param("post_type").map(PhpValues::toPhpString),
                asked.isPresent() && wpId.isEmpty());
        Fields.Selection fields = Fields.forResponse(request, TemplateSchema.of(postType));
        ArrayNode items = RestJson.NODES.arrayNode();
        for (TemplateView template : view.templates(postType, query)) {
            items.add(CollectionItems.inline(prepare(template, request, fields, namespace, base, postType), request));
        }
        return RestResponse.ok(items);
    }

    private RestResponse item(RestRequest request, String namespace, String base, String postType) {
        String id = request.param("id").map(PhpValues::toPhpString).orElse("");
        boolean fileOnly = request.param("source")
                .filter(JsonNode::isTextual)
                .map(JsonNode::textValue)
                .filter(source -> source.equals("theme") || source.equals("plugin"))
                .isPresent();
        TemplateView template =
                view.template(id, postType, fileOnly).orElseThrow(() -> new RestException(TemplateRecords.notFound()));
        Fields.Selection fields = Fields.forResponse(request, TemplateSchema.of(postType));
        return prepare(template, request, fields, namespace, base, postType);
    }

    private RestResponse lookup(RestRequest request, String namespace, String base, String postType) {
        String slug = request.param("slug").map(PhpValues::toPhpString).orElse("");
        boolean isCustom = request.param("is_custom").map(PhpValues::toBoolean).orElse(false);
        Optional<String> prefix = request.param("template_prefix").map(PhpValues::toPhpString);
        Optional<TemplateView> found = view.lookup(slug, isCustom, prefix);
        if (found.isEmpty()) {
            // WordPress answers an empty PHP object, which no field selection turns into a list
            return RestResponse.ok(new PhpObjectNode());
        }
        Fields.Selection fields = Fields.forResponse(request, TemplateSchema.of(postType));
        return prepare(found.get(), request, fields, namespace, base, postType);
    }

    /** The template's answer on the routes of {@code postType}: its fields, then its links. */
    private RestResponse prepare(
            TemplateView template,
            RestRequest request,
            Fields.Selection fields,
            String namespace,
            String base,
            String postType) {
        RestResponse response = RestResponse.ok(fields(template, request, fields, postType));
        if (fields.includes("_links") || fields.includes("_embedded")) {
            response = response.withLinks(links(template, request, namespace, base, postType));
        }
        return response;
    }

    /**
     * The template's fields as the routes of {@code postType} print them, selected by {@code fields} and filtered by
     * the request's context, without links: the object the template routes and the template revisions routes share.
     */
    JsonNode fields(TemplateView template, RestRequest request, Fields.Selection fields, String postType) {
        TemplateRecords.Texts texts = new TemplateRecords.Texts(
                fields.includes("content.raw") || fields.includes("content.block_version")
                        ? content(template)
                        : template.content(),
                fields.includes("title.rendered") ? renderedTitle(template) : "",
                fields.includes("author_text") ? authorText(template) : TextNode.valueOf(""));
        return TemplateRecords.prepare(template, postType, fields, request.context(), texts);
    }

    /**
     * The template's links in WordPress's order: itself (its id as it is), the collection, the post type, then, when
     * the routes' own lookup of its id finds a stored template, its revision history (the count of its revisions) and
     * its newest revision; then publishing for a caller with the type's {@code publish_posts} and unfiltered HTML for
     * one with {@code unfiltered_html}, both pointing at the template.
     */
    private Links links(TemplateView template, RestRequest request, String namespace, String base, String postType) {
        String self = urls.route("/" + namespace + "/" + base + "/" + template.id());
        Links links = Links.none()
                .add("self", self)
                .add("collection", urls.route("/" + namespace + "/" + base))
                .add("about", urls.route("/" + namespace + "/types/" + postType));
        Optional<PostId> stored = view.template(template.id(), postType, false).flatMap(TemplateView::wpId);
        if (stored.isPresent()) {
            RevisionHistory.Count count =
                    history.isResolvable() ? history.get().of(stored.get()) : new RevisionHistory.Count(0, 0);
            links = links.add("version-history", self + "/revisions", Map.of("count", LongNode.valueOf(count.count())));
            if (count.count() > 0 && count.latest() > 0) {
                links = links.add(
                        "predecessor-version",
                        self + "/revisions/" + count.latest(),
                        Map.of("id", LongNode.valueOf(count.latest())));
            }
        }
        if (permissions.canType(request.identity(), "publish_posts", postType)) {
            links = links.add("https://api.w.org/action-publish", self);
        }
        if (capabilities.can(request.identity(), "unfiltered_html", Optional.empty())) {
            links = links.add("https://api.w.org/action-unfiltered-html", self);
        }
        return links;
    }

    /**
     * The content as WordPress's routes print it: parsed, its pattern blocks replaced by the registered patterns'
     * blocks, and written again in the canonical block form (so a content without patterns is normalised too).
     */
    private String content(TemplateView template) {
        return patterns.content(BlockPattern.builder(template.id(), template.title(), template.content())
                .build());
    }

    /** The title as WordPress's {@code the_title} filters print it. */
    private String renderedTitle(TemplateView template) {
        SearchController.Rendering rendering = new SearchController.Rendering(site.siteId(), Optional.empty());
        return Filters.apply(titleFilters, template.title(), (filter, value) -> filter.apply(value, rendering));
    }

    /**
     * The text WordPress shows for who made the template, by where it originally comes from: the theme's name (the
     * template's theme as it is when no installed theme of that name has one), the theme for a plugin's (no plugin
     * registers templates), the site's title, or the author's display name ({@code Unknown author} without one).
     */
    private JsonNode authorText(TemplateView template) {
        return switch (TemplateRecords.originalSource(template)) {
            case "theme" ->
                TextNode.valueOf(themes.find(template.theme())
                        .map(theme -> theme.header("Name"))
                        .filter(name -> !name.isEmpty())
                        .orElse(template.theme()));
            case "plugin" -> TextNode.valueOf(template.theme());
            case "site" ->
                site.options()
                        .get("blogname")
                        .<JsonNode>map(name -> name.isValueNode() && !name.isNull()
                                ? TextNode.valueOf(PhpValues.toPhpString(name))
                                : name)
                        .orElse(BooleanNode.FALSE);
            default ->
                TextNode.valueOf(template.author()
                        .flatMap(profiles::find)
                        .map(UserProfile::displayName)
                        .orElse("Unknown author"));
        };
    }
}
