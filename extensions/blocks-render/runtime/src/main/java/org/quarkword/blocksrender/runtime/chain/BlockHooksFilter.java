package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.BlockHooks;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.BlockParseException;

/**
 * WordPress's {@code apply_block_hooks_to_content_from_post_object} on {@code the_content}, priority 8: the
 * content re-serialised with the hooked blocks in place ({@link BlockHooks}) for the post the context names, else
 * the render scope's current post, with the active stylesheet as the template-part theme. Content the parser refuses
 * (nested beyond its depth, or more blocks than it accepts; WordPress's parser has no such limits) is passed on as
 * stored, with a warning.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 8 - 0)
public class BlockHooksFilter implements ContentFilter {

    private static final Logger LOG = Logger.getLogger(BlockHooksFilter.class);

    private final BlockHooks hooks;
    private final ThemeSupports theme;

    @Inject
    public BlockHooksFilter(BlockTypeRegistry registry, ThemeSupports theme, BlocksRenderConfig config) {
        this(BlockHooks.of(registry).withMaxDepth(config.maxDepth()), theme);
    }

    /** The filter over a prepared pass, for callers outside the container. */
    public BlockHooksFilter(BlockHooks hooks, ThemeSupports theme) {
        this.hooks = Objects.requireNonNull(hooks, "hooks");
        this.theme = Objects.requireNonNull(theme, "theme");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(ctx, "ctx");
        return ScopeAccess.run(() -> {
            Optional<RenderPost> post =
                    ctx.post().or(() -> ScopeAccess.current().currentPost());
            try {
                return hooks.apply(html, post, theme.stylesheet());
            } catch (BlockParseException e) {
                LOG.warnf(
                        "the block parser stopped in the block-hooks pass (%s); the content is left as stored",
                        e.getMessage());
                return html;
            }
        });
    }
}
