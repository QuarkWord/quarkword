package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.UserId;
import org.quarkword.posts.NavigationFallbacks;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Fields;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestRouteProvider;
import org.quarkword.restwp.RestUrls;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.ContextFilter;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.security.Capabilities;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * WordPress's navigation fallback route, {@code GET /wp-block-editor/v1/navigation-fallback}, which the block editor
 * asks when a navigation block without a menu is inserted: the newest published menu of the site, created when there
 * is none ({@link NavigationFallbacks#ensure}, authored by the caller), answered as {@code {"id": <menu id>}} with an
 * embeddable {@code self} link to the menu's posts route, so {@code _embed} gives the menu itself.
 *
 * <p>The caller needs the menus' {@code create_posts}, {@code edit_theme_options} and {@code edit_posts}, else 401 or
 * 403 {@code rest_cannot_create}. The endpoint declares no argument, as WordPress's: any {@code context} is accepted
 * and filters the answer by the schema.
 */
@ApplicationScoped
public class NavigationFallbackController implements RestRouteProvider {

    static final String NAMESPACE = "wp-block-editor/v1";

    static final String ROUTE = "/navigation-fallback";

    static final ObjectNode SCHEMA = TypesController.parse("""
            {
              "$schema": "http://json-schema.org/draft-04/schema#",
              "title": "navigation-fallback",
              "type": "object",
              "properties": {
                "id": {
                  "description": "The unique identifier for the Navigation Menu.",
                  "type": "integer",
                  "context": ["view", "edit", "embed"],
                  "readonly": true
                }
              }
            }
            """);

    private static final String CANNOT_CREATE = "Sorry, you are not allowed to create Navigation Menus as this user.";

    @Inject
    NavigationFallbacks fallbacks;

    @Inject
    PostPermissions permissions;

    @Inject
    Capabilities capabilities;

    @Inject
    PostTypes types;

    @Inject
    RestUrls urls;

    /** After the block patterns and before QuarkWord's own routes, as WordPress registers it late among its routes. */
    @Override
    public int order() {
        return 800;
    }

    @Override
    public void register(RouteRegistry routes) {
        routes.route(NAMESPACE, ROUTE)
                .schema(() -> SCHEMA)
                .endpoint(Endpoint.of("GET")
                        .permission(this::mayFallBack)
                        .handler(this::fallback)
                        .build())
                .register();
    }

    /** Creating and reading menus: the type's {@code create_posts}, {@code edit_theme_options} and {@code edit_posts}. */
    private PermissionResult mayFallBack(RestRequest request) {
        boolean may = permissions.canCreate(request.identity(), NavigationFallbacks.TYPE)
                && capabilities.can(request.identity(), "edit_theme_options", Optional.empty())
                && capabilities.can(request.identity(), "edit_posts", Optional.empty());
        return may
                ? PermissionResult.allowed()
                : PermissionResult.denied(RestError.of("rest_cannot_create", CANNOT_CREATE, request.authCode()));
    }

    private RestResponse fallback(RestRequest request) {
        Optional<UserId> caller = QuarkWordPrincipal.of(request.identity()).map(QuarkWordPrincipal::user);
        PostSnapshot menu = fallbacks.ensure(caller);
        Fields.Selection fields = Fields.forResponse(request, SCHEMA);
        ObjectNode data = RestJson.NODES.objectNode();
        if (fields.includes("id")) {
            data.put("id", menu.id().value());
        }
        JsonNode answer = ContextFilter.apply(data, SCHEMA, request.context());
        boolean linked = fields.includes("_links") || fields.includes("_embedded");
        if (answer.isEmpty() && !linked) {
            // WordPress's empty answer is an empty PHP array, printed []
            answer = RestJson.NODES.arrayNode();
        }
        RestResponse response = RestResponse.ok(answer);
        if (linked) {
            String base = types.find(NavigationFallbacks.TYPE)
                    .flatMap(type -> type.restBase())
                    .orElse("navigation");
            response = response.withLinks(Links.none()
                    .add(
                            "self",
                            urls.route("/wp/v2/" + base + "/" + menu.id().value()),
                            Map.of("embeddable", BooleanNode.TRUE)));
        }
        return response;
    }
}
