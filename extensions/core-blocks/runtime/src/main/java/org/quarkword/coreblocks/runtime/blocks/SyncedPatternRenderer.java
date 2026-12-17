package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/block}, a synced pattern, as WordPress's render callback writes it: the blocks of the {@code wp_block}
 * post its {@code ref} names, rendered in place of the block, with no wrapper.
 *
 * <ul>
 *   <li>A {@code ref} PHP calls empty (absent, {@code 0}, {@code "0"}, {@code ""}, false) writes nothing. Otherwise
 *       the post is read as WordPress's {@code get_post} reads a saved id: a number or a numeric text by its integer
 *       part ({@code "7.9"}, {@code " 7"} and {@code 7.9} name post 7), anything else, or an id below 1, names no
 *       post. A missing post, one the viewer may not read, and a post of another type write nothing.
 *   <li>The block is guarded by its {@code ref} for the request ({@link RenderScope#guarded}), before the status is
 *       checked: while a synced pattern is rendering, a {@code core/block} nested in it with the same {@code ref}
 *       writes nothing, so a pattern holding itself, or a ring of patterns, shows each once. The key is the
 *       post id the {@code ref} names ({@link PostContentRenderer#guardKey}: {@code 7}, {@code "7"}, {@code " 7"},
 *       {@code "07"}, {@code "7.0"} and {@code 7.9} are one key; WordPress's array key tells the texts apart, so
 *       there a pattern holding its own id spelled another way renders once more per spelling, blocks-render D11).
 *       The guarded copy writes {@code ""}; WordPress prints a "block rendering halted" message there only on a
 *       debug install that displays errors. Past the request's render budget (blocks-render D11) the pattern's
 *       blocks, a render started inside this one, give {@code ""}.
 *   <li>Only a published post without a password is shown: a draft, pending, scheduled, private (even to an
 *       administrator who may read it), trashed or protected synced pattern writes nothing.
 *   <li>The content is the post's stored content with its {@code [embed]} shortcodes expanded (no other shortcode),
 *       then {@code autoembed}, then the block-hooks pass for the post, then parsed. The parsed blocks replace the
 *       block's inner blocks (its own saved markup is dropped) and the block is rendered again, not dynamic, with the
 *       context available to it: the blocks render with the {@code pattern/overrides} context the block provides
 *       from its {@code content}. No {@code wpautop}, texturize or other content filter runs here.
 * </ul>
 */
@ApplicationScoped
public class SyncedPatternRenderer implements BlockRenderer {

    static final String NAME = "core/block";

    /** The guard kind of the request's seen synced-pattern refs. */
    static final String GUARD = "block";

    private final BlockRenders renders;
    private final RenderChains chains;

    @Inject
    public SyncedPatternRenderer(BlockRenders renders, RenderChains chains) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode ref = context.attributes().get("ref");
        if (!PhpValues.truthy(ref)) {
            return "";
        }
        RenderScope scope = renders.scope();
        Optional<PostSnapshot> post = post(scope, ref);
        if (post.isEmpty() || !post.get().type().equals("wp_block")) {
            return "";
        }
        Optional<String> key = PostContentRenderer.guardKey(ref);
        if (key.isEmpty()) {
            return "";
        }
        return scope.guarded(GUARD, key.get(), () -> content(context, post.get()))
                .orElse("");
    }

    /** The published post's blocks rendered in place of the block; {@code ""} for a post that is not shown. */
    private String content(BlockRenderContext context, PostSnapshot post) {
        if (!post.status().equals("publish") || !post.password().isEmpty()) {
            return "";
        }
        String content = chains.runEmbedShortcode(post.content());
        content = chains.autoembed(content);
        content = renders.applyBlockHooks(content, post);
        List<Block> blocks = renders.parseBlocks(content);
        Block self =
                context.block().map(BlockInstance::parsedBlock).orElseGet(() -> Block.of(NAME, context.attributes()));
        ObjectNode available =
                context.block().map(BlockInstance::availableContext).orElseGet(JsonNodeFactory.instance::objectNode);
        return renders.render(self.withInnerBlocks(blocks), available, false);
    }

    /**
     * The synced pattern a {@code core/block} saved with {@code ref} expands into when it renders now: the published
     * {@code wp_block} without a password that {@code ref} names (read as {@link #render} reads it), while no synced
     * pattern of the same {@code ref} is rendering; empty when the block would write nothing. WordPress's render puts
     * the pattern's blocks into the block it renders, where a navigation rendering its blocks a second time sees them.
     */
    static Optional<PostSnapshot> expands(JsonNode ref, RenderScope scope) {
        if (ref == null || !PhpValues.truthy(ref)) {
            return Optional.empty();
        }
        Optional<PostSnapshot> post = post(scope, ref);
        if (post.isEmpty()
                || !post.get().type().equals("wp_block")
                || !post.get().status().equals("publish")
                || !post.get().password().isEmpty()) {
            return Optional.empty();
        }
        Optional<String> key = PostContentRenderer.guardKey(ref);
        if (key.isEmpty() || scope.guarded(GUARD, key.get(), () -> Boolean.TRUE).isEmpty()) {
            return Optional.empty();
        }
        return post;
    }

    /**
     * WordPress's {@code get_post(ref)} for a {@code ref} PHP does not call empty: a number or a numeric text read as
     * PHP's {@code (int)}, the post of that id when it is above 0 and the viewer may read it; empty for anything else.
     */
    private static Optional<PostSnapshot> post(RenderScope scope, JsonNode ref) {
        boolean numeric =
                ref.isNumber() || (ref.isTextual() && org.quarkword.core.runtime.PhpValues.isNumeric(ref.textValue()));
        if (!numeric) {
            return Optional.empty();
        }
        long id = PhpValues.toLong(ref);
        return id > 0 ? scope.post(PostId.of(id)) : Optional.empty();
    }
}
