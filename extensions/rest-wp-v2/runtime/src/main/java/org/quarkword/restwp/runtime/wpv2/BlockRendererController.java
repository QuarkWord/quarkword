package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.posts.PostPermissions;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Paging;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestRouteProvider;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.ArgChecks;
import org.quarkword.restwp.runtime.PhpValues;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.restwp.runtime.SchemaSanitizer;
import org.quarkword.restwp.runtime.SchemaValidator;

/**
 * WordPress's block renderer route {@code /wp/v2/block-renderer/<namespace>/<name>} over the registered block renderer
 * beans, for GET and POST alike. WordPress's checks, in its order:
 *
 * <ol>
 *   <li>the arguments, defaults included, so a request without {@code context=edit} fails for every caller (the only
 *       context is {@code edit}, the default {@code view}). A registered type's {@code attributes} must be an object of
 *       its attributes, unknown ones refused, the errors named from an empty path; an unregistered type's may be
 *       anything and becomes {@code true};
 *   <li>the permission: with a {@code post_id} above 0, {@code edit_post} on that post of this site (a missing post is
 *       refused as one the caller may not edit); otherwise {@code edit_posts};
 *   <li>the lookup, case-sensitive: a type that is not registered, or has no renderer, is 404 {@code block_invalid}
 *       (with {@code Allow}, since the permission passed).
 * </ol>
 *
 * The answer is {@code {"rendered": <html>}}: the block (the name and the sanitized attributes, no inner content)
 * rendered through the blocks module's {@link BlockRendering} for the post above 0, as WordPress's
 * {@code render_block} renders it with that post set up, as the answer of a REST request (a renderer that reads the
 * render context sees {@code servingRest()}). With a render pipeline (the blocks-render module) that is
 * WordPress's attribute preparation, render filters and block supports; without one the renderer gets the attributes
 * with the declared defaults of those missing. A renderer answering null renders as {@code ""}. The post is set up
 * only once the caller may edit it, which covers reading it. Content nested deeper than the block parser reads (a
 * renderer that renders such content through the pipeline) answers 500 {@code internal_server_error}, as an
 * unexpected failure (README D12). The answer is not reduced by context.
 */
@ApplicationScoped
public class BlockRendererController implements RestRouteProvider {

    static final String ROUTE = "/block-renderer/(?P<name>[a-z0-9-]+/[a-z0-9-]+)";

    static final ObjectNode SCHEMA = TypesController.parse("""
            {
              "$schema": "http://json-schema.org/schema#",
              "title": "rendered-block",
              "type": "object",
              "properties": {
                "rendered": {
                  "description": "The rendered block.",
                  "type": "string",
                  "required": true,
                  "context": ["edit"]
                }
              }
            }
            """);

    private static final String OF_THIS_POST = "Sorry, you are not allowed to read blocks of this post.";

    private static final String AS_THIS_USER = "Sorry, you are not allowed to read blocks as this user.";

    private static final Logger LOG = Logger.getLogger(BlockRendererController.class);

    @Inject
    BlockTypeRegistry registry;

    @Inject
    PostPermissions permissions;

    @Inject
    BlockRendering rendering;

    /** Right after the search routes and before the block types, where WordPress registers it. */
    @Override
    public int order() {
        return 560;
    }

    @Override
    public void register(RouteRegistry routes) {
        routes.route("wp/v2", ROUTE)
                .arg(TypesController.urlArg("name", "Unique registered name for the block."))
                .schema(() -> SCHEMA)
                .endpoint(Endpoint.of("GET", "POST")
                        .arg(Paging.contextArg(SCHEMA))
                        .arg(attributesArg())
                        .arg(postIdArg())
                        .permission(this::mayRender)
                        .handler(this::render)
                        .build())
                .register();
    }

    private Arg attributesArg() {
        ObjectNode schema = RestJson.NODES.objectNode();
        schema.put("description", "Attributes for the block.");
        schema.put("type", "object");
        // WordPress's empty array, printed []
        schema.putArray("default");
        return new Arg(
                "attributes",
                schema,
                false,
                Optional.of(RestJson.NODES.arrayNode()),
                Arg.Phase.VALIDATE,
                Optional.of(this::sanitizeAttributes),
                Optional.of(this::validAttributes));
    }

    private static Arg postIdArg() {
        ObjectNode schema = RestJson.NODES.objectNode();
        schema.put("description", "ID of the post context.");
        schema.put("type", "integer");
        return new Arg("post_id", schema, false, Optional.empty(), Arg.Phase.SANITIZE, Optional.empty());
    }

    /** The type the request being checked names, as WordPress reads the name (a query value before the URL's). */
    private Optional<BlockType> typeWhileChecking() {
        return ArgChecks.checking().flatMap(request -> registry.find(name(request)));
    }

    private static String name(RestRequest request) {
        return TypesController.text(request.param("name"));
    }

    /** The object a registered type's attributes must be: its attributes, and no others. */
    private ObjectNode attributesSchema(BlockType type) {
        ObjectNode schema = RestJson.NODES.objectNode();
        schema.put("type", "object");
        schema.set("properties", registry.attributes(type));
        schema.put("additionalProperties", false);
        return schema;
    }

    private boolean validAttributes(JsonNode value) {
        Optional<BlockType> type = typeWhileChecking();
        if (type.isEmpty()) {
            // anything goes for a type that is not registered: the lookup answers for it
            return true;
        }
        Optional<RestError> invalid = SchemaValidator.validate(value, attributesSchema(type.get()), "");
        if (invalid.isPresent()) {
            throw new RestException(invalid.get());
        }
        return true;
    }

    private JsonNode sanitizeAttributes(JsonNode value) {
        Optional<BlockType> type = typeWhileChecking();
        if (type.isEmpty()) {
            return BooleanNode.TRUE;
        }
        return SchemaSanitizer.sanitize(value, attributesSchema(type.get()), "");
    }

    /** The {@code post_id} as PHP's integer cast reads it; 0 when absent. */
    private static long postId(RestRequest request) {
        return request.param("post_id").map(PhpValues::toLong).orElse(0L);
    }

    private PermissionResult mayRender(RestRequest request) {
        long post = postId(request);
        if (post > 0) {
            return permissions.can(request.identity(), "edit_post", PostId.of(post))
                    ? PermissionResult.allowed()
                    : PermissionResult.denied(RestError.of("block_cannot_read", OF_THIS_POST, request.authCode()));
        }
        return permissions.canType(request.identity(), "edit_posts", "post")
                ? PermissionResult.allowed()
                : PermissionResult.denied(RestError.of("block_cannot_read", AS_THIS_USER, request.authCode()));
    }

    private RestResponse render(RestRequest request) {
        String name = name(request);
        Optional<BlockType> type = registry.find(name);
        Optional<BlockRenderer> renderer = type.flatMap(found -> registry.renderer(found.name()));
        if (renderer.isEmpty()) {
            throw new RestException(RestError.of("block_invalid", "Invalid block.", 404));
        }
        long post = postId(request);
        ObjectNode attributes = request.param("attributes")
                .filter(JsonNode::isObject)
                .map(value -> ((ObjectNode) value).deepCopy())
                .orElseGet(RestJson.NODES::objectNode);
        String html;
        try {
            html = rendering.renderServingRest(
                    Block.of(name, attributes.deepCopy()),
                    post > 0 ? OptionalLong.of(post) : OptionalLong.empty(),
                    query(request.queryParams()));
        } catch (BlockParseException tooDeep) {
            LOG.debugf("block %s not rendered: %s", name, tooDeep.getMessage());
            throw new RestException(
                    RestError.of("internal_server_error", "There has been a critical error on this website.", 500));
        }
        ObjectNode body = RestJson.NODES.objectNode();
        body.put("rendered", html == null ? "" : html);
        return RestResponse.ok(body);
    }

    /**
     * The request's query string as PHP's {@code $_GET} holds it, which WordPress's blocks read during a REST render:
     * each value a text slashed as {@code wp_magic_quotes} slashes it ({@code a'b} is {@code a\'b}), or for
     * {@code a[]=1} and {@code a[k]=1} a map of the same kind (a list keyed by position).
     */
    static Map<String, Object> query(ObjectNode parsed) {
        Map<String, Object> out = new LinkedHashMap<>();
        parsed.fields().forEachRemaining(entry -> out.put(entry.getKey(), getValue(entry.getValue())));
        return out;
    }

    private static Object getValue(JsonNode value) {
        if (value.isObject()) {
            return query((ObjectNode) value);
        }
        if (value.isArray()) {
            Map<String, Object> list = new LinkedHashMap<>();
            for (int i = 0; i < value.size(); i++) {
                list.put(Integer.toString(i), getValue(value.get(i)));
            }
            return list;
        }
        return value.isNull() ? "" : org.quarkword.core.runtime.PhpValues.addslashes(value.asText());
    }
}
