package org.quarkword.importwxr.runtime.rest;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.SiteContext;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportException;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportState;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.RestRequest;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestRouteProvider;
import org.quarkword.restwp.RestUrls;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.UploadedFile;
import org.quarkword.security.Capabilities;

/**
 * The import routes, {@code /quarkword/v1/imports}: start an import of a WXR file into the request's site, list the
 * site's imports, read one and cancel one. Every route needs the {@code import} capability on the request's site
 * (anonymous callers 401, others 403, {@code rest_forbidden}); a job of another site is answered as one that does not
 * exist. Refusals of the import service are its codes ({@code quarkword_import_*}) with their statuses.
 *
 * <p>A start is either a multipart body, whose file part {@code file} is the export and whose optional file part
 * {@code users_csv} is a users CSV, or a body naming a file on the server with {@code path}, which must lie under a
 * directory {@code quarkword.import.allowed-directories} lists. The options are request parameters: {@code
 * fetch_attachments}, {@code rewrite_urls}, {@code preserve_ids} (booleans, true by default), {@code author_mapping}
 * (an object, or its JSON text in a multipart body: login to a user id, or {@code "create"}) and {@code
 * default_author} (a user id). Anything else the body sends is refused. An uploaded file is copied into the import
 * spool while the request runs, since the uploaded file is deleted when the request ends. The answer is 202 with the
 * job and its {@code Location}.
 *
 * <p>The job's answer never holds the users CSV, its path or its password hashes: the status of a job has none.
 */
@ApplicationScoped
public class ImportRoutes implements RestRouteProvider {

    static final String NAMESPACE = "quarkword/v1";

    static final String COLLECTION = "/imports";

    static final String ITEM = COLLECTION + "/(?P<id>[\\d]+)";

    static final String IMPORT = "import";

    /** The file part holding the export. */
    static final String FILE = "file";

    /** The optional file part holding the users CSV. */
    static final String USERS_CSV = "users_csv";

    static final String PATH = "path";

    static final String FETCH_ATTACHMENTS = "fetch_attachments";

    static final String REWRITE_URLS = "rewrite_urls";

    static final String PRESERVE_IDS = "preserve_ids";

    static final String AUTHOR_MAPPING = "author_mapping";

    static final String DEFAULT_AUTHOR = "default_author";

    /** The longest login an author mapping names, as WordPress's {@code user_login} column holds. */
    static final int MAX_LOGIN = 60;

    /** The most authors one author mapping names. */
    static final int MAX_MAPPED_AUTHORS = 10_000;

    /** The longest author mapping text read, in characters. */
    static final int MAX_MAPPING_CHARS = 1 << 20;

    /** The longest server path read, in characters. */
    static final int MAX_PATH_CHARS = 4096;

    /** The parameters a start reads; any other one the body sends is refused. */
    static final Set<String> START_PARAMS =
            Set.of(PATH, FETCH_ATTACHMENTS, REWRITE_URLS, PRESERVE_IDS, AUTHOR_MAPPING, DEFAULT_AUTHOR);

    /** The file parts a start reads. */
    static final Set<String> START_FILES = Set.of(FILE, USERS_CSV);

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    static {
        MAPPER.getFactory()
                .setStreamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(8)
                        .maxStringLength(MAX_MAPPING_CHARS)
                        .build());
    }

    @Inject
    WxrImports imports;

    @Inject
    Capabilities capabilities;

    @Inject
    SiteContext site;

    @Inject
    RestUrls urls;

    @Override
    public void register(RouteRegistry routes) {
        routes.route(NAMESPACE, COLLECTION)
                .endpoint(Endpoint.of("GET")
                        .arg(Arg.of("per_page", "integer")
                                .description("The most imports answered, newest first.")
                                .minimum(1)
                                .maximum(100)
                                .defaultValue(IntNode.valueOf(10))
                                .build())
                        .permission(this::mayImport)
                        .handler(this::list)
                        .build())
                .endpoint(Endpoint.of("POST")
                        .arg(Arg.of(PATH, "string")
                                .description("A file on the server, under a directory imports may read from; in"
                                        + " place of an uploaded file.")
                                .build())
                        .arg(Arg.of(FETCH_ATTACHMENTS, "boolean")
                                .description("Whether to download the attachments' files.")
                                .defaultValue(BooleanNode.TRUE)
                                .build())
                        .arg(Arg.of(REWRITE_URLS, "boolean")
                                .description("Whether to rewrite links to the export's site to this site.")
                                .defaultValue(BooleanNode.TRUE)
                                .build())
                        .arg(Arg.of(PRESERVE_IDS, "boolean")
                                .description("Whether to keep each post's id when it is free.")
                                .defaultValue(BooleanNode.TRUE)
                                .build())
                        .arg(Arg.of(AUTHOR_MAPPING, null)
                                .description("What to do with each author of the export, by login: a user id, or"
                                        + " \"create\". An object, or its JSON text.")
                                .build())
                        .arg(Arg.of(DEFAULT_AUTHOR, "integer")
                                .description("The user who gets the content of authors that cannot be mapped.")
                                .minimum(1)
                                .build())
                        .permission(this::mayImport)
                        .handler(this::start)
                        .build())
                .register();
        routes.route(NAMESPACE, ITEM)
                .endpoint(Endpoint.of("GET")
                        .permission(this::mayImport)
                        .handler(this::one)
                        .build())
                .endpoint(Endpoint.of("DELETE")
                        .permission(this::mayImport)
                        .handler(this::cancel)
                        .build())
                .register();
    }

    /** {@code import} on the request's site; WordPress's answer to a false permission callback otherwise. */
    private PermissionResult mayImport(RestRequest request) {
        if (request.user().isPresent()
                && capabilities.canForSite(request.identity(), site.siteId(), IMPORT, Optional.empty())) {
            return PermissionResult.allowed();
        }
        return PermissionResult.forbidden(request);
    }

    // ---- handlers

    private RestResponse list(RestRequest request) {
        int limit = request.param("per_page").map(JsonNode::asInt).orElse(10);
        ArrayNode body = NODES.arrayNode();
        for (ImportStatus status : call(() -> imports.list(site.siteId(), limit))) {
            body.add(json(status));
        }
        return RestResponse.ok(body);
    }

    private RestResponse one(RestRequest request) {
        ImportId id = id(request);
        ImportStatus status = call(() -> imports.status(id))
                .filter(this::ofThisSite)
                .orElseThrow(() -> refusal(ImportException.notFound()));
        return RestResponse.ok(json(status));
    }

    private RestResponse cancel(RestRequest request) {
        ImportId id = id(request);
        // a job of another site is not cancelled from here: it does not exist for this site's routes
        call(() -> imports.status(id)).filter(this::ofThisSite).orElseThrow(() -> refusal(ImportException.notFound()));
        return RestResponse.ok(json(call(() -> imports.cancel(id))));
    }

    private RestResponse start(RestRequest request) {
        refuseUnknown(request);
        Optional<UploadedFile> file = part(request, FILE);
        Optional<UploadedFile> csv = part(request, USERS_CSV);
        Optional<String> path = request.param(PATH).filter(JsonNode::isTextual).map(JsonNode::textValue);
        if (file.isPresent() == path.isPresent()) {
            throw refusal(ImportException.invalidOption(
                    "Send the export either as the uploaded file \"file\" or as a server \"path\", not both."));
        }
        if (csv.isPresent() && file.isEmpty()) {
            throw refusal(ImportException.invalidOption("A users CSV is only taken along with an uploaded export."));
        }
        ImportOptions options = new ImportOptions(
                flag(request, FETCH_ATTACHMENTS),
                flag(request, REWRITE_URLS),
                flag(request, PRESERVE_IDS),
                authorMapping(request.param(AUTHOR_MAPPING)),
                csv.map(UploadedFile::file),
                request.param(DEFAULT_AUTHOR).map(JsonNode::asLong).map(UserId::of));
        ImportSource source = file.<ImportSource>map(
                        upload -> new ImportSource.Upload(upload.file(), upload.fileName()))
                .orElseGet(() -> new ImportSource.ServerPath(serverPath(path.get())));
        // the uploaded files are copied into the spool before the request ends and Quarkus deletes them
        ImportId id = call(() -> imports.start(site.siteId(), source, options));
        ImportStatus status = call(() -> imports.status(id)).orElseThrow(() -> refusal(ImportException.notFound()));
        return new RestResponse(202, json(status), Map.of(), Links.none())
                .withHeader("Location", urls.route(NAMESPACE + COLLECTION + "/" + id.value()));
    }

    // ---- request reading

    /** Refuses a parameter or file part a start does not read, so that a misspelt option never goes unnoticed. */
    private static void refuseUnknown(RestRequest request) {
        for (String name : request.paramNames()) {
            // the REST API's own parameters (_fields, _envelope, _method, ...) are not the body's
            if (!START_PARAMS.contains(name) && !name.startsWith("_")) {
                throw refusal(ImportException.invalidOption("The parameter \"" + shown(name) + "\" is unknown."));
            }
        }
        for (UploadedFile part : request.files()) {
            if (!START_FILES.contains(part.field())) {
                throw refusal(ImportException.invalidOption("The file \"" + shown(part.field()) + "\" is unknown."));
            }
        }
    }

    /** The file part {@code field}: at most one, and it must hold a file. */
    private static Optional<UploadedFile> part(RestRequest request, String field) {
        List<UploadedFile> parts = request.files().stream()
                .filter(part -> part.field().equals(field))
                .toList();
        if (parts.size() > 1) {
            throw refusal(ImportException.invalidOption("Send one \"" + field + "\" file only."));
        }
        if (parts.size() == 1 && !parts.get(0).uploaded()) {
            throw refusal(ImportException.invalidOption("No file was uploaded as \"" + field + "\"."));
        }
        return parts.stream().findFirst();
    }

    private static Path serverPath(String text) {
        if (text.isEmpty() || text.length() > MAX_PATH_CHARS || text.indexOf('\0') >= 0) {
            throw refusal(ImportException.pathNotAllowed());
        }
        try {
            return Path.of(text);
        } catch (InvalidPathException e) {
            throw refusal(ImportException.pathNotAllowed());
        }
    }

    /** A boolean option, as its schema sanitized it (true when it was not sent). */
    private static boolean flag(RestRequest request, String name) {
        Optional<JsonNode> value = request.param(name);
        if (value.isEmpty()) {
            return true;
        }
        JsonNode node = value.get();
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        String text = node.asText();
        return text.equals("1") || text.equalsIgnoreCase("true");
    }

    /**
     * The author mapping: an object (or, from a form or multipart body, its JSON text) whose names are logins and
     * whose values are positive user ids or {@code "create"}.
     */
    static Map<String, AuthorChoice> authorMapping(Optional<JsonNode> sent) {
        if (sent.isEmpty()) {
            return Map.of();
        }
        JsonNode value = sent.get();
        if (value.isTextual()) {
            String text = value.textValue();
            if (text.isEmpty()) {
                return Map.of();
            }
            if (text.length() > MAX_MAPPING_CHARS) {
                throw refusal(ImportException.invalidOption("The author mapping is too long."));
            }
            try {
                value = MAPPER.readTree(text);
            } catch (JsonProcessingException e) {
                throw refusal(ImportException.invalidOption("The author mapping is not a JSON object."));
            }
        }
        if (value == null || !value.isObject()) {
            throw refusal(ImportException.invalidOption("The author mapping must be an object."));
        }
        if (value.size() > MAX_MAPPED_AUTHORS) {
            throw refusal(ImportException.invalidOption(
                    "The author mapping names more than " + MAX_MAPPED_AUTHORS + " authors."));
        }
        Map<String, AuthorChoice> mapping = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : value.properties()) {
            String login = entry.getKey();
            if (login.isEmpty() || login.length() > MAX_LOGIN) {
                throw refusal(ImportException.invalidOption(
                        "An author mapping login must have 1 to " + MAX_LOGIN + " characters."));
            }
            JsonNode choice = entry.getValue();
            if (choice.isTextual() && choice.textValue().equals("create")) {
                mapping.put(login, new AuthorChoice.Create());
            } else if (choice.isIntegralNumber() && choice.canConvertToLong() && choice.longValue() > 0) {
                mapping.put(login, new AuthorChoice.Existing(UserId.of(choice.longValue())));
            } else {
                throw refusal(ImportException.invalidOption(
                        "The author mapping of \"" + shown(login) + "\" must be a user id or \"create\"."));
            }
        }
        return mapping;
    }

    private static ImportId id(RestRequest request) {
        String text = request.urlParams().getOrDefault("id", "");
        try {
            long value = Long.parseLong(text);
            if (value > 0) {
                return ImportId.of(value);
            }
        } catch (NumberFormatException tooLong) {
            // no job has such an id
        }
        throw refusal(ImportException.notFound());
    }

    private boolean ofThisSite(ImportStatus status) {
        return status.site().equals(site.siteId());
    }

    // ---- answers

    /**
     * The job as the routes answer it: {@code id}, {@code status}, {@code phase}, {@code progress}, {@code counts},
     * {@code skipped}, {@code problems}, {@code authors}, {@code cancel_requested}, {@code created} and {@code
     * finished}, the dates as REST dates (the site's local time).
     */
    ObjectNode json(ImportStatus status) {
        ZoneId zone = site.zone();
        ObjectNode job = NODES.objectNode();
        job.put("id", status.id().value());
        job.put("status", status.state().name().toLowerCase(Locale.ROOT));
        job.put("phase", status.phase().name().toLowerCase(Locale.ROOT));
        ObjectNode progress = job.putObject("progress");
        progress.put("done", status.done());
        progress.put("total", status.total());
        ObjectNode counts = job.putObject("counts");
        status.counts().forEach(counts::put);
        ObjectNode skipped = job.putObject("skipped");
        status.skipped().forEach(skipped::put);
        ArrayNode problems = job.putArray("problems");
        for (ImportProblem problem : status.problems()) {
            ObjectNode entry = problems.addObject();
            entry.put("code", problem.code());
            entry.put("line", problem.line());
            entry.put("column", problem.column());
            if (problem.item().isPresent()) {
                entry.put("item", problem.item().get());
            } else {
                entry.putNull("item");
            }
            entry.put("message", problem.message());
        }
        ArrayNode authors = job.putArray("authors");
        boolean active = status.state() == ImportState.QUEUED || status.state() == ImportState.RUNNING;
        for (AuthorOutcome author : status.authors()) {
            ObjectNode entry = authors.addObject();
            entry.put("login", author.login());
            if (author.user().isPresent()) {
                entry.put("user", author.user().get().value());
            } else {
                entry.putNull("user");
            }
            entry.put("outcome", outcome(author, active));
            entry.put("password_imported", author.passwordImported());
        }
        job.put("cancel_requested", status.cancelRequested());
        job.put("created", date(status.createdAt(), zone));
        if (status.finishedAt().isPresent()) {
            job.put("finished", date(status.finishedAt().get(), zone));
        } else {
            job.putNull("finished");
        }
        return job;
    }

    /**
     * What became of an author: {@code created} or {@code matched} with a user; {@code creating} while a running job
     * is creating its user, {@code unfinished} once a job ended while creating it; {@code default_author} when no user
     * could be found or made and the content went to the default author.
     */
    static String outcome(AuthorOutcome author, boolean jobActive) {
        if (author.user().isPresent()) {
            return author.created() ? "created" : "matched";
        }
        if (author.created()) {
            return jobActive ? "creating" : "unfinished";
        }
        return "default_author";
    }

    private static String date(Instant instant, ZoneId zone) {
        return DATE.format(LocalDateTime.ofInstant(instant, zone));
    }

    // ---- refusals

    private interface Call<T> {
        T run();
    }

    /** The service's answer, its refusals turned into REST errors with their codes and statuses. */
    private static <T> T call(Call<T> work) {
        try {
            return work.run();
        } catch (ImportException refused) {
            throw refusal(refused);
        }
    }

    private static RestException refusal(ImportException refused) {
        return new RestException(RestError.of(refused.code(), refused.getMessage(), refused.status()));
    }

    /** A name a client sent, cut and kept printable, for a refusal's message. */
    private static String shown(String name) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < name.length() && text.length() < 64; i++) {
            char c = name.charAt(i);
            text.append(Character.isISOControl(c) ? '?' : c);
        }
        return text.toString();
    }
}
