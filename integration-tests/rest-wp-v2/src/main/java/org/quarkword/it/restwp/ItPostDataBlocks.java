package org.quarkword.it.restwp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.properties.IfBuildProperty;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.core.PostId;

/**
 * Two blocks that show the post data a REST answer's posts render with:
 * <ul>
 *   <li>{@code qw-it/post-data} writes {@code [[PD}, {@code get_the_content()} without a post, then {@code PD]]};
 *   <li>{@code qw-it/loop} is a custom post loop of one item, the post its integer attribute {@code post} names, set up
 *       as a secondary query's item, followed by {@code wp_reset_postdata()}, as a custom Query block's post-template
 *       runs it; it writes nothing.
 * </ul>
 *
 * They exist only in an application built with {@code qw-it.post-data-blocks=true} ({@link #PROFILE}), so the REST
 * parity comparison's block-type listings stay WordPress's.
 */
public final class ItPostDataBlocks {

    /** The build property that turns the blocks on. */
    public static final String PROFILE = "qw-it.post-data-blocks";

    static final String POST_DATA = "qw-it/post-data";

    static final String LOOP = "qw-it/loop";

    private ItPostDataBlocks() {}

    /** The two block types. */
    @ApplicationScoped
    @IfBuildProperty(name = PROFILE, stringValue = "true")
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            ObjectNode attributes = JsonNodeFactory.instance.objectNode();
            attributes.putObject("post").put("type", "integer");
            return List.of(
                    BlockType.builder(POST_DATA).title("Post data").build(),
                    BlockType.builder(LOOP).title("Loop").attributes(attributes).build());
        }
    }

    /** {@code qw-it/post-data}. */
    @ApplicationScoped
    @IfBuildProperty(name = PROFILE, stringValue = "true")
    public static class PostData implements BlockRenderer {

        @Inject
        RenderChains chains;

        @Override
        public String blockName() {
            return POST_DATA;
        }

        @Override
        public String render(BlockRenderContext context) {
            return "[[PD" + chains.getTheContent() + "PD]]";
        }
    }

    /** {@code qw-it/loop}. */
    @ApplicationScoped
    @IfBuildProperty(name = PROFILE, stringValue = "true")
    public static class Loop implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return LOOP;
        }

        @Override
        public String render(BlockRenderContext context) {
            JsonNode id = context.attributes().get("post");
            if (id == null || !id.canConvertToLong() || id.asLong() <= 0) {
                return "";
            }
            renders.scope()
                    .post(PostId.of(id.asLong()))
                    .ifPresent(post -> renders.withLoopPost(
                            post.renderPost(),
                            LoopItem.secondary(renders.scope().inTheLoop()),
                            () -> ""));
            renders.resetPostData();
            return "";
        }
    }
}
