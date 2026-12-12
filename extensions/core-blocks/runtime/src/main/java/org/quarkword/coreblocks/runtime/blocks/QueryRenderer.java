package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;

/**
 * {@code core/query}, the Query block's wrapper, as WordPress's render callback treats a Query that is not interactive:
 * the saved content (its inner blocks rendered) unchanged, and the type's {@code wp-block-query} style handle kept out
 * of the queue when no earlier block queued it. A Query is interactive when its prepared {@code enhancedPagination} is
 * {@code true} and it has a {@code queryId}; an interactive Query keeps the handle, and its directives, script module
 * and router state are not written yet (they come with the enhanced pagination).
 *
 * <p>The handle is taken out by {@link QueryStyleFilter}, which runs after the pipeline queued the type's handles, for
 * the blocks whose render asked for it.
 */
@ApplicationScoped
public class QueryRenderer implements BlockRenderer {

    static final String NAME = "core/query";

    static final String STYLE = "wp-block-query";

    /** The Query blocks of a request whose render keeps the style handle out, until their filter has run. */
    static final class Unstyled {
        final Set<BlockInstance> blocks = Collections.newSetFromMap(new IdentityHashMap<>());
    }

    private final BlockRenders renders;

    @Inject
    public QueryRenderer(BlockRenders renders) {
        this.renders = Objects.requireNonNull(renders, "renders");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        Set<BlockInstance> unstyled = scope.slot(Unstyled.class, Unstyled::new).blocks;
        context.block().ifPresent(block -> {
            // a mark an earlier render of this block left (one that failed before its filter ran) never carries over
            unstyled.remove(block);
            if (!interactive(context.attributes()) && !scope.assets().styles().contains(STYLE)) {
                unstyled.add(block);
            }
        });
        return context.content();
    }

    /** {@code enhancedPagination} is the boolean {@code true} and {@code queryId} is set (PHP's {@code isset}). */
    static boolean interactive(ObjectNode attributes) {
        JsonNode enhanced = attributes.get("enhancedPagination");
        JsonNode queryId = attributes.get("queryId");
        return enhanced != null
                && enhanced.isBoolean()
                && enhanced.booleanValue()
                && queryId != null
                && !queryId.isNull();
    }
}
