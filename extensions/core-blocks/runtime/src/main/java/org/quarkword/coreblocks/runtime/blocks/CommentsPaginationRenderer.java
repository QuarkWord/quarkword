package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/comments-pagination}, the container of the comment page links, as WordPress's render callback writes it:
 * {@code ""} when its content (its saved markup with its inner blocks rendered) is empty in PHP's sense after its
 * {@code trim} (nothing, or {@code 0}), or when the global post's password is required for this request; else
 * {@code <nav wrapper attributes>content</nav>}. The wrapper gets the class {@code has-link-color} when the block has a
 * link text colour ({@code style.elements.link.color.text}), and {@code aria-label="Comments pagination"}.
 *
 * <p>Its links write nothing (no comment page exists, {@link CommentBlocksRenderer}), so only other content shows: a
 * paragraph or text saved inside it renders in the {@code nav}, on any page, as in WordPress. Inside a
 * {@code core/comments} it is never rendered.
 */
@ApplicationScoped
public class CommentsPaginationRenderer implements BlockRenderer {

    static final String NAME = "core/comments-pagination";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;

    @Inject
    public CommentsPaginationRenderer(BlockRenders renders, RenderChains chains, BlockWrapper wrapper) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        String trimmed = PhpValues.trim(content);
        if (trimmed.isEmpty() || trimmed.equals("0")) {
            return "";
        }
        Optional<PostSnapshot> global = PostReads.globalPost(renders.scope());
        if (global.isPresent() && chains.passwordRequired(global.get())) {
            return "";
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("aria-label", "Comments pagination");
        extra.put("class", PostTitleRenderer.linkColour(context.attributes().get("style")) ? "has-link-color" : "");
        return "<nav " + wrapper.attributes(extra) + ">" + content + "</nav>";
    }
}
