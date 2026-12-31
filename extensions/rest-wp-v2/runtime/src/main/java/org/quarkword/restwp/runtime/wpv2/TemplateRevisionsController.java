package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.RevisionId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.BlockTemplatesView.TemplateRevision;
import org.quarkword.core.theme.BlockTemplatesView.TemplateView;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Fields;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.Paging;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestUrls;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.PhpValues;
import org.quarkword.revisions.RevisionSnapshot;
import org.quarkword.revisions.runtime.RevisionEntity;
import org.quarkword.revisions.runtime.RevisionRepository;

/**
 * WordPress's revisions routes of templates and template parts, read-only, first below each template base:
 * {@code /<base>/<parent>/revisions} (the list) and {@code .../revisions/<id>} (one revision, and its DELETE). The
 * parent is a template id, read as the template routes read one; it is looked up on the request's site before any
 * capability, also for anonymous callers: a template the site does not have is {@code rest_post_invalid_parent}, a
 * template from a theme file alone (no stored row) is {@code rest_invalid_template}. Reading then needs
 * {@code edit_post} on the stored row. The list is the posts' revisions list of the row (autosaves included, with its
 * arguments, paging and totals); a revision is the stored template as {@link BlockTemplatesView#fromRevision} shows
 * it (the template's id, the revision's id as {@code wp_id}, status {@code inherit}), then {@code parent}, with the
 * links {@code self} (below the template's id) and {@code parent} only. A DELETE checks its arguments, the parent,
 * {@code delete_post} on the row, the revision and {@code edit_post}, then answers 501 {@code rest_not_implemented}:
 * nothing is removed, and no read writes. A bean only while the revisions module is present: the build removes it
 * otherwise, and the templates controller reaches it as a {@link TemplateSubRoutes}.
 */
@ApplicationScoped
class TemplateRevisionsController implements TemplateSubRoutes {

    /** WordPress's template id as a revision route's parent. */
    static final String PARENT = TemplatesController.ID.replace("(?P<id>", "(?P<parent>");

    /** The refusal of a read of revisions (and of one autosave) to a caller who may not edit the template. */
    static final String VIEW_REVISIONS = "Sorry, you are not allowed to view revisions of this post.";

    /** The refusal of a read of the autosaves list to a caller who may not edit the template. */
    static final String VIEW_AUTOSAVES = "Sorry, you are not allowed to view autosaves of this post.";

    @Inject
    BlockTemplatesView view;

    @Inject
    TemplatesController templates;

    @Inject
    RevisionRoutes revisionRoutes;

    @Inject
    RevisionRepository revisionRows;

    @Inject
    PostRepository rows;

    @Inject
    PostPermissions permissions;

    @Inject
    SiteContext site;

    @Inject
    RestUrls urls;

    /** A template revision's stored template: the template as the routes find it, and its row. */
    record Parent(TemplateView template, PostSnapshot post) {}

    @Override
    public int order() {
        return 0;
    }

    @Override
    public void register(RouteRegistry routes, String base, String postType) {
        String namespace = TypeExtras.of(postType).restNamespace();
        ObjectNode schema = TemplateSchema.revisionOf(postType);
        String collection = "/" + base + "/" + PARENT + "/revisions";
        routes.route(namespace, collection)
                .arg(TemplateSchema.idArg("parent", TemplatesController::sanitizeId))
                .schema(() -> schema)
                .describedOnly("slug")
                .endpoint(Endpoint.of("GET")
                        .args(RevisionRoutes.listArgs(schema))
                        .permission(request -> mayRead(request, "parent", postType, VIEW_REVISIONS))
                        .handler(request -> list(request, namespace, base, postType, schema))
                        .build())
                .register();
        routes.route(namespace, collection + "/(?P<id>[\\d]+)")
                .arg(TemplateSchema.idArg("parent", TemplatesController::sanitizeId))
                .arg(RevisionRoutes.integerArg("id", "Unique identifier for the revision."))
                .schema(() -> schema)
                .describedOnly("slug")
                .endpoint(Endpoint.of("GET")
                        .arg(Paging.contextArg(schema))
                        .permission(request -> mayRead(request, "parent", postType, VIEW_REVISIONS))
                        .handler(request -> item(request, namespace, base, postType, schema))
                        .build())
                .endpoint(Endpoint.of("DELETE")
                        .arg(RevisionRoutes.forceArg())
                        .permission(request -> mayDelete(request, postType))
                        .handler(request -> {
                            throw new RestException(readOnly());
                        })
                        .build())
                .register();
    }

    // ---- permissions

    /**
     * The read check of the revisions and autosaves routes: the parent named by the route's {@code name} exists as a
     * stored template of the type, and the caller may edit it ({@code rest_cannot_read} with {@code message}).
     */
    PermissionResult mayRead(RestRequest request, String name, String postType, String message) {
        Parent parent;
        try {
            parent = parent(request, name, postType);
        } catch (RestException missing) {
            return PermissionResult.denied(missing.error());
        }
        if (!permissions.can(request.identity(), "edit_post", parent.post())) {
            return PermissionResult.denied(RestError.of("rest_cannot_read", message, request.authCode()));
        }
        return PermissionResult.allowed();
    }

    /**
     * WordPress's delete checks in order: the parent, {@code delete_post} on it, the revision, then {@code edit_post}
     * on the parent. Its last check, {@code delete_post} on the revision, maps to the template's own capability,
     * which the caller holds by then.
     */
    private PermissionResult mayDelete(RestRequest request, String postType) {
        Parent parent;
        try {
            parent = parent(request, "parent", postType);
        } catch (RestException missing) {
            return PermissionResult.denied(missing.error());
        }
        if (!permissions.can(request.identity(), "delete_post", parent.post())) {
            return PermissionResult.denied(RestError.of(
                    "rest_cannot_delete",
                    "Sorry, you are not allowed to delete revisions of this post.",
                    request.authCode()));
        }
        if (revision(request).isEmpty()) {
            return PermissionResult.denied(RevisionRoutes.invalidId());
        }
        if (!permissions.can(request.identity(), "edit_post", parent.post())) {
            return PermissionResult.denied(RestError.of("rest_cannot_read", VIEW_REVISIONS, request.authCode()));
        }
        return PermissionResult.allowed();
    }

    // ---- handlers

    private RestResponse list(RestRequest request, String namespace, String base, String postType, ObjectNode schema) {
        Parent[] parent = new Parent[1];
        return revisionRoutes.listOf(
                () -> {
                    parent[0] = parent(request, "parent", postType);
                    return parent[0].post();
                },
                schema,
                request,
                // WordPress names the list in its paging links by the parent read as an integer
                Optional.of(urls.route("/" + namespace + "/" + base + "/"
                        + request.param("parent").map(PhpValues::toLong).orElse(0L) + "/revisions")),
                (revision, selection) ->
                        prepare(parent[0], revision, request, selection, namespace, base, postType, "revisions"));
    }

    private RestResponse item(RestRequest request, String namespace, String base, String postType, ObjectNode schema) {
        Parent parent = parent(request, "parent", postType);
        RevisionSnapshot revision = revision(request).orElseThrow(() -> new RestException(RevisionRoutes.invalidId()));
        if (!revision.post().equals(parent.post().id())) {
            throw new RestException(RestError.of(
                    "rest_revision_parent_id_mismatch",
                    "The revision does not belong to the specified parent with id of \""
                            + parent.post().id().value() + "\"",
                    404));
        }
        Fields.Selection fields = Fields.forResponse(request, schema);
        return prepare(parent, revision, request, fields, namespace, base, postType, "revisions");
    }

    /**
     * The revision as the routes print it: the stored template with the revision's texts, author, time and id, then
     * {@code parent}; links {@code self} (below the template's id, in {@code kind}: {@code revisions} or
     * {@code autosaves}) and {@code parent}.
     */
    RestResponse prepare(
            Parent parent,
            RevisionSnapshot revision,
            RestRequest request,
            Fields.Selection fields,
            String namespace,
            String base,
            String postType,
            String kind) {
        TemplateView template = view.fromRevision(
                        parent.post().id(),
                        postType,
                        new TemplateRevision(
                                revision.id().value(),
                                revision.author(),
                                revision.title(),
                                revision.excerpt(),
                                revision.content(),
                                revision.createdAt()))
                .orElseThrow(() -> new RestException(invalidParent()));
        JsonNode body = templates.fields(template, request, fields, postType);
        if (body instanceof ObjectNode object && fields.includes("parent")) {
            object.put("parent", revision.post().value());
        }
        RestResponse response = RestResponse.ok(body);
        if (fields.includes("_links") || fields.includes("_embedded")) {
            String item = urls.route("/" + namespace + "/" + base + "/" + template.id());
            response = response.withLinks(Links.none()
                    .add("self", item + "/" + kind + "/" + revision.id().value())
                    .add("parent", item));
        }
        return response;
    }

    // ---- lookups

    /**
     * The stored template the route's {@code name} names, looked up as the template routes look up an id (on this
     * site, of the route's type): {@code rest_post_invalid_parent} when there is none, {@code rest_invalid_template}
     * when the template comes from a theme file alone.
     */
    Parent parent(RestRequest request, String name, String postType) {
        String id = request.param(name).map(PhpValues::toPhpString).orElse("");
        TemplateView template =
                view.template(id, postType, false).orElseThrow(() -> new RestException(invalidParent()));
        PostId stored = template.wpId()
                .orElseThrow(() -> new RestException(RestError.of(
                        "rest_invalid_template", "Templates based on theme files can't have revisions.", 400)));
        PostSnapshot post = rows.findPost(site.siteId(), stored)
                .map(PostEntity::toSnapshot)
                .filter(found -> found.type().equals(postType))
                .orElseThrow(() -> new RestException(invalidParent()));
        return new Parent(template, post);
    }

    /** The revision of this site with the route's {@code id}, autosaves included, whatever its post. */
    private Optional<RevisionSnapshot> revision(RestRequest request) {
        long id = request.param("id").map(PhpValues::toLong).orElse(0L);
        if (id <= 0) {
            return Optional.empty();
        }
        return revisionRows.findRevision(site.siteId(), RevisionId.of(id)).map(RevisionEntity::toSnapshot);
    }

    // ---- errors

    static RestError invalidParent() {
        return RestError.of("rest_post_invalid_parent", "Invalid template parent ID.", 404);
    }

    /** The refusal of the revisions' DELETE and the autosaves' POST: both are served read-only. */
    static RestError readOnly() {
        return RestError.of("rest_not_implemented", "Template revisions and autosaves are read-only.", 501);
    }
}
