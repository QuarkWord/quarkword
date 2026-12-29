package org.quarkword.theme.runtime.styles;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.supports.SupportOrder;
import org.quarkword.lib.wpblocks.Block;

/**
 * Queues {@code block-style-variation-styles} when a block style variation instance registers it on a page whose
 * {@code wp_enqueue_scripts} has already run. WordPress queues the handle at that hook's priority 1, before anything
 * registers it; when an instance later registers it (its first inline CSS), the handle joins the queue at that moment,
 * before the block's own styles. So on a classic theme's page and on a block theme's page printed by a Qute template,
 * once the shell printed its head, the content's first instance queues it: the classic hoist prints it at the end of
 * the head with the other late styles, the footer's late styles print it on the Qute page. On a block canvas the
 * blocks render before that hook, and the head's queue places the handle at priority 1 ({@link PageStyleQueue}); an
 * isolated render, with no page, never queues it.
 *
 * <p>It runs with the variation styles' own priority, right after them: beans of one priority run in the order of
 * their fully qualified class names ({@code Filters.ordered}), and blocks-render's package
 * ({@code org.quarkword.blocksrender}) sorts before the theme module's ({@code org.quarkword.theme}). So the handle is
 * queued before the blocks' custom CSS of the same block.
 */
@ApplicationScoped
@Priority(SupportOrder.DATA_VARIATION)
public class VariationStylesQueue implements BlockDataFilter {

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        if (scope == null || !PrintedStyles.of(scope).enqueueScriptsHasRun()) {
            return parsed;
        }
        AssetCollector assets = scope.assets();
        String handle = GlobalStylesSource.VARIATION_STYLES;
        if (!assets.inlineStyles(handle).isEmpty() && !assets.styles().contains(handle)) {
            assets.enqueueStyle(handle);
        }
        return parsed;
    }
}
