package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/latest-comments}, as WordPress's render callback writes it on a site without approved comments (QuarkWord
 * stores none): {@code <div wrapper attributes>No comments to show.</div>}. The wrapper's extra classes are, in this
 * order, {@code has-avatars} and {@code has-dates} for a truthy {@code displayAvatar} and {@code displayDate} (each on
 * by default, so a value the type drops keeps it on), {@code has-excerpts} unless the comment text is shown as
 * {@code none}, then {@code no-comments}. The comment text is {@code displayContent} ({@code excerpt} by default),
 * unless the older {@code displayExcerpt}, which the type does not declare, is set (not null): then it is
 * {@code excerpt} for a value PHP calls true and {@code none} for one it calls false. {@code commentsToShow} changes
 * nothing without comments; saved content is not written.
 */
@ApplicationScoped
public class LatestCommentsRenderer implements BlockRenderer {

    static final String NAME = "core/latest-comments";

    /** WordPress's text for a site without comments. */
    static final String NO_COMMENTS = "No comments to show.";

    private final BlockWrapper wrapper;

    @Inject
    public LatestCommentsRenderer(BlockWrapper wrapper) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        StringBuilder classes = new StringBuilder();
        if (PhpValues.truthy(attributes.get("displayAvatar"))) {
            classes.append("has-avatars ");
        }
        if (PhpValues.truthy(attributes.get("displayDate"))) {
            classes.append("has-dates ");
        }
        if (!showsNoText(attributes)) {
            classes.append("has-excerpts ");
        }
        classes.append("no-comments");
        return "<div " + wrapper.attributes(Map.of("class", classes.toString())) + ">" + NO_COMMENTS + "</div>";
    }

    /**
     * Whether the comment text is shown as {@code none}: by a set {@code displayExcerpt}, else by
     * {@code displayContent}.
     */
    private static boolean showsNoText(ObjectNode attributes) {
        JsonNode excerpt = attributes.get("displayExcerpt");
        if (PostAuthorRenderer.isSet(excerpt)) {
            return !PhpValues.truthy(excerpt);
        }
        JsonNode content = attributes.get("displayContent");
        return content != null && content.isTextual() && content.textValue().equals("none");
    }
}
