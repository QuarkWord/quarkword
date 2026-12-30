package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.core.PostId;
import org.quarkword.core.RevisionId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Fields;
import org.quarkword.restwp.Paging;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.CollectionItems;
import org.quarkword.restwp.runtime.ContextFilter;
import org.quarkword.restwp.runtime.PhpJsonCheck;
import org.quarkword.restwp.runtime.PhpValues;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.revisions.RevisionQuery;
import org.quarkword.revisions.RevisionSnapshot;
import org.quarkword.revisions.Revisions;
import org.quarkword.revisions.runtime.RevisionEntity;
import org.quarkword.revisions.runtime.RevisionRepository;

/**
 * WordPress's global styles revisions routes: {@code /<namespace>/<base>/<parent>/revisions} (the list) and
 * {@code .../revisions/<id>} (one revision), GET only. The parent is looked up on the request's site and must be a
 * global styles post, else it does not exist ({@code rest_post_invalid_parent}, before any capability); reading needs
 * {@code edit_post} on it. The list then needs the parent's content to be user global styles (its
 * {@code isGlobalStylesUserThemeJSON} exactly true), else none is found; it is unpaged without {@code per_page}, newest
 * first, with WordPress's offset and page checks and totals. Each revision shows its content's {@code settings} and
 * {@code styles} as the global styles data reads user content, both left out when its content holds neither; a
 * revision whose content is not user global styles is WordPress's error object in the list and a 404 alone. A bean only
 * while the revisions module is present: the build removes it otherwise, and the global styles controller reaches it as
 * a {@link GlobalStylesRevisionRoutes}.
 */
@ApplicationScoped
class GlobalStylesRevisionsController implements GlobalStylesRevisionRoutes {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    @Inject
    Revisions revisions;

    @Inject
    RevisionRepository revisionRows;

    @Inject
    PostRepository rows;

    @Inject
    PostPermissions permissions;

    @Inject
    SiteContext site;

    @Inject
    GlobalStylesData data;

    @Override
    public void register(RouteRegistry routes, String namespace, String base) {
        String collection = "/" + base + "/(?P<parent>[\\d]+)/revisions";
        routes.route(namespace, collection)
                .arg(GlobalStylesRecords.routeArg("parent", "The ID for the parent of the revision.", "integer"))
                .schema(() -> GlobalStylesRecords.REVISION_SCHEMA)
                .endpoint(Endpoint.of("GET")
                        .args(listArgs())
                        .permission(this::mayRead)
                        .handler(this::list)
                        .build())
                .register();
        routes.route(namespace, collection + "/(?P<id>[\\d]+)")
                .arg(GlobalStylesRecords.routeArg(
                        "parent", "The ID for the parent of the global styles revision.", "integer"))
                .arg(GlobalStylesRecords.routeArg("id", "Unique identifier for the global styles revision.", "integer"))
                .schema(() -> GlobalStylesRecords.REVISION_SCHEMA)
                .endpoint(Endpoint.of("GET")
                        .arg(Paging.contextArg(GlobalStylesRecords.REVISION_SCHEMA))
                        .permission(this::mayRead)
                        .handler(this::item)
                        .build())
                .register();
    }

    /** The list's arguments in WordPress's order: context, page, per_page (no default) and offset. */
    private static List<Arg> listArgs() {
        List<Arg> args = new ArrayList<>();
        for (Arg arg : Paging.collectionArgs(GlobalStylesRecords.REVISION_SCHEMA, true)) {
            if (arg.name().equals("per_page")) {
                ObjectNode perPage = arg.schema().deepCopy();
                perPage.remove("default");
                args.add(new Arg(
                        arg.name(), perPage, false, Optional.empty(), arg.phase(), arg.sanitize(), arg.validate()));
            } else if (!arg.name().equals("search")) {
                args.add(arg);
            }
        }
        return args;
    }

    /** The parent is a global styles post of this site, which the caller may edit. */
    private PermissionResult mayRead(RestRequest request) {
        Optional<PostSnapshot> parent = parent(request);
        if (parent.isEmpty()) {
            return PermissionResult.denied(RestError.of("rest_post_invalid_parent", "Invalid post parent ID.", 404));
        }
        if (!permissions.can(request.identity(), "edit_post", parent.get())) {
            return PermissionResult.denied(RestError.of(
                    "rest_cannot_read",
                    "Sorry, you are not allowed to view revisions of this post.",
                    request.authCode()));
        }
        return PermissionResult.allowed();
    }

    private RestResponse list(RestRequest request) {
        PostSnapshot parent = parent(request)
                .orElseThrow(() ->
                        new RestException(RestError.of("rest_post_invalid_parent", "Invalid post parent ID.", 404)));
        if (userContent(parent.content()).isEmpty()) {
            throw new RestException(GlobalStylesRecords.noRevisions());
        }
        int page = (int) Math.max(
                1,
                Math.min(
                        Integer.MAX_VALUE,
                        request.param("page").map(PhpValues::toLong).orElse(1L)));
        Optional<Integer> perPage = request.param("per_page")
                .map(PhpValues::toLong)
                .map(value -> (int) Math.max(1, Math.min(Integer.MAX_VALUE, value)));
        OptionalLong offset = request.param("offset")
                .map(PhpValues::toLong)
                .map(value -> value == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(value))
                .map(OptionalLong::of)
                .orElse(OptionalLong.empty());
        RevisionQuery.Builder query = RevisionQuery.builder();
        long total = revisions.count(parent.id(), query.build());
        long totalPages =
                total <= 0 ? 0 : perPage.map(size -> (total - 1) / size + 1).orElse(1L);
        if (total > 0) {
            if (offset.isPresent() && offset.getAsLong() >= total) {
                throw new RestException(RestError.of(
                        "rest_revision_invalid_offset_number",
                        "The offset number requested is larger than or equal to the number of available revisions.",
                        400));
            }
            if ((offset.isEmpty() || offset.getAsLong() == 0) && page > totalPages) {
                throw new RestException(RestError.of(
                        "rest_revision_invalid_page_number",
                        "The page number requested is larger than the number of pages available.",
                        400));
            }
        }
        ArrayNode items = RestJson.NODES.arrayNode();
        if (total > 0 && !request.method().equals("HEAD")) {
            if (perPage.isPresent()) {
                long start = offset.orElse(((long) page - 1) * perPage.get());
                query.limit(perPage.get()).offset((int) Math.min(Integer.MAX_VALUE, start));
            }
            Fields.Selection selection = Fields.forResponse(request, GlobalStylesRecords.REVISION_SCHEMA);
            for (RevisionSnapshot revision : revisions.ofPost(parent.id(), query.build())) {
                items.add(CollectionItems.inline(
                        RestResponse.ok(prepare(revision, selection, request.context())), request));
            }
        }
        return RestResponse.pagedAt(items, total, totalPages, page, request);
    }

    private RestResponse item(RestRequest request) {
        PostSnapshot parent = parent(request)
                .orElseThrow(() ->
                        new RestException(RestError.of("rest_post_invalid_parent", "Invalid post parent ID.", 404)));
        long id = request.param("id").map(PhpValues::toLong).orElse(0L);
        Optional<RevisionSnapshot> found = id <= 0
                ? Optional.empty()
                : revisionRows.findRevision(site.siteId(), RevisionId.of(id)).map(RevisionEntity::toSnapshot);
        RevisionSnapshot revision = found.orElseThrow(
                () -> new RestException(RestError.of("rest_post_invalid_id", "Invalid revision ID.", 404)));
        if (!revision.post().equals(parent.id())) {
            throw new RestException(RestError.of(
                    "rest_revision_parent_id_mismatch",
                    "The revision does not belong to the specified parent with id of \""
                            + parent.id().value() + "\"",
                    404));
        }
        if (userContent(revision.content()).isEmpty()) {
            throw new RestException(GlobalStylesRecords.noRevisions());
        }
        Fields.Selection selection = Fields.forResponse(request, GlobalStylesRecords.REVISION_SCHEMA);
        return RestResponse.ok(prepare(revision, selection, request.context()));
    }

    /**
     * The revision in WordPress's field order, filtered by {@code context}; for content that is not user global styles,
     * WordPress's error object (its {@code errors} and {@code error_data}, whatever the context).
     */
    private JsonNode prepare(RevisionSnapshot revision, Fields.Selection fields, String context) {
        Optional<ObjectNode> content = userContent(revision.content());
        if (content.isEmpty()) {
            ObjectNode error = RestJson.NODES.objectNode();
            RestError missing = GlobalStylesRecords.noRevisions();
            error.putObject("errors").putArray(missing.code()).add(missing.message());
            error.putObject("error_data").putObject(missing.code()).put("status", missing.status());
            return error;
        }
        ObjectNode item = RestJson.NODES.objectNode();
        JsonNode raw = content.get();
        if (!PhpValues.isEmpty(raw.path("settings")) || !PhpValues.isEmpty(raw.path("styles"))) {
            GlobalStylesData.ThemeStyles styles = data.userStyles(revision.content());
            if (fields.includes("settings")) {
                item.set("settings", styles.settings().deepCopy());
            }
            if (fields.includes("styles")) {
                item.set("styles", styles.styles().deepCopy());
            }
        }
        ZoneId zone = site.zone();
        String local = DATE.format(LocalDateTime.ofInstant(revision.createdAt(), zone));
        String gmt = DATE.format(LocalDateTime.ofInstant(revision.createdAt(), ZoneOffset.UTC));
        if (fields.includes("author")) {
            item.put("author", revision.author().map(UserId::value).orElse(0L));
        }
        if (fields.includes("date")) {
            item.put("date", local);
        }
        if (fields.includes("date_gmt")) {
            item.put("date_gmt", gmt);
        }
        if (fields.includes("id")) {
            item.put("id", revision.id().value());
        }
        if (fields.includes("modified")) {
            item.put("modified", local);
        }
        if (fields.includes("modified_gmt")) {
            item.put("modified_gmt", gmt);
        }
        if (fields.includes("parent")) {
            item.put("parent", revision.post().value());
        }
        return ContextFilter.apply(item, GlobalStylesRecords.REVISION_SCHEMA, context);
    }

    /**
     * {@code content} decoded, when PHP decodes it to an array whose {@code isGlobalStylesUserThemeJSON} is exactly
     * true; empty otherwise.
     */
    static Optional<ObjectNode> userContent(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (PhpJsonCheck.check(bytes).isPresent()) {
            return Optional.empty();
        }
        JsonNode decoded;
        try {
            decoded = RestJson.READER.readTree(bytes);
        } catch (IOException | RuntimeException undecodable) {
            return Optional.empty();
        }
        if (decoded instanceof ObjectNode object
                && object.path("isGlobalStylesUserThemeJSON").isBoolean()
                && object.get("isGlobalStylesUserThemeJSON").booleanValue()) {
            return Optional.of(object);
        }
        return Optional.empty();
    }

    /** The global styles post of this site with the route's {@code parent}, read without any capability check. */
    private Optional<PostSnapshot> parent(RestRequest request) {
        long id = request.param("parent").map(PhpValues::toLong).orElse(0L);
        if (id <= 0) {
            return Optional.empty();
        }
        return rows.findPost(site.siteId(), PostId.of(id))
                .map(PostEntity::toSnapshot)
                .filter(post -> post.type().equals(GlobalStylesController.TYPE));
    }
}
