package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Fields;
import org.quarkword.restwp.Paging;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.CollectionItems;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.revisions.RevisionSnapshot;
import org.quarkword.revisions.Revisions;

/**
 * WordPress's autosaves routes of templates and template parts, read-only, below each template base after its
 * revisions routes: {@code /<base>/<id>/autosaves} (every user's autosaves of the stored template, newest first and
 * unpaged; and its POST) and {@code /<base>/<parent>/autosaves/<id>} (the template's latest autosave of any user,
 * whatever the id, else {@code rest_post_no_autosave}). Reads look the template up as the revisions routes do (before
 * any capability), then need {@code edit_post} on its row; each autosave is shown as a revision is, its {@code self}
 * link below {@code autosaves}. A POST checks the template write arguments, then the caller's
 * {@code edit_theme_options} (the templates' write check, before any lookup, as WordPress checks it), then answers
 * 501 {@code rest_not_implemented}: nothing is saved. A bean only while the revisions module is present: the build
 * removes it otherwise, and the templates controller reaches it as a {@link TemplateSubRoutes}.
 */
@ApplicationScoped
class TemplateAutosavesController implements TemplateSubRoutes {

    @Inject
    TemplateRevisionsController revisionRoutes;

    @Inject
    TemplatesController templates;

    @Inject
    Revisions revisions;

    @Override
    public int order() {
        return 1;
    }

    @Override
    public void register(RouteRegistry routes, String base, String postType) {
        String namespace = TypeExtras.of(postType).restNamespace();
        ObjectNode schema = TemplateSchema.revisionOf(postType);
        routes.route(namespace, "/" + base + "/" + TemplatesController.ID + "/autosaves")
                .arg(TemplateSchema.idArg(TemplatesController::sanitizeId))
                .schema(() -> schema)
                .endpoint(Endpoint.of("GET")
                        .arg(Paging.contextArg(schema))
                        .permission(request -> revisionRoutes.mayRead(
                                request, "id", postType, TemplateRevisionsController.VIEW_AUTOSAVES))
                        .handler(request -> list(request, namespace, base, postType, schema))
                        .build())
                .endpoint(Endpoint.of("POST")
                        .args(TemplateSchema.writeArgs(TemplateSchema.of(postType), false))
                        .permission(templates::mayWrite)
                        .handler(request -> {
                            throw new RestException(TemplateRevisionsController.readOnly());
                        })
                        .build())
                .register();
        routes.route(namespace, "/" + base + "/" + TemplateRevisionsController.PARENT + "/autosaves/(?P<id>[\\d]+)")
                .arg(TemplateSchema.idArg("parent", TemplatesController::sanitizeId))
                .arg(RevisionRoutes.integerArg("id", "The ID for the autosave."))
                .schema(() -> schema)
                .describedOnly("slug")
                .endpoint(Endpoint.of("GET")
                        .arg(Paging.contextArg(schema))
                        .permission(request -> revisionRoutes.mayRead(
                                request, "parent", postType, TemplateRevisionsController.VIEW_REVISIONS))
                        .handler(request -> item(request, namespace, base, postType, schema))
                        .build())
                .register();
    }

    /** Every user's autosaves of the template, newest first; no paging and no totals. */
    private RestResponse list(RestRequest request, String namespace, String base, String postType, ObjectNode schema) {
        TemplateRevisionsController.Parent parent = revisionRoutes.parent(request, "id", postType);
        ArrayNode items = RestJson.NODES.arrayNode();
        if (!request.method().equals("HEAD")) {
            Fields.Selection fields = Fields.forResponse(request, schema);
            for (RevisionSnapshot autosave : revisions.autosavesOf(parent.post().id())) {
                items.add(CollectionItems.inline(
                        revisionRoutes.prepare(
                                parent, autosave, request, fields, namespace, base, postType, "autosaves"),
                        request));
            }
        }
        return RestResponse.ok(items);
    }

    /** The template's latest autosave of any user, whatever the path's id. */
    private RestResponse item(RestRequest request, String namespace, String base, String postType, ObjectNode schema) {
        TemplateRevisionsController.Parent parent = revisionRoutes.parent(request, "parent", postType);
        RevisionSnapshot autosave = revisions
                .autosaveOf(parent.post().id(), Optional.empty())
                .orElseThrow(() -> new RestException(RestError.of(
                        "rest_post_no_autosave", "There is no autosave revision for this template.", 404)));
        Fields.Selection fields = Fields.forResponse(request, schema);
        return revisionRoutes.prepare(parent, autosave, request, fields, namespace, base, postType, "autosaves");
    }
}
