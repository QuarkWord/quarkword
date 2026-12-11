package org.quarkword.it.coreblocks;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.CoreIcons;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * Test scaffolding, not part of any API: what the application holds of WordPress's core block data, and the render of
 * a fixed piece of block markup in this request, so that the native executable's start-up and renders can be tested.
 * It reads nothing from the request but the name of a fixed markup. The post blocks render for a draft post the
 * resource creates as the system, which also reads it, and deletes after the render: a draft shows in no listing.
 */
@Path("/it/core-blocks")
@Produces(MediaType.APPLICATION_JSON)
public class ItCoreBlocksResource {

    /** A saved gallery of two images (ids 7 and 8, which name nothing here: a static gallery never reads them). */
    static final String GALLERY =
            "<!-- wp:gallery {\"linkTo\":\"none\"} --><figure class=\"wp-block-gallery has-nested-images"
                    + " columns-default is-cropped\"><!-- wp:image {\"id\":7,\"sizeSlug\":\"large\",\"linkDestination\":\"none\"} -->"
                    + "<figure class=\"wp-block-image size-large\"><img src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\""
                    + " alt=\"\" class=\"wp-image-7\"/></figure><!-- /wp:image --><!-- wp:image {\"id\":8,\"sizeSlug\":\"large\","
                    + "\"linkDestination\":\"none\"} --><figure class=\"wp-block-image size-large\"><img"
                    + " src=\"http://example.org/wp-content/uploads/2026/01/a8.jpg\" alt=\"\" class=\"wp-image-8\"/></figure>"
                    + "<!-- /wp:image --></figure><!-- /wp:gallery -->";

    /** The fixed markups, by name. */
    static final Map<String, String> MARKUP = Map.of(
            "paragraph",
            "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->",
            "self",
            "<!-- wp:" + ItSelfBlock.NAME + " /-->",
            "heading",
            "<!-- wp:heading --><h2>A heading</h2><!-- /wp:heading -->",
            "icon",
            "<!-- wp:icon {\"icon\":\"core/arrow-left\"} /-->",
            "gallery",
            GALLERY);

    /** The fixed markups of the post blocks, by name: they render for a draft made for the render. */
    static final Map<String, String> POST_MARKUP = Map.of(
            "post",
            "<!-- wp:post-title /--><!-- wp:post-date {\"datetime\":\"2020-05-06T07:08:09+02:00\","
                    + "\"format\":\"Y-m-d H:i\"} /--><!-- wp:post-time-to-read /-->");

    /** The post's title and content: those of the render parity's main post of the {@code singular} fixtures. */
    static final String POST_TITLE = "Hello \"World\" -- it's <em>here</em>";

    static final String POST_CONTENT =
            "<!-- wp:paragraph -->\n<p>First paragraph with <strong>bold</strong> words.</p>\n"
                    + "<!-- /wp:paragraph -->\n\n<!-- wp:paragraph -->\n<p>Second &amp; last -- paragraph&nbsp;here.</p>\n"
                    + "<!-- /wp:paragraph -->";

    /** How long the post render may take on its own thread. */
    private static final Duration RENDER_LIMIT = Duration.ofSeconds(30);

    /** The rendering of the current site, outside any post or for {@code post}. */
    private record Rendering(SiteId site, Optional<RenderPost> post) implements RenderContext {}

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

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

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

    /**
     * {@code do_blocks} of the fixed markup {@code name} in this request: the html, the style handles queued and the
     * {@code block-supports} styles the render stored.
     */
    @GET
    @Path("/render/{name}")
    public Map<String, Object> render(@PathParam("name") String name) throws Exception {
        if (MARKUP.containsKey(name)) {
            return rendered(pipeline.doBlocks(MARKUP.get(name), new Rendering(site.siteId(), Optional.empty())));
        }
        if (POST_MARKUP.containsKey(name)) {
            // the system may not act inside an HTTP request: it renders on a thread of its own, in a request context
            // (and so a render scope) of its own, for a draft it creates and deletes again
            return outsideTheRequest(() -> {
                PostSnapshot draft = posts.create(PostChanges.builder()
                        .status("draft")
                        .title(POST_TITLE)
                        .content(POST_CONTENT)
                        .build());
                try {
                    Rendering rendering = new Rendering(site.siteId(), Optional.of(draft.renderPost()));
                    return rendered(pipeline.doBlocks(POST_MARKUP.get(name), rendering));
                } finally {
                    posts.delete(draft.id(), true);
                }
            });
        }
        throw new NotFoundException();
    }

    /** The html with what the render left in this request's scope: the queued styles and the support styles. */
    private Map<String, Object> rendered(String html) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("html", html);
        out.put("styles", scope.assets().styles());
        out.put(
                "supportCss",
                StyleEngine.stylesheetFromContext(scope.styleStores(), "block-supports", StylesheetOptions.defaults()));
        return out;
    }

    /** Runs {@code work} as the system on a new thread, outside the HTTP request, and waits for it. */
    private Map<String, Object> outsideTheRequest(Callable<Map<String, Object>> work) throws Exception {
        AtomicReference<Map<String, Object>> result = new AtomicReference<>();
        AtomicReference<Exception> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                result.set(system.call(work));
            } catch (Exception e) {
                failure.set(e);
            }
        });
        thread.start();
        thread.join(RENDER_LIMIT.toMillis());
        if (thread.isAlive()) {
            thread.interrupt();
            throw new IllegalStateException("the post render took longer than " + RENDER_LIMIT);
        }
        if (failure.get() != null) {
            throw failure.get();
        }
        return result.get();
    }
}
