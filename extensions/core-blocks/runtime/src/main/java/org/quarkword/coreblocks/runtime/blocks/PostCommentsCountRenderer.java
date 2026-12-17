package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/post-comments-count}, as WordPress's render callback writes it for a post without comments:
 * {@code <div wrapper attributes>0</div>} when the block context sets {@code postId} (whatever its value, open or closed,
 * readable or not: the count of every post is {@code 0}, as QuarkWord stores no comments), else nothing. The wrapper's
 * extra class is {@code has-text-align-<textAlign>} when {@code textAlign} is set (not null), with PHP's string of the
 * value: a number in PHP's form, {@code true} as {@code 1}, {@code false} as nothing, and a list or an object as
 * {@code Array}, where WordPress warns. Saved content is not written.
 */
@ApplicationScoped
public class PostCommentsCountRenderer implements BlockRenderer {

    static final String NAME = "core/post-comments-count";

    private final BlockWrapper wrapper;

    @Inject
    public PostCommentsCountRenderer(BlockWrapper wrapper) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        if (!PostReads.hasContextPostId(context)) {
            return "";
        }
        JsonNode textAlign = context.attributes().get("textAlign");
        String classes = PostAuthorRenderer.isSet(textAlign) ? "has-text-align-" + PhpValues.phpString(textAlign) : "";
        return "<div " + wrapper.attributes(Map.of("class", classes)) + ">0</div>";
    }
}
