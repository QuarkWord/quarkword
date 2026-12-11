package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/post-author-biography}, as WordPress's render callback writes it, for the author {@link PostAuthors}
 * gives (without a post type check): {@code <div wrapper>biography</div>}, the stored biography as it is, with no
 * paragraph or other display filter. Nothing is written when the biography is empty as PHP reads it ({@code ""} or
 * {@code "0"}). The wrapper's extra class is {@code has-text-align-<textAlign>} when the legacy attribute (which the
 * type does not declare) is not empty as PHP reads it.
 */
@ApplicationScoped
public class PostAuthorBiographyRenderer implements BlockRenderer {

    static final String NAME = "core/post-author-biography";

    private final BlockWrapper wrapper;
    private final PostAuthors authors;

    @Inject
    public PostAuthorBiographyRenderer(BlockWrapper wrapper, PostAuthors authors) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.authors = Objects.requireNonNull(authors, "authors");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        Optional<PostAuthors.Author> author = authors.author(context, false);
        String biography = author.map(PostAuthors.Author::biography).orElse("");
        if (biography.isEmpty() || biography.equals("0")) {
            return "";
        }
        JsonNode textAlign = context.attributes().get("textAlign");
        String classes = PhpValues.truthy(textAlign) ? "has-text-align-" + PhpValues.phpString(textAlign) : "";
        return "<div " + wrapper.attributes(Map.of("class", classes)) + ">" + biography + "</div>";
    }
}
