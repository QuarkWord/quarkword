package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/footnotes}, as WordPress's render callback writes it: the {@code footnotes} meta of the post the
 * context's {@code postId} names, as an ordered list in the block's wrapper, {@code <ol <wrapper attributes>>}, and
 * per footnote
 * {@code <li id="<id>"><content> <a href="#<id>-link" aria-label="Jump to footnote reference <n>"><arrow></a></li>},
 * the id attribute-escaped, the content through {@code wp_kses_post} and the arrow U+21A9 U+FE0E ({@link #ARROW}).
 *
 * <p>Nothing is written when the context has no {@code postId} that names a post (an integer above 0 or a text
 * of ASCII digits, {@link PhpValues#positiveId}), when the post is not one the
 * request's viewer may read ({@code RenderScope.post}), when its password is required for this request (the visitor's
 * cookie, or a REST request's {@code password} parameter, did not give it), when the meta is empty or {@code "0"}, and
 * when it is not JSON holding a non-empty list or object (an object's values are taken in order). The JSON is read as
 * PHP's {@code json_decode} reads it, with the block parser's limits ({@link WpBlocks#decodeJson}).
 *
 * <p>Each entry is written as WordPress writes it, warnings included: a scalar id or content as PHP's string of it
 * ({@code 5}, {@code true} as {@code 1}, {@code null} as nothing, a float in PHP's form), an id that is a list or an
 * object as {@code Array}, and a missing key, or an entry that is a number, a boolean, null or a list, as nothing.
 * Entries on which WordPress stops the page (a text, or a content that is a list or an object) are skipped, and
 * {@code n} counts the footnotes written; with none left nothing is written.
 */
@ApplicationScoped
public class FootnotesRenderer implements BlockRenderer {

    static final String NAME = "core/footnotes";

    /** The back-reference arrow: U+21A9 with the text presentation selector U+FE0E. */
    static final String ARROW = "\u21A9\uFE0E";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;
    private final Kses kses = Kses.wordPress();

    @Inject
    public FootnotesRenderer(BlockRenders renders, RenderChains chains, BlockWrapper wrapper) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        long postId = PhpValues.positiveId(context.blockContext().get("postId"));
        if (postId <= 0) {
            return "";
        }
        Optional<PostSnapshot> post = renders.scope().post(PostId.of(postId));
        if (post.isEmpty() || chains.passwordRequired(post.get())) {
            return "";
        }
        String meta = post.get().metaText("footnotes").orElse("");
        if (meta.isEmpty() || meta.equals("0")) {
            return "";
        }
        Optional<JsonNode> decoded = WpBlocks.decodeJson(meta);
        if (decoded.isEmpty()
                || !decoded.get().isContainerNode()
                || decoded.get().isEmpty()) {
            return "";
        }
        String items = items(decoded.get(), kses);
        if (items.isEmpty()) {
            return "";
        }
        return "<ol " + wrapper.attributes() + ">" + items + "</ol>";
    }

    /** The list items of the decoded footnotes, a list or an object whose values are taken in order. */
    static String items(JsonNode footnotes, Kses kses) {
        StringBuilder out = new StringBuilder();
        int number = 0;
        for (JsonNode entry : footnotes) {
            if (entry.isTextual()) {
                // WordPress stops the page with a TypeError
                continue;
            }
            // a scalar entry, a list, or a missing key: WordPress warns and reads null
            JsonNode id = entry instanceof ObjectNode ? entry.get("id") : null;
            JsonNode content = entry instanceof ObjectNode ? entry.get("content") : null;
            if (content != null && content.isContainerNode()) {
                // WordPress stops the page with a TypeError
                continue;
            }
            number++;
            String anchor = Kses.escAttr(PhpValues.phpString(id));
            out.append("<li id=\"")
                    .append(anchor)
                    .append("\">")
                    .append(kses.post(PhpValues.phpString(content)))
                    .append(" <a href=\"#")
                    .append(anchor)
                    .append("-link\" aria-label=\"Jump to footnote reference ")
                    .append(number)
                    .append("\">")
                    .append(ARROW)
                    .append("</a></li>");
        }
        return out.toString();
    }
}
