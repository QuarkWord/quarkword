package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * WordPress's {@code excerpt_remove_blocks}: the content's blocks reduced to what a generated excerpt may hold.
 * Content without a block delimiter is returned as it is. Otherwise each top-level block is kept when it is one of the
 * allowed leaves (free text, {@code core/freeform}, {@code core/heading}, {@code core/html}, {@code core/list},
 * {@code core/media-text}, {@code core/paragraph}, {@code core/preformatted}, {@code core/pullquote},
 * {@code core/quote}, {@code core/table}, {@code core/verse}) or wrappers ({@code core/columns}, {@code core/column},
 * {@code core/group}), and is not hidden ({@code metadata.blockVisibility} exactly {@code false}). A wrapper with inner
 * blocks contributes its inner blocks only, flattened recursively (hidden and disallowed ones skipped, an allowed block
 * with children of its own flattened too, nothing between them kept); any other allowed block with inner blocks is
 * kept whole only when every child is a leaf without children of its own, else dropped. Every kept block renders
 * through the {@link Pipeline}, so it consumes ids and enqueues its assets, and the pieces are joined without a
 * separator. The lists are WordPress's constants: there are no {@code excerpt_allowed_blocks} and
 * {@code excerpt_allowed_wrapper_blocks} filters. Content the parser refuses (nested beyond its depth, or more blocks
 * than it accepts) is returned as stored, with a warning.
 */
@ApplicationScoped
public class ExcerptBlocks {

    private static final Logger LOG = Logger.getLogger(ExcerptBlocks.class);

    /** The leaf blocks a generated excerpt may hold; free text (no name) is one too. */
    static final List<String> LEAVES = List.of(
            "core/freeform",
            "core/heading",
            "core/html",
            "core/list",
            "core/media-text",
            "core/paragraph",
            "core/preformatted",
            "core/pullquote",
            "core/quote",
            "core/table",
            "core/verse");

    /** The wrapper blocks whose inner blocks a generated excerpt may hold. */
    static final List<String> WRAPPERS = List.of("core/columns", "core/column", "core/group");

    private final Pipeline pipeline;
    private final Set<String> allowed;
    private final Set<String> wrappers;

    @Inject
    public ExcerptBlocks(Pipeline pipeline) {
        this(pipeline, List.of(), List.of());
    }

    /** With further allowed names and wrapper names, as WordPress's filters would add them. */
    ExcerptBlocks(Pipeline pipeline, Collection<String> moreAllowed, Collection<String> moreWrappers) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        Set<String> wrapperSet = new LinkedHashSet<>(WRAPPERS);
        wrapperSet.addAll(moreWrappers);
        Set<String> allowedSet = new LinkedHashSet<>(LEAVES);
        allowedSet.addAll(wrapperSet);
        allowedSet.addAll(moreAllowed);
        this.allowed = Set.copyOf(allowedSet);
        this.wrappers = Set.copyOf(wrapperSet);
    }

    /** The content with only the allowed blocks, rendered, for the scope's current post. */
    public String remove(String content) {
        Objects.requireNonNull(content, "content");
        if (!WpBlocks.hasBlocks(content)) {
            return content;
        }
        List<Block> blocks;
        try {
            blocks = ZeroChunks.normalise(WpBlocks.parse(content, pipeline.parseOptions()));
        } catch (BlockParseException e) {
            LOG.warnf(
                    "the block parser stopped in excerpt_remove_blocks (%s); the content is left as stored",
                    e.getMessage());
            return content;
        }
        return ScopeAccess.run(() -> {
            StringBuilder out = new StringBuilder();
            for (Block block : blocks) {
                if (hidden(block) || !isAllowed(block)) {
                    continue;
                }
                if (!block.innerBlocks().isEmpty()) {
                    if (wrappers.contains(block.name())) {
                        renderInner(block, out);
                        continue;
                    }
                    if (!leavesOnly(block)) {
                        continue;
                    }
                }
                out.append(pipeline.renderBlock(block));
            }
            return out.toString();
        });
    }

    private void renderInner(Block wrapper, StringBuilder out) {
        for (Block inner : wrapper.innerBlocks()) {
            if (hidden(inner) || !isAllowed(inner)) {
                continue;
            }
            if (inner.innerBlocks().isEmpty()) {
                out.append(pipeline.renderBlock(inner));
            } else {
                renderInner(inner, out);
            }
        }
    }

    /** Whether every inner block is a leaf (the unfiltered list) with no inner blocks of its own. */
    private static boolean leavesOnly(Block block) {
        for (Block inner : block.innerBlocks()) {
            if (!LEAVES.contains(inner.name()) || !inner.innerBlocks().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private boolean isAllowed(Block block) {
        return block.name() == null || allowed.contains(block.name());
    }

    private static boolean hidden(Block block) {
        JsonNode visibility = block.attributes().path("metadata").path("blockVisibility");
        return visibility.isBoolean() && !visibility.booleanValue();
    }
}
