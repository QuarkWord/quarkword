package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/post-author-name}, as WordPress's render callback writes it, for the author {@link PostAuthors} gives
 * (with the post type check): {@code <div wrapper>name</div>}, the stored display name as it is.
 *
 * <ul>
 *   <li>With a truthy {@code isLink} the name is inside {@code <a href="U" target="T"
 *       class="wp-block-post-author-name__link">}, {@code U} the escaped address of the author's posts and {@code T}
 *       the attribute-escaped {@code linkTarget}, even when that is empty.
 *   <li>The wrapper's extra classes: {@code has-text-align-<textAlign>} when the legacy attribute (which the type no
 *       longer declares) is set, then {@code has-link-color} when {@code style.elements.link.color.text} is set.
 * </ul>
 */
@ApplicationScoped
public class PostAuthorNameRenderer implements BlockRenderer {

    static final String NAME = "core/post-author-name";

    private final BlockWrapper wrapper;
    private final PostAuthors authors;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostAuthorNameRenderer(BlockWrapper wrapper, PostAuthors authors, LinkBuilder links) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.authors = Objects.requireNonNull(authors, "authors");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        Optional<PostAuthors.Author> found = authors.author(context, true);
        if (found.isEmpty()) {
            return "";
        }
        PostAuthors.Author author = found.get();
        ObjectNode attributes = context.attributes();
        String name = author.displayName();
        if (PhpValues.truthy(attributes.get("isLink"))) {
            name = "<a href=\"" + kses.escUrl(links.author(author.id())) + "\" target=\""
                    + Kses.escAttr(PhpValues.phpString(attributes.get("linkTarget")))
                    + "\" class=\"wp-block-post-author-name__link\">" + name + "</a>";
        }
        StringBuilder classes = new StringBuilder();
        JsonNode textAlign = attributes.get("textAlign");
        if (PostAuthorRenderer.isSet(textAlign)) {
            classes.append("has-text-align-").append(PhpValues.phpString(textAlign));
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            if (!classes.isEmpty()) {
                classes.append(' ');
            }
            classes.append("has-link-color");
        }
        return "<div " + wrapper.attributes(Map.of("class", classes.toString())) + ">" + name + "</div>";
    }
}
