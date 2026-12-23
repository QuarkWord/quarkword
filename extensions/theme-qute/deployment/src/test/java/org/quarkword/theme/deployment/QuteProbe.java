package org.quarkword.theme.deployment;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.quarkus.arc.Unremovable;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.blocksrender.runtime.LoadingOptimization;
import org.quarkword.core.RenderPost;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * The test block {@code qwprobe/content}, which a test theme's Qute template prints with
 * {@code {blocks:render('<!-- wp:qwprobe/content /-->')}}: the shown post's content through the content filters, as a
 * classic theme's loop prints {@code the_content()}, inside the request's render scope while the page's body renders.
 * A request with the {@code x-case: extras} header also adds inline CSS to the block library's handle, puts a block of
 * another library ({@code qw/box}, whose style carries inline CSS) before the content, and queues a style of its own
 * and the quote block's style while the footer is assembled ({@link FooterQueue}). With {@code x-case: logo} it first
 * prints, in a comment, the loading attributes an 800 by 600 image gets before the main loop
 * ({@code wp_get_attachment_image}) and the request's media count after. Its block type is registered by
 * {@link ContentType}.
 */
@ApplicationScoped
@Unremovable
public class QuteProbe implements BlockRenderer {

    /** The block's name. */
    static final String NAME = "qwprobe/content";

    /** The slot text printing the block. */
    static final String SLOT = "{blocks:render('<!-- wp:qwprobe/content /-->')}";

    static final String EXTRAS = "extras";

    /** The case printing a header image before the content. */
    static final String LOGO = "logo";

    /** The request header line asking for the extras. */
    static final String EXTRAS_HEADER = "x-case: extras\r\n";

    @Inject
    BlockRenders renders;

    @Inject
    RenderChains chains;

    @Inject
    CurrentVertxRequest current;

    @Inject
    LoadingOptimization loading;

    @Override
    public String blockName() {
        return NAME;
    }

    /** The shown post's content through the content filters, in the main loop; {@code ""} without a post. */
    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        String logo = "";
        if (LOGO.equals(wanted(current))) {
            // a header image before the main loop, as a classic theme's header prints its logo
            Map<String, String> size = new LinkedHashMap<>();
            size.put("width", "800");
            size.put("height", "600");
            logo = "<!-- logo " + loading.attributes("img", size, "wp_get_attachment_image", scope.inTheLoop()) + " "
                    + scope.contentMedia().count() + " -->\n";
        }
        boolean extras = EXTRAS.equals(wanted(current));
        if (extras) {
            scope.assets().addInlineStyle("wp-block-library", ".extra-lib{color:red}");
        }
        Optional<RenderPost> post = scope.currentPost();
        if (post.isEmpty()) {
            return logo;
        }
        if (extras) {
            scope.assets().addInlineStyle("qw-box-style", ".qw-box{color:blue}");
        }
        String content = (extras ? "<!-- wp:qw/box /-->" : "") + post.get().content();
        return logo + renders.withLoopPost(post.get(), () -> chains.contentFilters(content));
    }

    /** The request's {@code x-case} header; {@code null} without one. */
    static String wanted(CurrentVertxRequest current) {
        return current.getCurrent() == null
                ? null
                : current.getCurrent().request().getHeader("x-case");
    }

    /** The {@code qwprobe/content} block type. */
    @ApplicationScoped
    public static class ContentType implements BlockTypeProvider {

        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder(NAME)
                    .attributes(JsonNodeFactory.instance.objectNode())
                    .build());
        }
    }

    /** The {@code qw/box} block type, with the style of its own library. */
    @ApplicationScoped
    public static class BoxType implements BlockTypeProvider {

        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("qw/box")
                    .attributes(JsonNodeFactory.instance.objectNode())
                    .styleHandles(List.of("qw-box-style"))
                    .build());
        }
    }

    /** The {@code qw/box} block's markup. */
    @ApplicationScoped
    public static class BoxRenderer implements BlockRenderer {

        @Override
        public String blockName() {
            return "qw/box";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<div class=\"qw-box\">box</div>";
        }
    }

    /** The registrations of the box's style and of the style the footer queues. */
    @ApplicationScoped
    public static class ProbeStyles implements StyleSource {

        @Override
        public Optional<RegisteredStyle> style(String handle, String siteUrl) {
            String src = switch (handle) {
                case "qw-box-style" -> "/wp-content/qw-box.css";
                case "qw-late" -> "/wp-content/qw-late.css";
                default -> null;
            };
            if (src == null) {
                return Optional.empty();
            }
            return Optional.of(new RegisteredStyle(
                    handle,
                    Optional.of(siteUrl + src),
                    List.of(),
                    Optional.of(handle.equals("qw-late") ? "4" : "3"),
                    "all",
                    Optional.empty()));
        }
    }

    /** At {@code wp_footer} priority 5, for the extras case: a style of its own, with inline CSS, then the quote's. */
    @ApplicationScoped
    public static class FooterQueue implements FooterContributor {

        @Inject
        BlockRenders renders;

        @Inject
        CurrentVertxRequest current;

        @Override
        public PagePosition position(PageContext page) {
            return new PagePosition(5, 0);
        }

        @Override
        public String footer(PageContext page) {
            if (EXTRAS.equals(wanted(current))) {
                RenderScope scope = renders.scope();
                scope.assets().addInlineStyle("qw-late", ".qw-late{color:green}");
                scope.assets().enqueueStyle("qw-late");
                scope.assets().enqueueStyle("wp-block-quote");
            }
            return "";
        }
    }
}
