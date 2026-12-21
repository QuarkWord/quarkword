package org.quarkword.it.theme;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.LinkedHashMap;
import java.util.Map;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteInfo;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.Options;
import org.quarkword.security.Capabilities;

/**
 * Test scaffolding, not part of any API: sets up what the REST API (wp/v2) does not serve (sites, and the
 * {@code stylesheet} and {@code template} options that WordPress's theme switch writes) through the modules' Java
 * services, so that the tests can then exercise the theme routes on that state. Every call acts on the site the request
 * is bound to (by its Host header and path): {@code /it/...} on the main site, {@code /<site>/it/...}
 * ({@link ItThemeSiteSetupResource}) on a subdirectory site. Every call is for a caller with {@code manage_options}.
 */
@Path("/it")
@Produces(MediaType.APPLICATION_JSON)
public class ItThemeSetupResource {

    /** A new site in a subdirectory of the bound site's domain, such as {@code /s-1234/}. */
    public record SiteRequest(String path, String title) {}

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

    private void requireManageOptions() {
        if (!capabilities.can("manage_options")) {
            throw new ForbiddenException();
        }
    }
}
