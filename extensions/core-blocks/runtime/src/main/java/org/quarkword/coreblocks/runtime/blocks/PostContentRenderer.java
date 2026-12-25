package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-content}, as WordPress's render callback writes it: the post data's content
 * ({@link RenderChains#getTheContent()}) through the {@code the_content} filters, in {@code <tag wrapper>\u2026</tag>}.
 *
 * <ul>
 *   <li>Nothing is written without a context {@code postId}.
 *   <li>The block is guarded by its context {@code postId} for the request ({@link RenderScope#guarded}): while a
 *       post-content block for that id is rendering, a post-content block nested in it for the same id writes nothing,
 *       so a post holding the block shows its content once, with the inner block empty. Siblings render in full, and
 *       the content rendered by a plain {@code the_content} call is not guarded. The key is the post id PHP's
 *       {@code (int)} reads from the value ({@link #guardKey}: {@code 5}, {@code "5"} and {@code "05"} are one key;
 *       WordPress's array key tells {@code "05"} apart, blocks-render D11); an id that is a list or an object, on
 *       which WordPress stops the page, writes nothing.
 *   <li>The content is {@code get_the_content()} without a post ({@link RenderChains#getTheContent()}: the shown
 *       page of the post data's post, the more tag as the query that set it up decides it, or the global post's
 *       password form), with the page links ({@link RenderChains#linkPages()}) added when the global post's stored
 *       content holds a {@code core/nextpage} block. After a post loop nested in a loop item, the post data is the
 *       main query's current post, so the item shows that post's content, as WordPress does;
 *       then {@code ]]>} is written {@code ]]&gt;}, then the {@code the_content} filters run
 *       ({@link RenderChains#contentFilters}).
 *   <li>An empty result ({@code ""} or {@code "0"}, as PHP reads it), or no global post, writes nothing.
 *   <li>The tag is {@code tagName} lower-cased when that is {@code div}, {@code main}, {@code section} or
 *       {@code article} with its ASCII letters in any case, else {@code div}. The wrapper carries the class
 *       {@code entry-content} before the support classes.
 * </ul>
 */
@ApplicationScoped
public class PostContentRenderer implements BlockRenderer {

    static final String NAME = "core/post-content";

    /** The guard kind of the request's seen post-content ids. */
    static final String GUARD = "post-content";

    private static final Set<String> TAGS = Set.of("div", "main", "section", "article");

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;

    @Inject
    public PostContentRenderer(BlockRenders renders, RenderChains chains, BlockWrapper wrapper) {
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
        if (!PostReads.hasContextPostId(context)) {
            return "";
        }
        Optional<String> key = guardKey(context.blockContext().get("postId"));
        if (key.isEmpty()) {
            return "";
        }
        RenderScope scope = renders.scope();
        String content = scope.guarded(GUARD, key.get(), () -> content(scope)).orElse("");
        if (content.isEmpty() || content.equals("0")) {
            return "";
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", "entry-content");
        String tag = tag(context.attributes().get("tagName"));
        return "<" + tag + " " + wrapper.attributes(extra) + ">" + content + "</" + tag + ">";
    }

    /** The post data's content page, with its page links, through the {@code the_content} filters. */
    private String content(RenderScope scope) {
        Optional<PostSnapshot> global = PostReads.globalPost(scope);
        if (global.isEmpty()) {
            return "";
        }
        String content = chains.getTheContent();
        if (WpBlocks.hasBlock(global.get().content(), "core/nextpage")) {
            content += chains.linkPages();
        }
        return chains.contentFilters(content.replace("]]>", "]]&gt;"));
    }

    /**
     * The guard key of a context {@code postId} or a synced pattern's {@code ref}: the post id PHP reads from it with
     * its {@code (int)} cast, in decimal, so every spelling of one id is one key ({@code 7}, {@code "7"},
     * {@code " 7"}, {@code "07"}, {@code "7.0"}, {@code "+7"} and {@code 7.9} are all {@code 7}). WordPress keys its
     * guards by the value as a PHP array key, where those spellings are different keys, so content holding them
     * renders again once per spelling (blocks-render D11). Empty for a list or an object, which PHP refuses as a key.
     */
    static Optional<String> guardKey(JsonNode id) {
        if (id.isContainerNode()) {
            return Optional.empty();
        }
        return Optional.of(Long.toString(PhpValues.toLong(id)));
    }

    /** The wrapper's tag for {@code tagName}: one of the four allowed names in lower case, else {@code div}. */
    static String tag(JsonNode tagName) {
        if (tagName == null || !tagName.isTextual()) {
            return "div";
        }
        // PHP's strtolower changes the ASCII letters only
        String text = tagName.textValue();
        StringBuilder lower = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            lower.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return TAGS.contains(lower.toString()) ? lower.toString() : "div";
    }
}
