package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.Posts;

/**
 * {@code core/navigation}, as WordPress's render callback writes it: {@code <nav wrapper>inner</nav>}.
 *
 * <ul>
 *   <li>The blocks come from {@link NavigationSources}: a menu its {@code ref} names, its own inner blocks, or the
 *       fallback, which writes nothing to the database. A {@code ref} naming a published post of another type writes
 *       nothing at all; one naming no post writes the navigation with no blocks.
 *   <li>A navigation whose blocks hold a {@code core/navigation} at any depth writes nothing (WordPress's only
 *       nesting guard), so a menu naming itself and an inline navigation inside another stop there. For its own inner
 *       blocks, a navigation inside a synced pattern among them counts too
 *       ({@link NavigationSources#holdsNavigationOnceRendered}).
 *   <li>The posts the menu's post-type links and submenus name are read in one go before the blocks render, as
 *       WordPress primes them.
 *   <li>Its own inner blocks render once, as the block's own instances (WordPress renders them twice and keeps the
 *       second output, core-blocks D78; {@link SubmenuColors#noteDiscardedRender} keeps the trace of the discarded
 *       render it reads). Blocks read from a menu or made by the fallback render with the navigation's attributes as
 *       their only available context ({@link NavigationSources#context}), as WordPress gives them: no {@code postId}.
 *   <li>Each block's output that is not empty as PHP reads it is wrapped in
 *       {@code <li class="wp-block-navigation-item">} for {@code core/site-title}, {@code core/site-logo} and
 *       {@code core/social-links}. Outputs holding an {@code <li>} tag anywhere are grouped in
 *       {@code <ul wrapper>} lists, the wrapper with the class {@code wp-block-navigation__container} first: a list
 *       opens before such an output, closes before one without (an empty one included) and at the end.
 * </ul>
 */
@ApplicationScoped
public class NavigationRenderer implements BlockRenderer {

    static final String NAME = NavigationSources.NAVIGATION;

    private static final Set<String> LISTABLE = Set.of("core/site-title", "core/site-logo", "core/social-links");

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Posts posts;
    private final PostLookups lookups;

    @Inject
    public NavigationRenderer(BlockRenders renders, BlockWrapper wrapper, Posts posts, PostLookups lookups) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.lookups = Objects.requireNonNull(lookups, "lookups");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public boolean skipInnerBlocks() {
        return true;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        List<Block> own = context.block()
                .map(BlockInstance::parsedBlock)
                .map(Block::innerBlocks)
                .orElse(List.of());
        SubmenuColors.noteDiscardedRender(own, scope);
        ObjectNode attributes = NavigationSources.context(context.attributes());
        NavigationSources.Sources sources = NavigationSources.of(context, attributes, scope, renders, posts, lookups);
        if (sources instanceof NavigationSources.Nothing) {
            return "";
        }
        List<Block> blocks = List.of();
        boolean inline = false;
        if (sources instanceof NavigationSources.Blocks found) {
            blocks = found.blocks();
            inline = found.inline();
        }
        boolean nested = inline
                ? NavigationSources.holdsNavigationOnceRendered(blocks, scope, renders)
                : NavigationSources.holdsNavigation(blocks);
        if (nested) {
            return "";
        }
        Set<PostId> linked = NavigationSources.linkedPosts(blocks);
        if (!linked.isEmpty()) {
            scope.primePosts(linked);
        }
        String container = wrapper.attributes(Map.of("class", "wp-block-navigation__container"));
        String inner = inner(context, blocks, inline, attributes, container);
        return "<nav " + wrapper.attributes() + ">" + inner + "</nav>";
    }

    /** The blocks' outputs, the listable ones in items, grouped in container lists. */
    private String inner(
            BlockRenderContext context, List<Block> blocks, boolean inline, ObjectNode attributes, String container) {
        List<String> names = new ArrayList<>();
        List<String> outputs = new ArrayList<>();
        if (inline) {
            for (BlockInstance block :
                    context.block().map(BlockInstance::innerBlocks).orElse(List.of())) {
                names.add(block.parsedBlock().name());
                outputs.add(block.render());
            }
        } else {
            for (Block block : blocks) {
                names.add(block.name());
                outputs.add(renders.render(block, attributes, true));
            }
        }
        StringBuilder out = new StringBuilder();
        boolean open = false;
        for (int i = 0; i < outputs.size(); i++) {
            String output = outputs.get(i);
            String name = names.get(i);
            if (name != null && LISTABLE.contains(name) && !output.isEmpty() && !output.equals("0")) {
                output = "<li class=\"wp-block-navigation-item\">" + output + "</li>";
            }
            boolean item = new HtmlTagProcessor(output).nextTag("LI");
            if (item && !open) {
                out.append("<ul ").append(container).append('>');
                open = true;
            } else if (!item && open) {
                out.append("</ul>");
                open = false;
            }
            out.append(output);
        }
        if (open) {
            out.append("</ul>");
        }
        return out.toString();
    }
}
