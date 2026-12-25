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
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * {@code core/query}, the Query block's wrapper, as WordPress's render callback writes it. The wrapper is the saved
 * content (its inner blocks rendered). A Query is interactive when its prepared {@code enhancedPagination} is the
 * boolean {@code true} and its prepared {@code queryId} is set: a number, or a numeric text its type accepts, but not a
 * text such as {@code 1"><x}, which the type drops. An interactive Query queues the script module
 * {@code @wordpress/block-library/query/view} and gives the first tag of its content
 * {@code data-wp-interactive="core/query"}, {@code data-wp-router-region="query-<id>"}, {@code data-wp-context="{}"}
 * and {@code data-wp-key="<id>"}, the id as PHP prints it ({@code 7}, {@code 7.5}, {@code -0},
 * {@code 9.2233720368548E+18}, {@code INF}, a numeric text as it is), each replacing a value the tag has; content
 * without a tag comes back as it is. The directives are not processed on the server (README D33), so the router region
 * adds no {@code core/router} state and no router animation style.
 *
 * <p>A Query that is not interactive keeps the type's {@code wp-block-query} style handle out of the queue when no
 * earlier block queued it; {@link QueryStyleFilter} takes it out after the pipeline queued the type's handles, for the
 * blocks whose render asked for it. Whether a block inside turns the client navigation off is
 * {@link QueryEnhancedPagination}'s part.
 */
@ApplicationScoped
public class QueryRenderer implements BlockRenderer {

    static final String NAME = "core/query";

    static final String STYLE = "wp-block-query";

    /** The script module of an interactive Query. */
    static final String VIEW_MODULE = "@wordpress/block-library/query/view";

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
        boolean interactive = interactive(context.attributes());
        Set<BlockInstance> unstyled = scope.slot(Unstyled.class, Unstyled::new).blocks;
        context.block().ifPresent(block -> {
            // a mark an earlier render of this block left (one that failed before its filter ran) never carries over
            unstyled.remove(block);
            if (!interactive && !scope.assets().styles().contains(STYLE)) {
                unstyled.add(block);
            }
        });
        String content = context.content();
        if (!interactive) {
            return content;
        }
        scope.assets().enqueueScriptModule(VIEW_MODULE);
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        String id = PhpValues.phpString(context.attributes().get("queryId"));
        processor.setAttribute("data-wp-interactive", NAME);
        processor.setAttribute("data-wp-router-region", "query-" + id);
        processor.setAttribute("data-wp-context", "{}");
        processor.setAttribute("data-wp-key", id);
        return processor.getUpdatedHtml();
    }

    /**
     * {@code enhancedPagination} is the boolean {@code true} and {@code queryId} is set (PHP's {@code isset}); the
     * prepared attributes hold no list or object there, which counts as not set.
     */
    static boolean interactive(ObjectNode attributes) {
        JsonNode enhanced = attributes.get("enhancedPagination");
        JsonNode queryId = attributes.get("queryId");
        return enhanced != null
                && enhanced.isBoolean()
                && enhanced.booleanValue()
                && queryId != null
                && !queryId.isNull()
                && !queryId.isContainerNode();
    }
}
