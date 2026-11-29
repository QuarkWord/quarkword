package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.BlockHooks;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code apply_block_hooks_to_content_from_post_object} on {@code the_content}, priority 8: the
 * content re-serialised with the hooked blocks in place ({@link BlockHooks}) for the post the context names, else
 * the render scope's current post, with the active stylesheet as the template-part theme.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 8 - 0)
public class BlockHooksFilter implements ContentFilter {

    private final BlockHooks hooks;
    private final ThemeSupports theme;

    @Inject
    public BlockHooksFilter(BlockTypeRegistry registry, ThemeSupports theme) {
        this(BlockHooks.of(registry), theme);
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
            return hooks.apply(html, post, theme.stylesheet());
        });
    }
}
