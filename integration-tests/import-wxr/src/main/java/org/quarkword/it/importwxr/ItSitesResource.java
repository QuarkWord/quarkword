package org.quarkword.it.importwxr;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.UserId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.Options;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.Capabilities;
import org.quarkword.security.Memberships;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * Test scaffolding, not part of any API: what the import parity comparison sets up on a network before it imports (a
 * new site, the users' roles there, an option), through the modules' Java services, and what it reads that the REST
 * API does not serve yet (a navigation menu, whose route WordPress has and QuarkWord not yet). Every call acts on the
 * site the request is bound to: {@code /it/...} on the main site, {@code /<site>/it/...} ({@link ItSiteSitesResource})
 * on a subdirectory site; every call but {@code me} needs {@code manage_options} there.
 */
@Path("/it")
@Produces(MediaType.APPLICATION_JSON)
public class ItSitesResource {

    /** A new site in a subdirectory of the bound site's domain, such as {@code /imp-main-a/}. */
    public record SiteRequest(String path, String title) {}

    /** A role to give a user (by id) on the bound site. */
    public record MembershipRequest(long user, String role) {}

    @Inject
    SecurityIdentity identity;

    @Inject
    SiteContext site;

    @Inject
    Sites sites;

    @Inject
    Memberships memberships;

    @Inject
    Options options;

    @Inject
    Capabilities capabilities;

    @Inject
    Posts posts;

    /** The caller's user id; no {@code user} for an anonymous caller. */
    @GET
    @Path("/me")
    public Map<String, Object> me() {
        Map<String, Object> me = new LinkedHashMap<>();
        QuarkWordPrincipal.of(identity)
                .ifPresent(principal -> me.put("user", principal.user().value()));
        return me;
    }

    /** Creates a site at {@code path} on the bound site's domain; answers its id. */
    @POST
    @Path("/sites")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> site(SiteRequest request) {
        requireManageOptions();
        SiteInfo created = sites.create(NewSite.of(site.site().domain(), request.path(), request.title()));
        return Map.of("id", created.id().value());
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

    /** Sets an option of the bound site; answers whether it changed. */
    @PUT
    @Path("/options/{name}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> option(@PathParam("name") String name, JsonNode value) {
        requireManageOptions();
        return Map.of("changed", options.set(name, value));
    }

    /**
     * A post of the bound site with the fields WordPress's REST API answers for a navigation menu in the edit context
     * ({@code id}, {@code date_gmt}, {@code slug}, {@code status}, {@code type}, the raw {@code title} and
     * {@code content}); 404 when the site has no such post.
     */
    @GET
    @Path("/posts/{id}")
    public Map<String, Object> post(@PathParam("id") long id) {
        requireManageOptions();
        PostSnapshot post = posts.find(PostId.of(id)).orElseThrow(NotFoundException::new);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("id", post.id().value());
        answer.put(
                "date_gmt",
                post.publishedAt()
                        .map(at -> LocalDateTime.ofInstant(at, ZoneOffset.UTC)
                                .truncatedTo(ChronoUnit.SECONDS)
                                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                        .orElse(null));
        answer.put("slug", post.slug());
        answer.put("status", post.status());
        answer.put("type", post.type());
        answer.put("title", Map.of("raw", post.title()));
        answer.put("content", Map.of("raw", post.content()));
        return answer;
    }

    private void requireManageOptions() {
        if (!capabilities.can("manage_options")) {
            throw new ForbiddenException();
        }
    }
}
