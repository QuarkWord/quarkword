package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.posts.InternalPostMeta;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The render pieces the structure blocks use, wired by CDI on both databases: {@code do_blocks} for a renderer, the
 * block-hooks pass for a post, a template part and a pattern, the {@code [embed]} and autoembed steps, the template
 * part files (none by default), and the colour support a renderer
 * applies whatever its type supports. Expected values are WordPress 7.1.3's (Twenty Twenty-Five), with this
 * application's addresses put in.
 */
class StructureRenderPiecesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
                    StructureRenderPiecesDbTest.class, Types.class, Dyn.class, Outer.class, Sub.class)
            .overrideConfigKey("quarkword.blocks-render.theme.stylesheet", "twentytwentyfive");

    static final ObjectMapper JSON = new ObjectMapper();

    /** A database part's content: a paragraph written with its namespace, a separator, a part without a theme. */
    static final String PART =
            "<!-- wp:core/paragraph --><p>plain</p><!-- /wp:core/paragraph --><!-- wp:separator --><hr class=\"wp-"
                    + "block-separator has-alpha-channel-opacity\"/><!-- /wp:separator --><!-- wp:template-part {\"slug\":\"x\"}"
                    + " /-->";

    static final String NAV_LINK = "<!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->";

    @Inject
    BlockRenders renders;

    @Inject
    RenderChains chains;

    @Inject
    RenderScope scope;

    @Inject
    Pipeline pipeline;

    @Inject
    TemplatePartFiles files;

    @Inject
    Posts posts;

    @Inject
    InternalPostMeta meta;

    @Inject
    SystemIdentity system;

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder("qw/hooked")
                            .blockHooks(object("{\"core/template-part\":\"first_child\",\"core/separator\":\"after\","
                                    + "\"core/navigation\":\"first_child\",\"core/block\":\"first_child\"}"))
                            .build(),
                    BlockType.builder("it/dyn").build(),
                    BlockType.builder("it/outer")
                            .attributes(object("{\"content\":{\"type\":\"string\"}}"))
                            .build(),
                    BlockType.builder("it/sub").build());
        }
    }

    /** Prints the scope's current post. */
    @ApplicationScoped
    public static class Dyn implements BlockRenderer {

        @Inject
        RenderScope scope;

        @Override
        public String blockName() {
            return "it/dyn";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<dyn post=\""
                    + scope.currentPost()
                            .map(p -> Long.toString(p.id().value()))
                            .orElse("none")
                    + "\"/>";
        }
    }

    /** Renders its {@code content} attribute through the render API's {@code do_blocks}. */
    @ApplicationScoped
    public static class Outer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return "it/outer";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<o>" + renders.doBlocks(context.attributes().path("content").asText("")) + "</o>";
        }
    }

    /**
     * A type without colour support written as navigation-submenu writes its item and its list: the item's wrapper as
     * if the type supported colour, the list's with the block's colours added to its own.
     */
    @ApplicationScoped
    public static class Sub implements BlockRenderer {

        @Inject
        BlockWrapper wrapper;

        @Override
        public String blockName() {
            return "it/sub";
        }

        @Override
        public String render(BlockRenderContext context) {
            boolean colored = context.attributes().path("colored").asBoolean(false);
            Map<String, String> colors = wrapper.colorsSupport(context.attributes());
            Map<String, Object> item = Map.of("class", "wp-block-navigation-item");
            Map<String, Object> list = new LinkedHashMap<>();
            list.put("class", "wp-block-navigation__submenu-container " + colors.getOrDefault("class", ""));
            list.put("style", colors.getOrDefault("style", ""));
            return colored
                    ? "<li " + wrapper.attributesWithColors(item) + "><ul " + wrapper.attributesWithColors(list)
                            + "></ul></li>"
                    : "<li " + wrapper.attributes(item) + "><ul " + wrapper.attributes(list) + "></ul></li>";
        }
    }

    static ObjectNode object(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    record Site() implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    @Test
    void doBlocksRendersTopLevelBlocks() throws Exception {
        PostSnapshot post = create("post", "P", "");
        String content = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->x<!-- wp:paragraph --><p>b</p>"
                + "<!-- /wp:paragraph -->";
        String[] out = inRequest(() -> new String[] {
            renders.doBlocks(content),
            renders.doBlocks("<!-- wp:it/dyn /-->"),
            renders.withLoopPost(
                    post.renderPost(),
                    () -> renders.doBlocks("<!-- wp:it/dyn /-->") + "|"
                            + scope.currentPost().map(p -> p.id().value()).orElse(0L)),
            scope.currentPost().map(p -> Long.toString(p.id().value())).orElse("none")
        });
        // WordPress's do_blocks of the same content
        assertThat(out[0]).isEqualTo("<p class=\"wp-block-paragraph\">a</p>x<p class=\"wp-block-paragraph\">b</p>");
        assertThat(out[1]).isEqualTo("<dyn post=\"none\"/>");
        // for the scope's current post, which it leaves as it was
        long id = post.id().value();
        assertThat(out[2]).isEqualTo("<dyn post=\"" + id + "\"/>|" + id);
        assertThat(out[3]).isEqualTo("none");
    }

    @Test
    void doBlocksStopsAtTheParserAndTheRenderDepth() throws Exception {
        String deep = "<!-- wp:acme/box -->".repeat(513) + "x" + "<!-- /wp:acme/box -->".repeat(513);
        String fitsAtTop = "<!-- wp:acme/box -->".repeat(500) + "x" + "<!-- /wp:acme/box -->".repeat(500);
        String outer = outer(fitsAtTop);
        String shallow = outer("<!-- wp:it/dyn /-->");
        String[] out = inRequest(() -> new String[] {
            renders.doBlocks(deep), pipeline.doBlocks(outer, new Site()), pipeline.doBlocks(shallow, new Site())
        });
        // the parser refuses more than 512 levels: nothing renders
        assertThat(out[0]).isEmpty();
        // inside a render the nesting left is the request's render depth less the re-entry: 500 levels no longer fit
        assertThat(out[1]).isEqualTo("<o></o>");
        assertThat(out[2]).isEqualTo("<o><dyn post=\"none\"/></o>");
    }

    @Test
    void applyBlockHooksWrapsByPostTypeAndTemplatePartsTakeTheirOwnPass() throws Exception {
        PostSnapshot navigation = create("wp_navigation", "N", NAV_LINK);
        PostSnapshot page = create("page", "Pg", NAV_LINK);
        PostSnapshot ignoring = withIgnored(create("wp_navigation", "I", NAV_LINK), "[\"qw/hooked\"]");
        PostSnapshot part = create("wp_template_part", "Plain", PART);
        PostSnapshot partIgnoring = withIgnored(create("wp_template_part", "Plain", PART), "[\"qw/hooked\"]");
        String[] out = inRequest(() -> new String[] {
            renders.applyBlockHooks(NAV_LINK, navigation),
            renders.applyBlockHooks(NAV_LINK, page),
            renders.applyBlockHooks(NAV_LINK, ignoring),
            renders.applyBlockHooksToTemplatePart(PART, Optional.of(part)),
            renders.applyBlockHooksToTemplatePart(PART, Optional.of(partIgnoring)),
            renders.applyBlockHooksToPattern(PART),
            renders.applyBlockHooksToTemplatePart(PART, Optional.empty())
        });
        // apply_block_hooks_to_content_from_post_object: first child of a navigation, nothing for a page, nothing
        // where the post's meta ignores the type
        assertThat(out[0])
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->");
        assertThat(out[1])
                .isEqualTo("<!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->");
        assertThat(out[2])
                .isEqualTo("<!-- wp:navigation-link {\"label\":\"M\",\"url\":\"https://example.com/m\"} /-->");
        // get_block_template of a database part: wrapped as a template part, the anchors' lists written, the
        // stylesheet given to the part without a theme
        assertThat(out[3])
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:paragraph --><p>plain</p><!-- /wp:paragraph --><!-- wp:separator {\"met"
                                + "adata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opa"
                                + "city\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twenty"
                                + "twentyfive\"} /-->");
        assertThat(out[4])
                .isEqualTo(
                        "<!-- wp:paragraph --><p>plain</p><!-- /wp:paragraph --><!-- wp:separator {\"metadata\":{\"ignoredHooked"
                                + "Blocks\":[\"qw/hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separa"
                                + "tor --><!-- wp:qw/hooked /--><!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twentytwentyfive\"} /-->");
        // a theme's file part (get_block_file_template) takes the same pass as a database part without the meta
        assertThat(out[6])
                .isEqualTo(
                        "<!-- wp:qw/hooked /--><!-- wp:paragraph --><p>plain</p><!-- /wp:paragraph --><!-- wp:separator {\"met"
                                + "adata\":{\"ignoredHookedBlocks\":[\"qw/hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opa"
                                + "city\"/><!-- /wp:separator --><!-- wp:qw/hooked /--><!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twenty"
                                + "twentyfive\"} /-->");
        // a registered pattern: no wrapper
        assertThat(out[5])
                .isEqualTo(
                        "<!-- wp:paragraph --><p>plain</p><!-- /wp:paragraph --><!-- wp:separator {\"metadata\":{\"ignoredHooked"
                                + "Blocks\":[\"qw/hooked\"]}} --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/><!-- /wp:separa"
                                + "tor --><!-- wp:qw/hooked /--><!-- wp:template-part {\"slug\":\"x\",\"theme\":\"twentytwentyfive\"} /-->");
    }

    @Test
    void applyBlockHooksLeavesRefusedContentAsGiven() throws Exception {
        PostSnapshot page = create("page", "Deep", "");
        String deep = "<!-- wp:group -->".repeat(513) + "x" + "<!-- /wp:group -->".repeat(513);
        String[] out = inRequest(
                () -> new String[] {renders.applyBlockHooks(deep, page), renders.applyBlockHooksToPattern(deep)});
        assertThat(out).containsExactly(deep, deep);
    }

    @Test
    void runEmbedShortcodeExpandsOnlyEmbed() throws Exception {
        String[] out = inRequest(() -> {
            pipeline.doBlocks("", new Site());
            return new String[] {
                chains.runEmbedShortcode("[embed]https://x.test/v[/embed] [gallery]"),
                chains.autoembed("a\nhttps://x.test/v\nb [embed]https://x.test/w[/embed]")
            };
        });
        // offline, the embed becomes a link; every other shortcode is kept as written
        assertThat(out[0]).isEqualTo("<a href=\"https://x.test/v\">https://x.test/v</a> [gallery]");
        // autoembed leaves an unknown URL and the shortcode as they are
        assertThat(out[1]).isEqualTo("a\nhttps://x.test/v\nb [embed]https://x.test/w[/embed]");
    }

    @Test
    void expandShortcodesUnautopsThenRunsShortcodes() throws Exception {
        // WordPress's do_shortcode(shortcode_unautop(s)): the block delimiter keeps its shortcode, a lone shortcode
        // loses its paragraph, one with text or an unknown one keeps it, an attribute value's runs
        String in = "<!-- wp:paragraph {\"x\":\"[caption]a[/caption]\"} --><p>[caption]p[/caption]</p>"
                + "<!-- /wp:paragraph -->\n<p>x [caption]q[/caption]</p>\n<p>[nope]</p>\n<p>[caption]h[/caption]</p>\n"
                + "<span title=\"[caption]t[/caption]\">s</span>";
        String out = inRequest(() -> {
            pipeline.doBlocks("", new Site());
            return chains.expandShortcodes(in);
        });
        assertThat(out)
                .isEqualTo("<!-- wp:paragraph {\"x\":\"[caption]a[/caption]\"} -->p<!-- /wp:paragraph -->\n<p>x q</p>\n"
                        + "<p>[nope]</p>\nh\n<span title=\"t\">s</span>");
    }

    @Test
    void noTemplatePartFilesByDefault() {
        assertThat(files.find("qwclassic", "header")).isEmpty();
        assertThat(files.find("twentytwentyfive", "header")).isEmpty();
    }

    @Test
    void colorsAsIfTheTypeSupportedThem() throws Exception {
        String named = "<!-- wp:it/sub {\"colored\":true,\"textColor\":\"accent-1\",\"backgroundColor\":\"base\"} /-->";
        String custom =
                "<!-- wp:it/sub {\"colored\":true,\"style\":{\"color\":{\"text\":\"#123456\",\"background\":\"#abcdef\"}}} /-->";
        String plain = "<!-- wp:it/sub {\"textColor\":\"accent-1\"} /-->";
        String plain2 =
                "<!-- wp:it/sub {\"backgroundColor\":\"base\",\"style\":{\"color\":{\"text\":\"#123456\"}}} /-->";
        String[] out = inRequest(() -> new String[] {
            pipeline.doBlocks(named, new Site()),
            pipeline.doBlocks(custom, new Site()),
            pipeline.doBlocks(plain, new Site()),
            pipeline.doBlocks(plain2, new Site())
        });
        // navigation-submenu's item and list in WordPress, with this type's own class name
        assertThat(out[0])
                .isEqualTo("<li class=\"wp-block-navigation-item wp-block-it-sub has-text-color has-accent-1-color"
                        + " has-background has-base-background-color\"><ul class=\"wp-block-navigation__submenu-container"
                        + " has-text-color has-accent-1-color has-background has-base-background-color"
                        + " wp-block-it-sub\"></ul></li>");
        assertThat(out[1])
                .isEqualTo("<li style=\"color:#123456;background-color:#abcdef\" class=\"wp-block-navigation-item"
                        + " wp-block-it-sub has-text-color has-background\"><ul"
                        + " style=\"color:#123456;background-color:#abcdef;color:#123456;background-color:#abcdef\""
                        + " class=\"wp-block-navigation__submenu-container has-text-color has-background"
                        + " wp-block-it-sub\"></ul></li>");
        // without the switch the type's own supports apply: no colour on the item, the list keeps the extra classes
        assertThat(out[2])
                .isEqualTo("<li class=\"wp-block-navigation-item wp-block-it-sub\"><ul"
                        + " class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color"
                        + " wp-block-it-sub\"></ul></li>");
        assertThat(out[3])
                .isEqualTo("<li class=\"wp-block-navigation-item wp-block-it-sub\"><ul style=\"color:#123456\""
                        + " class=\"wp-block-navigation__submenu-container has-text-color has-background"
                        + " has-base-background-color wp-block-it-sub\"></ul></li>");
    }

    /** An {@code it/outer} block holding {@code content}, its markup escaped as the block serialiser escapes it. */
    private static String outer(String content) throws Exception {
        String json = JSON.writeValueAsString(JSON.createObjectNode().put("content", content))
                .replace("<", "\\u003c")
                .replace(">", "\\u003e")
                .replace("-", "\\u002d");
        return "<!-- wp:it/outer " + json + " /-->";
    }

    private PostSnapshot create(String type, String title, String content) throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                .type(type)
                .status("publish")
                .title(title)
                .content(content)
                .build()));
    }

    private PostSnapshot withIgnored(PostSnapshot post, String ignored) throws Exception {
        return system.call(() -> {
            meta.update(post.id(), "_wp_ignored_hooked_blocks", TextNode.valueOf(ignored));
            return posts.find(post.id()).orElseThrow();
        });
    }

    private static <T> T inRequest(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.call());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
