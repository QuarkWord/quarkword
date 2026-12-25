package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternProvider;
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
 *       writes nothing. The registry holds the core patterns (with the core data, while the theme supports
 *       {@code core-block-patterns}), the active theme's patterns (with the theme module) and the patterns of the
 *       application's {@link BlockPatternProvider} beans.
 *   <li>The block is guarded by its slug for the request ({@link org.quarkword.blocksrender.RenderScope#guarded}):
 *       while a pattern is rendering, a pattern block nested in it with the same slug writes nothing, so a pattern
 *       holding itself, or a ring of patterns, shows each once. The guarded copy writes {@code ""}; WordPress prints
 *       a "block rendering halted" message for the pattern there only on a debug install that displays errors.
 *   <li>The content is the registered markup after the block-hooks pass WordPress's pattern registry runs once when
 *       it reads a pattern ({@link BlockRenders#applyBlockHooksToPattern}), rendered with
 *       {@link BlockRenders#doBlocks}, then {@code autoembed} over the rendered markup. A core or theme pattern already
 *       had the pass when its source made its markup; a provider bean's pattern gets it here. No shortcode, texturize
 *       or other content filter runs here.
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

    /** The names the provider beans register, whose markup has not had the block-hooks pass when it is read. */
    private final Set<String> provided;

    @Inject
    public PatternRenderer(
            BlockRenders renders,
            RenderChains chains,
            BlockPatternRegistry patterns,
            @Any Instance<BlockPatternProvider> providers) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.patterns = Objects.requireNonNull(patterns, "patterns");
        Set<String> names = new HashSet<>();
        for (BlockPatternProvider provider : providers) {
            provider.patterns().forEach(pattern -> names.add(pattern.name()));
        }
        this.provided = Set.copyOf(names);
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
        String content = pattern.content();
        String hooked = provided.contains(pattern.name()) ? renders.applyBlockHooksToPattern(content) : content;
        return chains.autoembed(renders.doBlocks(hooked));
    }
}
