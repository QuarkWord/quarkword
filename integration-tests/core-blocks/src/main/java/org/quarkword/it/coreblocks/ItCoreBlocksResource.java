package org.quarkword.it.coreblocks;

import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.CoreIcons;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Test scaffolding, not part of any API: what the application holds of WordPress's core block data, and the render of
 * a fixed piece of block markup in this request, so that the native executable's start-up and renders can be tested.
 * It reads nothing from the request but the name of a fixed markup. The post blocks render for a draft post the
 * resource creates as the system, which also reads it, and deletes after the render: a draft shows in no listing. The
 * list blocks render on a search for {@value #SEARCH} as the request's main query, over three tags and three published
 * posts the resource creates as the system and deletes after the render. The site blocks render on the same search,
 * over one published page the resource creates as the system and deletes after the render. The bound paragraphs
 * render for a published post the resource creates as the system, with a value of {@link ItBoundMetaKeys#KEY}, and
 * deletes after the render.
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

    /**
     * The list blocks: a search title, a tag cloud with counts, and a terms query of the tags with each one's name and
     * count.
     */
    static final String LISTS =
            "<!-- wp:query-title {\"type\":\"search\"} /--><!-- wp:tag-cloud {\"showTagCounts\":true}"
                    + " /--><!-- wp:terms-query {\"termQuery\":{\"perPage\":10,\"taxonomy\":\"post_tag\",\"order\":\"asc\","
                    + "\"orderBy\":\"name\",\"include\":[],\"hideEmpty\":true,\"showNested\":false,\"inherit\":false}} --><div"
                    + " class=\"wp-block-terms-query\"><!-- wp:term-template --><!-- wp:term-name {\"isLink\":true} /--><!--"
                    + " wp:term-count /--><!-- /wp:term-template --></div><!-- /wp:terms-query -->";

    /**
     * The site blocks: a site title, a navigation with no menu (it falls back to the page list, writing nothing) and a
     * search.
     */
    static final String SITE =
            "<!-- wp:site-title /--><!-- wp:navigation {\"overlayMenu\":\"never\"} /--><!--" + " wp:search /-->";

    /** Two paragraphs bound to their post's date and to the registered meta key {@link ItBoundMetaKeys#KEY}. */
    static final String BOUND = "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":"
            + "\"core/post-data\",\"args\":{\"field\":\"date\"}}}}} --><p>Saved date</p><!-- /wp:paragraph -->"
            + "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"core/post-meta\",\"args\":"
            + "{\"key\":\"" + ItBoundMetaKeys.KEY + "\"}}}}} --><p>Saved meta</p><!-- /wp:paragraph -->";

    /** The date of the bound paragraphs' post. */
    static final Instant BOUND_DATE = Instant.parse("2024-05-06T07:08:09Z");

    /** The value of {@link ItBoundMetaKeys#KEY} on the bound paragraphs' post. */
    static final String BOUND_VALUE = "Every";

    /** The title of the page the site blocks' page list shows. */
    static final String PAGE_TITLE = "Sample Page";

    /** The search of the list and site blocks' main query. */
    static final String SEARCH = "nothing-matches";

    /** The tags of the list blocks, by name, each with the number of published posts given it (3, 1 and 2). */
    static final Map<String, Integer> TAGS = Map.of("Cars", 3, "Food", 1, "Paint", 2);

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

    @Inject
    Terms terms;

    @Inject
    ItMainQuery mainQuery;

    @Inject
    PostMeta meta;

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
        if (name.equals("lists")) {
            return outsideTheRequest(this::lists);
        }
        if (name.equals("site")) {
            return outsideTheRequest(this::site);
        }
        if (name.equals("bound")) {
            return outsideTheRequest(this::bound);
        }
        throw new NotFoundException();
    }

    /**
     * The list blocks on a search for {@value #SEARCH} that found nothing, over the tags of {@link #TAGS} given to
     * three published posts (the first post has every tag, the second the tags with 2 posts or more, the third only
     * the tag with 3): the html, the queued styles and the support styles, and each tag's id by its name.
     */
    private Map<String, Object> lists() {
        Map<String, Long> ids = new LinkedHashMap<>();
        List<PostId> made = new ArrayList<>();
        try {
            for (String tag : TAGS.keySet()) {
                TermSnapshot term =
                        terms.create("post_tag", TermChanges.builder().name(tag).build());
                ids.put(tag, term.id().value());
            }
            for (int least = 1; least <= 3; least++) {
                PostSnapshot post = posts.create(PostChanges.builder()
                        .status("publish")
                        .title("Listed " + least)
                        .content("Listed.")
                        .build());
                made.add(post.id());
                List<TermRef> tags = new ArrayList<>();
                for (Map.Entry<String, Integer> tag : TAGS.entrySet()) {
                    if (tag.getValue() >= least) {
                        tags.add(TermRef.id(ids.get(tag.getKey())));
                    }
                }
                terms.setPostTerms(post.id(), "post_tag", tags, false);
            }
            mainQuery.set(searchQuery());
            Map<String, Object> out =
                    rendered(pipeline.doBlocks(LISTS, new Rendering(site.siteId(), Optional.empty())));
            out.put("tags", ids);
            return out;
        } finally {
            for (PostId post : made) {
                posts.delete(post, true);
            }
            ids.values().forEach(id -> terms.delete(TermId.of(id), "post_tag"));
        }
    }

    /**
     * The site blocks on a search for {@value #SEARCH} that found nothing, over one published page titled
     * {@value #PAGE_TITLE}: the html, the queued styles and the support styles, and the page's id.
     */
    private Map<String, Object> site() {
        PostSnapshot page = posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title(PAGE_TITLE)
                .content("A page.")
                .build());
        try {
            mainQuery.set(searchQuery());
            Map<String, Object> out = rendered(pipeline.doBlocks(SITE, new Rendering(site.siteId(), Optional.empty())));
            out.put("page", page.id().value());
            return out;
        } finally {
            posts.delete(page.id(), true);
        }
    }

    /**
     * The bound paragraphs for a published post dated {@link #BOUND_DATE} whose {@link ItBoundMetaKeys#KEY} holds
     * {@value #BOUND_VALUE}: the html, the queued styles and the support styles.
     */
    private Map<String, Object> bound() {
        PostSnapshot post = posts.create(PostChanges.builder()
                .status("publish")
                .title("Bound")
                .content("Bound.")
                .dateGmt(BOUND_DATE)
                .build());
        try {
            meta.add(post.id(), ItBoundMetaKeys.KEY, TextNode.valueOf(BOUND_VALUE), false);
            return rendered(pipeline.doBlocks(BOUND, new Rendering(site.siteId(), Optional.of(post.renderPost()))));
        } finally {
            posts.delete(post.id(), true);
        }
    }

    /** A search for {@value #SEARCH} that found nothing, as the request's main query. */
    private static MainQuery searchQuery() {
        return new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_search"),
                Optional.empty(),
                Map.of("s", SEARCH),
                Optional.empty(),
                "/?s=" + SEARCH,
                Map.of("s", SEARCH));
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
