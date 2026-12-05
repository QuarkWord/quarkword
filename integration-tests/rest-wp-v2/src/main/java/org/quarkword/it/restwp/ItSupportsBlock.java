package org.quarkword.it.restwp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * The block type {@code qw-render/box} of the REST parity comparison and its renderer: a dynamic block with wrapper
 * and render-time supports (align, anchor, aria label, colours with links, font size, border, spacing, minimum
 * height, shadow, layout, sticky position, background image, custom CSS and visibility), rendered as
 * {@code <div WRAPPER>message</div>} with the wrapper attributes of {@link BlockWrapper} and the message escaped as
 * HTML. The WordPress side registers the same type, its callback writing {@code get_block_wrapper_attributes()},
 * when a scenario turns on the must-use plugin's {@code qw_parity_supports_block} switch through an option setup step.
 */
@ApplicationScoped
public class ItSupportsBlock implements BlockTypeProvider, BlockRenderer {

    static final String NAME = "qw-render/box";

    /** The type's supports, as the must-use plugin registers them. */
    static final String SUPPORTS = "{\"align\":true,\"anchor\":true,\"ariaLabel\":true,"
            + "\"color\":{\"text\":true,\"background\":true,\"gradients\":true,\"link\":true},"
            + "\"typography\":{\"fontSize\":true},"
            + "\"__experimentalBorder\":{\"color\":true,\"radius\":true,\"style\":true,\"width\":true},"
            + "\"spacing\":{\"padding\":true,\"margin\":true,\"blockGap\":true},\"dimensions\":{\"minHeight\":true},"
            + "\"shadow\":true,\"layout\":true,\"position\":{\"sticky\":true},\"background\":{\"backgroundImage\":true}}";

    @Inject
    BlockWrapper wrapper;

    @Override
    public List<BlockType> blockTypes() {
        ObjectNode attributes = JsonNodeFactory.instance.objectNode();
        attributes.putObject("message").put("type", "string").put("default", "");
        return List.of(BlockType.builder(NAME)
                .apiVersion(3)
                .title("Box")
                .category("design")
                .attributes(attributes)
                .supports(supports())
                .build());
    }

    private static ObjectNode supports() {
        try {
            return (ObjectNode) new ObjectMapper().readTree(SUPPORTS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode message = context.attributes().get("message");
        return "<div " + wrapper.attributes() + ">"
                + ItNoticeBlock.escape(message == null || message.isNull() ? "" : message.asText()) + "</div>";
    }
}
