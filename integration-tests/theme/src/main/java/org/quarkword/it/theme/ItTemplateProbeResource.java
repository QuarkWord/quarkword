package org.quarkword.it.theme;

import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.front.FrontResolver;
import org.quarkword.front.Viewer;
import org.quarkword.security.Capabilities;
import org.quarkword.theme.ResolvedTemplate;
import org.quarkword.theme.TemplateResolver;

/**
 * Test scaffolding, not part of any API: answers what the theme module resolves on the bound site where no route shows
 * it yet (a front-end page does not print its template). {@code /it/probe/...} acts on the main site,
 * {@code /<site>/it/probe/...} ({@link ItTemplateProbeSiteResource}) on a subdirectory site. Every call is for a caller
 * with {@code manage_options}; the work itself runs as a visitor, as a front-end page does for someone not logged in.
 */
@Path("/it/probe")
@Produces(MediaType.APPLICATION_JSON)
public class ItTemplateProbeResource {

    @Inject
    FrontResolver front;

    @Inject
    TemplateResolver templates;

    @Inject
    BlockRenders blocks;

    @Inject
    Capabilities capabilities;

    @Inject
    CurrentIdentityAssociation identities;

    /**
     * The template a visitor's front-end request for {@code path} resolves to. {@code path} is the request's path as
     * sent, the site's own path included ({@code /<site>/hello-world/}). The answer holds the winning getter's
     * {@code type} and its {@code kind}: {@code block} with the template's {@code id}, {@code source} and
     * {@code content}, {@code qute} with the {@code theme} and the {@code file} of the Qute template, or {@code canvas}
     * or {@code none}.
     */
    @GET
    @Path("/template")
    public Map<String, Object> template(@QueryParam("path") String path) {
        requireManageOptions();
        Viewer visitor = Viewer.anonymous();
        ResolvedTemplate resolved = asVisitor(
                visitor, () -> templates.resolve(front.resolve(path == null ? "/" : path, Map.of(), visitor), visitor));
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("type", resolved.type());
        switch (resolved) {
            case ResolvedTemplate.Block block -> {
                answer.put("kind", "block");
                answer.put("id", block.template().id());
                answer.put("source", block.template().source());
                answer.put("content", block.content());
            }
            case ResolvedTemplate.Qute qute -> {
                answer.put("kind", "qute");
                answer.put("theme", qute.theme().stylesheet());
                answer.put("file", qute.file().path());
            }
            case ResolvedTemplate.Canvas canvas -> answer.put("kind", "canvas");
            case ResolvedTemplate.None none -> answer.put("kind", "none");
        }
        return answer;
    }

    /** WordPress's {@code do_blocks} of {@code markup} on the bound site, as a visitor: {@code {"html": ...}}. */
    @GET
    @Path("/blocks")
    public Map<String, Object> blocks(@QueryParam("markup") String markup) {
        requireManageOptions();
        String html = asVisitor(Viewer.anonymous(), () -> blocks.doBlocks(markup == null ? "" : markup));
        return Map.of("html", html);
    }

    private <T> T asVisitor(Viewer visitor, Supplier<T> work) {
        SecurityIdentity previous = identities.getIdentity();
        identities.setIdentity(visitor.identity());
        try {
            return work.get();
        } finally {
            identities.setIdentity(previous);
        }
    }

    private void requireManageOptions() {
        if (!capabilities.can("manage_options")) {
            throw new ForbiddenException();
        }
    }
}
