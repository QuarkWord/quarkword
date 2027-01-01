package org.quarkword.it.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.UserId;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SeededPosts;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.revisions.RevisionQuery;
import org.quarkword.revisions.RevisionSnapshot;
import org.quarkword.revisions.Revisions;
import org.quarkword.security.Capabilities;
import org.quarkword.security.Memberships;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.ThemeTermPosts;

/**
 * Test scaffolding, not part of any API: sets up what the REST API (wp/v2) does not serve (sites, the users' roles on
 * them, the {@code stylesheet} and {@code template} options that WordPress's theme switch writes, stored templates and
 * global styles posts, posts with their setup dates, and revisions) through the modules' Java services, so that the
 * tests can then exercise the theme routes on that state. Every call acts on the site the request is bound to (by its
 * Host header and path):
 * {@code /it/...} on the main site, {@code /<site>/it/...} ({@link ItThemeSiteSetupResource}) on a subdirectory site.
 * Every call but {@code /it/me}, {@code /it/posts} and {@code /it/revisions} is for a caller with
 * {@code manage_options}; stored rows are written as the system, without save filters, their bytes as given.
 */
@Path("/it")
@Produces(MediaType.APPLICATION_JSON)
public class ItThemeSetupResource {

    /** A new site in a subdirectory of the bound site's domain, such as {@code /s-1234/}. */
    public record SiteRequest(String path, String title) {}

    /** A role to give a user (by id) on the bound site. */
    public record MembershipRequest(long user, String role) {}

    /** A post written by the caller: its type, status, title and {@code content} (the only field taken). */
    public record PostRequest(String type, String status, String title, JsonNode fields) {}

    /** One post's dates after the setup, as the parity harness's backdate gives them. */
    public record Backdate(long id, String at, boolean date) {}

    /** The posts to backdate. */
    public record BackdateRequest(List<Backdate> posts) {}

    /** An update of a post's title and content by the caller, whose revision is answered. */
    public record RevisionRequest(long post, String title, String content) {}

    /** How long {@link #userGlobalStyles} waits for the seeding that follows a theme switch. */
    static final long SEED_WAIT_MILLIS = 30_000;

    @Inject
    SecurityIdentity identity;

    @Inject
    Memberships memberships;

    @Inject
    Posts posts;

    @Inject
    PostRepository postRows;

    @Inject
    PostMeta postMeta;

    @Inject
    SeededPosts seededPosts;

    @Inject
    Terms terms;

    @Inject
    ThemeTermPosts themePosts;

    @Inject
    ThemeSourceFiles themeSources;

    @Inject
    Revisions revisions;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope siteScope;

    @Inject
    SiteContext site;

    @Inject
    Sites sites;

    @Inject
    Options options;

    @Inject
    Capabilities capabilities;

    /** Creates a site at {@code path} on the bound site's domain; answers its id. */
    @POST
    @Path("/sites")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> site(SiteRequest request) {
        requireManageOptions();
        SiteInfo created = sites.create(NewSite.of(site.site().domain(), request.path(), request.title()));
        return Map.of("id", created.id().value());
    }

    /** The bound site's option {@code name} as stored: {@code {"value": ...}}, or {@code {}} when it does not exist. */
    @GET
    @Path("/options/{name}")
    public Map<String, Object> option(@PathParam("name") String name) {
        requireManageOptions();
        Map<String, Object> answer = new LinkedHashMap<>();
        site.options().get(name).ifPresent(value -> answer.put("value", value));
        return answer;
    }

    /** Sets the bound site's option {@code name} to the JSON value of the body; answers whether it changed. */
    @PUT
    @Path("/options/{name}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> option(@PathParam("name") String name, JsonNode value) {
        requireManageOptions();
        return Map.of("changed", options.set(name, value));
    }

    /** The caller's user id; no {@code user} for an anonymous caller. */
    @GET
    @Path("/me")
    public Map<String, Object> me() {
        Map<String, Object> me = new LinkedHashMap<>();
        QuarkWordPrincipal.of(identity)
                .ifPresent(principal -> me.put("user", principal.user().value()));
        return me;
    }

    /** Replaces the user's roles on the bound site with the given one; answers the roles. */
    @POST
    @Path("/memberships")
    @Consumes(MediaType.APPLICATION_JSON)
    public List<String> membership(MembershipRequest request) {
        requireManageOptions();
        return memberships
                .setRole(site.siteId(), UserId.of(request.user()), request.role())
                .roles();
    }

    /**
     * Writes a post as the caller through the posts service: its {@code type}, {@code status}, {@code title} and the
     * field {@code content}; any other field is refused (409), since this application's setup takes no other yet.
     * Answers its id.
     */
    @POST
    @Path("/posts")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> post(PostRequest request) {
        PostChanges.Builder changes = PostChanges.builder();
        if (request.type() != null) {
            changes.type(request.type());
        }
        if (request.status() != null) {
            changes.status(request.status());
        }
        if (request.title() != null) {
            changes.title(request.title());
        }
        if (request.fields() != null) {
            request.fields().fieldNames().forEachRemaining(name -> {
                if (!name.equals("content")) {
                    throw new WebApplicationException(Response.status(409)
                            .entity(Map.of("error", "the theme application's post setup takes no field " + name))
                            .build());
                }
            });
            if (request.fields().has("content")) {
                changes.content(request.fields().get("content").asText());
            }
        }
        return Map.of("id", posts.create(changes.build()).id().value());
    }

    /**
     * Sets each post's modification date to {@code at} (UTC) and, when {@code date} is true, its publication date too
     * (unless it has none), written to the rows directly; for a caller with {@code manage_options}. Answers how many
     * posts changed.
     */
    @PUT
    @Path("/backdate")
    @Consumes(MediaType.APPLICATION_JSON)
    @Transactional
    public Map<String, Object> backdate(BackdateRequest request) {
        requireManageOptions();
        int changed = 0;
        for (Backdate post : request.posts()) {
            Instant at = LocalDateTime.parse(post.at()).toInstant(ZoneOffset.UTC);
            changed += postRows.getEntityManager()
                    .createQuery("update PostEntity p set p.modifiedAt = :at where p.siteId = :site and p.id = :id")
                    .setParameter("at", at)
                    .setParameter("site", TenantIds.param(site.siteId()))
                    .setParameter("id", post.id())
                    .executeUpdate();
            if (post.date()) {
                postRows.getEntityManager()
                        .createQuery("update PostEntity p set p.publishedAt = :at where p.siteId = :site"
                                + " and p.id = :id and p.publishedAt is not null")
                        .setParameter("at", at)
                        .setParameter("site", TenantIds.param(site.siteId()))
                        .setParameter("id", post.id())
                        .executeUpdate();
            }
        }
        return Map.of("changed", changed);
    }

    /** Updates the post's title and content as the caller; answers the id of the revision the update made. */
    @POST
    @Path("/revisions")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> revision(RevisionRequest request) {
        PostId post = PostId.of(request.post());
        List<Long> before = revisionIds(post);
        posts.update(
                post,
                PostChanges.builder()
                        .title(request.title())
                        .content(request.content())
                        .build());
        long newest = 0;
        for (long id : revisionIds(post)) {
            if (!before.contains(id) && id > newest) {
                newest = id;
            }
        }
        if (newest == 0) {
            throw new WebApplicationException(Response.status(409)
                    .entity(Map.of("error", "the update of post " + request.post() + " made no revision"))
                    .build());
        }
        return Map.of("id", newest);
    }

    private List<Long> revisionIds(PostId post) {
        List<Long> ids = new ArrayList<>();
        for (RevisionSnapshot revision : revisions.ofPost(post, RevisionQuery.all())) {
            ids.add(revision.id().value());
        }
        return ids;
    }

    /**
     * Stores a template or template part on the bound site as the parity harness's template step names it:
     * {@code type} ({@code wp_template} or {@code wp_template_part}), {@code status}, {@code slug}, {@code title},
     * {@code author} (a user id), {@code themes} (its {@code wp_theme} terms, created in that order when missing), and
     * optionally {@code content}, {@code excerpt}, {@code date_gmt} ({@code yyyy-MM-ddTHH:mm:ss}), {@code area} (its
     * {@code wp_template_part_area} term), {@code origin} and {@code is_wp_suggestion} (meta, the latter stored as
     * {@code "1"} when true); answers its id.
     */
    @POST
    @Path("/templates")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> template(JsonNode request) {
        requireManageOptions();
        String type = request.path("type").asText();
        if (!type.equals("wp_template") && !type.equals("wp_template_part")) {
            throw new WebApplicationException(Response.status(400)
                    .entity(Map.of("error", "not a template type: " + type))
                    .build());
        }
        PostChanges changes = stored(request, type)
                .slug(request.path("slug").asText())
                .title(request.path("title").asText())
                .content(request.path("content").asText(""))
                .excerpt(request.path("excerpt").asText(""))
                .build();
        List<TermRef> themes = new ArrayList<>();
        request.path("themes").forEach(name -> themes.add(TermRef.name(name.asText())));
        long id = asSystem(site.siteId(), () -> {
            PostId created =
                    seededPosts.insertUnless(() -> false, changes).orElseThrow().id();
            if (!themes.isEmpty()) {
                terms.setPostTerms(created, "wp_theme", themes, false);
            }
            if (request.hasNonNull("area")) {
                terms.setPostTerms(
                        created,
                        "wp_template_part_area",
                        List.of(TermRef.name(request.get("area").asText())),
                        false);
            }
            if (request.hasNonNull("origin")) {
                postMeta.update(
                        created,
                        "origin",
                        TextNode.valueOf(request.get("origin").asText()));
            }
            if (request.path("is_wp_suggestion").asBoolean(false)) {
                postMeta.update(created, "is_wp_suggestion", TextNode.valueOf("1"));
            }
            return created.value();
        });
        return Map.of("id", id);
    }

    /**
     * Stores a global styles post of {@code theme} on the bound site, named as WordPress names one ("Custom Styles",
     * {@code wp-global-styles-<theme>}) in the {@code wp_theme} term {@code theme}: {@code status}, {@code content},
     * {@code author} (a user id) and optionally {@code date_gmt}; answers its id.
     */
    @POST
    @Path("/global-styles")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> globalStyles(JsonNode request) {
        requireManageOptions();
        String theme = request.path("theme").asText();
        PostChanges changes = stored(request, "wp_global_styles")
                .title("Custom Styles")
                .slug("wp-global-styles-" + URLEncoder.encode(theme, StandardCharsets.UTF_8))
                .content(request.path("content").asText())
                .build();
        long id = asSystem(site.siteId(), () -> {
            PostId created =
                    seededPosts.insertUnless(() -> false, changes).orElseThrow().id();
            terms.setPostTerms(created, "wp_theme", List.of(TermRef.name(theme)), false);
            return created.value();
        });
        return Map.of("id", id);
    }

    /**
     * The id of the bound site's user global styles post for its active theme: the post the global styles module seeds
     * when the theme becomes active, waited for (the seeding follows a switch once it is committed) up to
     * {@link #SEED_WAIT_MILLIS}; 404 when none appears.
     */
    @GET
    @Path("/global-styles/user")
    public Map<String, Object> userGlobalStyles() throws InterruptedException {
        requireManageOptions();
        String stylesheet = themeSources.activeStylesheet();
        long end = System.nanoTime() + SEED_WAIT_MILLIS * 1_000_000L;
        while (true) {
            Optional<PostId> post = themePosts.newestPublished("wp_global_styles", stylesheet);
            if (post.isPresent()) {
                return Map.of("id", post.get().value());
            }
            if (System.nanoTime() > end) {
                throw new WebApplicationException(Response.status(404)
                        .entity(Map.of("error", "no user global styles post of " + stylesheet))
                        .build());
            }
            Thread.sleep(50);
        }
    }

    /** A stored row's common fields: its type, status, author and date as given, comments and pings closed. */
    private static PostChanges.Builder stored(JsonNode request, String type) {
        PostChanges.Builder changes = PostChanges.builder()
                .type(type)
                .status(request.path("status").asText())
                .author(request.path("author").asLong())
                .commentStatus("closed")
                .pingStatus("closed");
        if (request.hasNonNull("date_gmt")) {
            changes.dateGmt(
                    LocalDateTime.parse(request.get("date_gmt").asText()).toInstant(ZoneOffset.UTC));
        }
        return changes;
    }

    /**
     * Runs {@code work} as the system in the scope of {@code siteId}, on a thread of its own (the system identity
     * refuses to run inside an HTTP request), and waits for it.
     */
    private <T> T asSystem(SiteId siteId, Callable<T> work) {
        FutureTask<T> task = new FutureTask<>(() -> siteScope.call(siteId, () -> system.call(work)));
        Thread.ofVirtual().start(task);
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getCause());
        }
    }

    private void requireManageOptions() {
        if (!capabilities.can("manage_options")) {
            throw new ForbiddenException();
        }
    }
}
