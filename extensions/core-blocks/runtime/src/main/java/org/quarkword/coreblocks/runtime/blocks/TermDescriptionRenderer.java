package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/term-description}, as WordPress's render callback writes it: {@code <div wrapper>description</div>}.
 *
 * <ul>
 *   <li>Inside a term template (a context {@code termId} and {@code taxonomy}): the term's description as stored,
 *       nothing when it is empty as PHP reads it ({@code ""} or {@code "0"}).
 *   <li>Otherwise, on a category, tag or taxonomy archive: WordPress's {@code term_description()} of the queried term,
 *       the stored description through the {@code term_description} filters ({@link RenderChains#termDescription}:
 *       {@code wptexturize}, {@code convert_chars}, {@code wpautop} and {@code shortcode_unautop}, with the content
 *       chain's registered shortcodes); nothing when that is empty as PHP reads it (a description of blanks gives nothing, one of
 *       {@code 0} gives {@code <p>0</p>}).
 *   <li>Neither path escapes the description: WordPress's save filters run kses on it for users without
 *       {@code unfiltered_html}.
 *   <li>The wrapper's extra classes: {@code has-text-align-<textAlign>} when the legacy {@code textAlign} is set, then
 *       {@code has-link-color} with a link colour.
 * </ul>
 */
@ApplicationScoped
public class TermDescriptionRenderer implements BlockRenderer {

    static final String NAME = "core/term-description";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Terms terms;
    private final RenderChains chains;

    @Inject
    public TermDescriptionRenderer(BlockRenders renders, BlockWrapper wrapper, Terms terms, RenderChains chains) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.chains = Objects.requireNonNull(chains, "chains");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        String description;
        if (TermReads.hasContextTerm(context)) {
            description = TermReads.contextTerm(context, scope, terms)
                    .map(TermSnapshot::description)
                    .orElse("");
        } else {
            Optional<TermSnapshot> term = TermReads.queried(scope, terms);
            description =
                    term.isEmpty() ? "" : chains.termDescription(term.get().description());
        }
        if (description.isEmpty() || description.equals("0")) {
            return "";
        }
        return "<div " + wrapper.attributes(Map.of("class", TermNameRenderer.classes(context.attributes()))) + ">"
                + description + "</div>";
    }
}
