package org.quarkword.it.coreblocks;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.LinkedHashMap;
import java.util.Map;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.CoreIcons;

/**
 * Test scaffolding, not part of any API: what the application holds of WordPress's core block data, and the render of
 * a fixed piece of block markup in this request, so that the native executable's start-up and renders can be tested.
 * It reads nothing from the request but the name of a fixed markup.
 */
@Path("/it/core-blocks")
@Produces(MediaType.APPLICATION_JSON)
public class ItCoreBlocksResource {

    /** The fixed markups, by name. */
    static final Map<String, String> MARKUP = Map.of(
            "paragraph",
            "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->",
            "self",
            "<!-- wp:" + ItSelfBlock.NAME + " /-->");

    /** The rendering of the current site, outside any post. */
    private record Rendering(SiteId site) implements RenderContext {}

    @Inject
    CoreAssetData data;

    @Inject
    CoreIcons icons;

    @Inject
    BlockTypeRegistry registry;

    @Inject
    Pipeline pipeline;

    @Inject
    RenderScope scope;

    @Inject
    SiteContext site;

    /**
     * Whether the core data is on the class path, its version, how many core block types are registered and with a
     * renderer, and the shipped icon {@code core/arrow-left} as the icon registry holds it.
     */
    @GET
    @Path("/data")
    public Map<String, Object> data() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("present", data.present());
        out.put("version", data.wordPressVersion());
        out.put("blocks", data.blockNames().size());
        out.put(
                "registered",
                registry.all().stream()
                        .filter(type -> type.name().startsWith("core/"))
                        .count());
        out.put("paragraph", registry.find("core/paragraph").isPresent());
        out.put("icon", icons.svg("core/arrow-left").orElse(""));
        return out;
    }

    /** {@code do_blocks} of the fixed markup {@code name} in this request: the html and the style handles queued. */
    @GET
    @Path("/render/{name}")
    public Map<String, Object> render(@PathParam("name") String name) {
        String markup = MARKUP.get(name);
        if (markup == null) {
            throw new NotFoundException();
        }
        String html = pipeline.doBlocks(markup, new Rendering(site.siteId()));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("html", html);
        out.put("styles", scope.assets().styles());
        return out;
    }
}
