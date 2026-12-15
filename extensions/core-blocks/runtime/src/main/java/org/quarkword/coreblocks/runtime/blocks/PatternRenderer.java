package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternRegistry;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;

/**
 * {@code core/pattern}, as WordPress's render callback writes it: the blocks of the registered pattern its {@code slug}
 * names, rendered in place of the block, with no wrapper.
 *
 * <ul>
 *   <li>A {@code slug} PHP calls empty ({@code ""}, {@code "0"}, or no text: the attribute schema drops any other
 *       type), or one naming no pattern of the {@link BlockPatternRegistry} (exactly, case and white space included),
 *       writes nothing. WordPress's core patterns and a theme's patterns are not registered before the theme engine
 *       reads them, so a slug naming one writes nothing.
 *   <li>The block is guarded by its slug for the request ({@link org.quarkword.blocksrender.RenderScope#guarded}):
 *       while a pattern is rendering, a pattern block nested in it with the same slug writes nothing, so a pattern
 *       holding itself, or a ring of patterns, shows each once. The guarded copy writes {@code ""}; WordPress prints
 *       a "block rendering halted" message for the pattern there only on a debug install that displays errors.
 *   <li>The content is the registered markup after the block-hooks pass the pattern registry runs when it reads a
 *       pattern ({@link BlockRenders#applyBlockHooksToPattern}), rendered with {@link BlockRenders#doBlocks}, then
 *       {@code autoembed} over the rendered markup. No shortcode, texturize or other content filter runs here.
 * </ul>
 */
@ApplicationScoped
public class PatternRenderer implements BlockRenderer {

    static final String NAME = "core/pattern";

    /** The guard kind of the request's seen pattern slugs. */
    static final String GUARD = "pattern";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockPatternRegistry patterns;

    @Inject
    public PatternRenderer(BlockRenders renders, RenderChains chains, BlockPatternRegistry patterns) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.patterns = Objects.requireNonNull(patterns, "patterns");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode slug = context.attributes().get("slug");
        if (slug == null || !slug.isTextual() || !PhpValues.truthy(slug)) {
            return "";
        }
        Optional<BlockPattern> pattern = patterns.find(slug.textValue());
        if (pattern.isEmpty()) {
            return "";
        }
        return renders.scope()
                .guarded(GUARD, slug.textValue(), () -> content(pattern.get()))
                .orElse("");
    }

    private String content(BlockPattern pattern) {
        String hooked = renders.applyBlockHooksToPattern(pattern.content());
        return chains.autoembed(renders.doBlocks(hooked));
    }
}
