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
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-title}, as WordPress's render callback writes it: {@code <tag wrapper>title</tag>}.
 *
 * <ul>
 *   <li>Nothing is written without a context {@code postId}, when that id names no post the viewer may read (a junk
 *       id, a draft, another author's private post, a post of another site), without a global post, or when the
 *       title is {@code ""} or {@code "0"} (empty as PHP reads it).
 *   <li>The text is the global post's title ({@link PostReads#globalPost}), with its {@code Protected: } or
 *       {@code Private: } prefix and the {@code the_title} filters ({@link RenderChains#title}), not escaped: stored
 *       markup is printed.
 *   <li>The tag is {@code p} for the JSON integer {@code level} 0, {@code h1} to {@code h6} for a level PHP's
 *       {@code (int)} reads as 1 to 6 ({@code "3"}, {@code 2.5}), and {@code h2} for anything else.
 *   <li>With a truthy {@code isLink} the text is wrapped as {@code <a href="P" target="T" R>…</a>}: {@code P} the
 *       escaped permalink of the context post, {@code T} the attribute-escaped {@code linkTarget}, and {@code R}
 *       {@code rel="…"} (attribute-escaped) when {@code rel} is not empty as PHP reads it, else nothing, which leaves
 *       a space before {@code >}.
 *   <li>The wrapper's extra classes are {@code has-text-align-<textAlign>} for the legacy attribute that the type no
 *       longer declares, and {@code has-link-color} when {@code style.elements.link.color.text} is set.
 * </ul>
 */
@ApplicationScoped
public class PostTitleRenderer implements BlockRenderer {

    static final String NAME = "core/post-title";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostTitleRenderer(BlockRenders renders, RenderChains chains, BlockWrapper wrapper, LinkBuilder links) {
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
        RenderScope scope = renders.scope();
        Optional<PostSnapshot> linked = PostReads.contextPost(context, scope);
        if (linked.isEmpty()) {
            return "";
        }
        Optional<PostSnapshot> global = PostReads.globalPost(scope);
        if (global.isEmpty()) {
            return "";
        }
        String title = chains.title(global.get());
        if (title.isEmpty() || title.equals("0")) {
            return "";
        }
        ObjectNode attributes = context.attributes();
        if (PhpValues.truthy(attributes.get("isLink"))) {
            JsonNode rel = attributes.get("rel");
            title = "<a href=\"" + kses.escUrl(links.post(linked.get())) + "\" target=\""
                    + Kses.escAttr(PhpValues.phpString(attributes.get("linkTarget"))) + "\" "
                    + (PhpValues.truthy(rel) ? "rel=\"" + Kses.escAttr(PhpValues.phpString(rel)) + "\"" : "")
                    + ">" + title + "</a>";
        }
        StringBuilder classes = new StringBuilder();
        JsonNode textAlign = attributes.get("textAlign");
        if (textAlign != null && !textAlign.isNull()) {
            classes.append("has-text-align-").append(PhpValues.phpString(textAlign));
        }
        if (linkColour(attributes.get("style"))) {
            if (!classes.isEmpty()) {
                classes.append(' ');
            }
            classes.append("has-link-color");
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        String tag = tag(attributes.get("level"));
        return "<" + tag + " " + wrapper.attributes(extra) + ">" + title + "</" + tag + ">";
    }

    /**
     * The title's tag for a prepared {@code level}: {@code p} for the integer 0, {@code h<n>} when PHP's {@code (int)}
     * of the level is 1 to 6, else the default {@code h2}, where WordPress writes the tag it gets ({@code h7},
     * {@code h-1}, {@code h0} for {@code "0"} or {@code 0.0}).
     */
    static String tag(JsonNode level) {
        if (PhpValues.isInt(level) && level.longValue() == 0) {
            return "p";
        }
        long n = level == null ? 0 : PhpValues.toLong(level);
        return n >= 1 && n <= 6 ? "h" + n : "h2";
    }

    /** PHP's {@code isset($style['elements']['link']['color']['text'])} over the prepared {@code style}. */
    static boolean linkColour(JsonNode style) {
        JsonNode node = style;
        for (String key : new String[] {"elements", "link", "color", "text"}) {
            if (node == null || !node.isObject()) {
                return false;
            }
            node = node.get(key);
        }
        return node != null && !node.isNull();
    }
}
