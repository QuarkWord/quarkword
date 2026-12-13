package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/term-count}, as WordPress's render callback writes it: {@code <div wrapper>count</div>} for the term
 * {@link TermReads} finds, nothing without one. The count is the term's stored number of published posts, in the
 * brackets {@code bracketType} names: {@code none} none, {@code square} {@code [n]}, {@code curly} {@code {n}},
 * {@code angle} {@code <n>} (written as is, as WordPress writes it), and round {@code (n)} for {@code round} and
 * anything else.
 */
@ApplicationScoped
public class TermCountRenderer implements BlockRenderer {

    static final String NAME = "core/term-count";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Terms terms;

    @Inject
    public TermCountRenderer(BlockRenders renders, BlockWrapper wrapper, Terms terms) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.terms = Objects.requireNonNull(terms, "terms");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        Optional<TermSnapshot> term = TermReads.term(context, renders.scope(), terms);
        if (term.isEmpty()) {
            return "";
        }
        return "<div " + wrapper.attributes() + ">"
                + brackets(context.attributes().get("bracketType"), term.get().count()) + "</div>";
    }

    /** {@code count} in the brackets {@code bracketType} names. */
    static String brackets(JsonNode bracketType, int count) {
        String type = bracketType != null && bracketType.isTextual() ? bracketType.textValue() : "";
        return switch (type) {
            case "none" -> Integer.toString(count);
            case "square" -> "[" + count + "]";
            case "curly" -> "{" + count + "}";
            case "angle" -> "<" + count + ">";
            default -> "(" + count + ")";
        };
    }
}
