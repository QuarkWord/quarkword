package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.RenderPost;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/** The README "Usage" examples, exactly as printed there, with their outputs. */
class ReadmeExampleTest {

    // README "Usage": a shortcode of your own
    @ApplicationScoped
    public static class YearShortcode implements ShortcodeProvider {

        @Override
        public Map<String, ShortcodeHandler> shortcodes() {
            return Map.of(
                    "year",
                    (shortcode, context) -> shortcode.attributes().get("of").orElse("2026"));
        }
    }

    // README "Usage": a render_block_core/paragraph filter at WordPress's priority 10, after the core ones
    @ApplicationScoped
    @ForBlock("core/paragraph")
    @Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 50)
    public static class LeadParagraph implements BlockOutputFilter {

        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            if (!block.attributes().path("lead").asBoolean(false)) {
                return content;
            }
            var tags = new HtmlTagProcessor(content);
            if (tags.nextTag("p")) {
                tags.addClass("is-lead");
            }
            return tags.getUpdatedHtml();
        }
    }

    // README "Block supports: the wrapper path": a dynamic block's renderer writes its wrapper through BlockWrapper
    @ApplicationScoped
    public static class NoticeRenderer implements BlockRenderer {

        @Inject
        BlockWrapper wrapper;

        @Override
        public String blockName() {
            return "acme/notice";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<div " + wrapper.attributes(Map.of("class", "x")) + ">" + context.content() + "</div>";
        }
    }

    // README "Usage": a renderer that renders its inner blocks once per post, as post-template does
    @ApplicationScoped
    public static class PostListRenderer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        List<RenderPost> posts = List.of(); // the posts to list, from a query

        @Override
        public String blockName() {
            return "acme/post-list";
        }

        @Override
        public boolean skipInnerBlocks() {
            return true;
        }

        @Override
        public String render(BlockRenderContext context) {
            BlockInstance block = context.block().orElseThrow();
            StringBuilder items = new StringBuilder();
            for (RenderPost post : posts) {
                ObjectNode item = JsonNodeFactory.instance
                        .objectNode()
                        .put("postId", post.id().value())
                        .put("postType", post.type());
                items.append("<li>")
                        .append(renders.withLoopPost(post, () -> renders.renderInner(block, item)))
                        .append("</li>");
            }
            return "<ul>" + items + "</ul>";
        }
    }

    // README "Block bindings": a source of your own
    @ApplicationScoped
    public static class GreetingSource implements BlockBindingSource {

        @Override
        public String name() {
            return "acme/greeting";
        }

        @Override
        public String label() {
            return "Greeting";
        }

        @Override
        public List<String> usesContext() {
            return List.of("postId");
        }

        @Override
        public BindingValue value(BindingCall call) {
            return BindingValue.text("Hello");
        }
    }

    @Test
    void theSourceGivesABoundAttributeItsValue() throws IOException {
        Pipeline pipeline = TestBlocks.pipelineWithCoreTypes(List.of(new GreetingSource()));
        String markup =
                "<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":{\"source\":\"acme/greeting\"}}}} /-->";
        // the test renderer of core/post-date writes its datetime attribute and its context
        assertThat(ScopeAccess.run(() -> pipeline.doBlocks(markup, TestBlocks.Context.of(7, "post"))))
                .isEqualTo("<time ctx='{\"postId\":7,\"postType\":\"post\"}'>\"Hello\"</time>");
        // the README prints this source and this binding
        String readme = Files.readString(KnownDifferenceLabelsTest.README, StandardCharsets.UTF_8);
        assertThat(readme)
                .contains("public class GreetingSource implements BlockBindingSource")
                .contains("return BindingValue.text(\"Hello\");")
                .contains("{\"metadata\":{\"bindings\":{\"datetime\":{\"source\":\"acme/greeting\"}}}}");
    }

    @Test
    void theListRendersItsInnerBlocksOncePerPost() throws IOException {
        PostListRenderer list = new PostListRenderer();
        list.posts = List.of(TestBlocks.post(7, "post"), TestBlocks.post(8, "page"));
        // an inner block that reads the context (postId) and one that reads the current post, as post-title does
        BlockType reader =
                BlockType.builder("acme/reader").usesContext(List.of("postId")).build();
        BlockRenderer readerRenderer = new TestBlocks.Renderer(
                "acme/reader",
                false,
                c -> c.blockContext().path("postId").asText() + "/"
                        + ScopeAccess.current().currentPost().orElseThrow().id().value());
        Pipeline pipeline = new Pipeline(
                BlockRendersTest.typesWith(
                        List.of(BlockType.builder("acme/post-list").build(), reader),
                        Map.of("acme/post-list", list, "acme/reader", readerRenderer)),
                TestBlocks.filters(List.of(), List.of()));
        list.renders = new PipelineBlockRenders(pipeline);
        String out = ScopeAccess.run(() -> pipeline.doBlocks(
                "<!-- wp:acme/post-list --><!-- wp:acme/reader /--><!-- /wp:acme/post-list -->",
                TestBlocks.Context.of(1, "page")));
        assertThat(out).isEqualTo("<ul><li>7/7</li><li>8/8</li></ul>");
        // the README prints this renderer
        String readme = Files.readString(KnownDifferenceLabelsTest.README, StandardCharsets.UTF_8);
        assertThat(readme)
                .contains("renders.withLoopPost(post, () -> renders.renderInner(block, item))")
                .contains("public class PostListRenderer implements BlockRenderer");
    }

    @Test
    void theShortcodeJoinsTheContentChain() {
        TestChain chain = TestChain.builder().provider(new YearShortcode()).build();
        assertThat(chain.run("Since [year] -- or [year of=\"1999\"]")).isEqualTo("<p>Since 2026 &#8212; or 1999</p>\n");
    }

    @Test
    void theOutputFilterRunsForParagraphsOnly() {
        // @ForBlock("core/paragraph") as the container reads it: the filter is render_block_core/paragraph
        Pipeline.FilterSet filters = new Pipeline.FilterSet(
                List.of(), List.of(), List.of(), List.of(), Map.of("core/paragraph", List.of(new LeadParagraph())));
        Pipeline pipeline = new Pipeline(TestBlocks.types(), filters);
        String out = ScopeAccess.run(() -> pipeline.doBlocks(
                "<!-- wp:paragraph {\"lead\":true} --><p>First</p><!-- /wp:paragraph -->"
                        + "<!-- wp:paragraph --><p>Second</p><!-- /wp:paragraph -->"
                        + "<!-- wp:test/static {\"lead\":true} --><p>Static</p><!-- /wp:test/static -->",
                TestBlocks.Context.NONE));
        assertThat(out).isEqualTo("<p class=\"is-lead\">First</p><p>Second</p><p>Static</p>");
    }

    @Test
    void blockWrapperExample() throws IOException {
        // WordPress 7.1.3 (supports_render on a probe type with the same supports, the extra class "x") writes
        // the extra classes first, then align, className, the generated class and the colour classes
        ObjectNode supports = (ObjectNode)
                new ObjectMapper().readTree("{\"align\":true,\"color\":{\"text\":true,\"background\":true}}");
        BlockType type = BlockType.builder("acme/notice").supports(supports).build();
        NoticeRenderer renderer = new NoticeRenderer();
        renderer.wrapper = SupportsHarness.wrapperOver(List.of(type), SupportsHarness.coreWrapperSupports());
        Pipeline pipeline = SupportsHarness.pipelineWith(type, renderer);
        String markup =
                "<!-- wp:acme/notice {\"align\":\"wide\",\"className\":\"mine\",\"textColor\":\"vivid-red\"} /-->";
        String expected =
                "<div class=\"x alignwide mine wp-block-acme-notice has-text-color has-vivid-red-color\"></div>";
        assertThat(ScopeAccess.run(() -> pipeline.doBlocks(markup, SupportsHarness.NO_POST)))
                .isEqualTo(expected);
        // the README prints this call, this block and this output
        String readme = Files.readString(KnownDifferenceLabelsTest.README, StandardCharsets.UTF_8);
        assertThat(readme)
                .contains("wrapper.attributes(Map.of(\"class\", \"x\"))")
                .contains(markup)
                .contains(expected);
    }
}
