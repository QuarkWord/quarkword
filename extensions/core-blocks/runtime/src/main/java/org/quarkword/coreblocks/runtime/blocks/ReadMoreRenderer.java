package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/read-more}, as WordPress's render callback writes it: a link to the post the context's {@code postId}
 * names, {@code <a wrapper href="P" target="T">text<span class="screen-reader-text">: title</span></a>}, the
 * wrapper attributes first.
 *
 * <ul>
 *   <li>Nothing is written without a context {@code postId}, or when that id names no post the viewer may read (a
 *       junk id, a draft, another author's private post, a post of another site).
 *   <li>{@code P} is the escaped permalink of the post and {@code T} the attribute-escaped {@code linkTarget}.
 *   <li>The text is {@code content} through {@code wp_kses_post} when it is not empty as PHP reads it, else
 *       {@code Read more}.
 *   <li>The title is the post's, with its {@code Protected: } or {@code Private: } prefix and the {@code the_title}
 *       filters ({@link RenderChains#title}), not escaped; an empty one is {@code untitled post <postId>}, the
 *       context's value as PHP prints it.
 *   <li>The wrapper's extra class is {@code is-justified-<justifyContent>} when that undeclared attribute is not
 *       empty as PHP reads it.
 * </ul>
 */
@ApplicationScoped
public class ReadMoreRenderer implements BlockRenderer {

    static final String NAME = "core/read-more";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public ReadMoreRenderer(BlockRenders renders, RenderChains chains, BlockWrapper wrapper, LinkBuilder links) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        if (!PostReads.hasContextPostId(context)) {
            return "";
        }
        Optional<PostSnapshot> post = PostReads.contextPost(context, renders.scope());
        if (post.isEmpty()) {
            return "";
        }
        String title = chains.title(post.get());
        if (title.isEmpty()) {
            title = "untitled post "
                    + PhpValues.phpString(context.blockContext().get("postId"));
        }
        ObjectNode attributes = context.attributes();
        JsonNode justify = attributes.get("justifyContent");
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", PhpValues.truthy(justify) ? "is-justified-" + PhpValues.phpString(justify) : "");
        JsonNode content = attributes.get("content");
        String text = PhpValues.truthy(content) ? kses.post(PhpValues.phpString(content)) : "Read more";
        return "<a " + wrapper.attributes(extra) + " href=\"" + kses.escUrl(links.post(post.get())) + "\" target=\""
                + Kses.escAttr(PhpValues.phpString(attributes.get("linkTarget"))) + "\">" + text
                + "<span class=\"screen-reader-text\">: " + title + "</span></a>";
    }
}
