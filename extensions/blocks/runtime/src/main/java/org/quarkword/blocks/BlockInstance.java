package org.quarkword.blocks;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import org.quarkword.lib.wpblocks.Block;

/**
 * One block as a render pipeline sees it while it renders, WordPress's {@code WP_Block}: the parsed block, the
 * registered type (empty for free text and unregistered names), the prepared attributes, the context the block
 * receives and the context available to it, and its inner blocks and content. Renderers and block filters read it;
 * every node handed out is a copy.
 */
public interface BlockInstance {

    /** The block's name, {@code namespace/name}; empty for free text between blocks. */
    Optional<String> name();

    /** The registered type of the name; empty for free text and for a name nobody registered. */
    Optional<BlockType> type();

    /**
     * The attributes the renderer receives: the parsed ones validated against the type's schema (invalid values
     * dropped, nothing coerced) with the type's non-null defaults added, or the parsed ones unchanged for an
     * unregistered name. Prepared once, the first time they are read, and never recomputed; once a render has processed
     * the block's bindings (WordPress's {@code process_block_bindings}), the bound values are merged over them, so the
     * renderer and the output filters see the bound values while the parsed block keeps the saved ones. A copy per
     * call.
     */
    ObjectNode attributes();

    /** The context the block receives: the keys its type uses, taken from the available context; a copy per call. */
    ObjectNode context();

    /** Every context value the block's ancestors made available, used or not; a copy per call. */
    ObjectNode availableContext();

    /** The parsed block as the pipeline holds it now, with the changes of the data filters applied. */
    Block parsedBlock();

    /** The inner blocks as instances, in order; empty for a leaf. */
    List<BlockInstance> innerBlocks();

    /** The block's own saved HTML without the inner blocks' markup; {@code ""} when there is none. */
    String innerHtml();

    /** The saved HTML in chunks, with {@code null} where each inner block goes. */
    List<String> innerContent();

    /**
     * WordPress's {@code WP_Block::render()}: this instance rendered again as it is now prepared, dynamic, through the
     * render pipeline that made it, in the request's render scope. Each call renders anew (ids and counters advance).
     * Called from inside a render it re-enters the pipeline and takes a re-entry's share of the request's render depth
     * (see the blocks-render module). Only an instance a render pipeline hands out
     * (to a renderer or a block filter, or from the pipeline's render API) can render itself.
     *
     * @throws UnsupportedOperationException for an instance made outside a render pipeline
     */
    default String render() {
        return render(true);
    }

    /**
     * WordPress's {@code WP_Block::render(['dynamic' => dynamic])}: as {@link #render()}; with {@code dynamic} false
     * the renderer is not called and the saved markup is rendered with its inner blocks.
     *
     * @throws UnsupportedOperationException for an instance made outside a render pipeline
     */
    default String render(boolean dynamic) {
        throw new UnsupportedOperationException("this block instance was not made by a render pipeline");
    }
}
