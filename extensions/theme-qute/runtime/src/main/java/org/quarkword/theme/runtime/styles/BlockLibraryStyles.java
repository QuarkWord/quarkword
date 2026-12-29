package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.quarkword.blocksrender.BlockAssetHandles;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.theme.runtime.ThemeBlockStyles;

/**
 * The inline CSS of the current site's declared block styles that WordPress adds to {@code wp-block-library}: a
 * registered block style's CSS goes to its block type's generated style handle ({@link BlockAssetHandles#style}) when
 * that handle is registered when the block styles are placed (by WordPress's own styles; the active theme's declared
 * styles are enqueued later, so a theme style under that handle does not count), where the render pipeline adds it
 * when a block of the type renders; else to {@code wp-block-library}, which prints it on every page, whatever renders.
 * The block canvas and a block theme's Qute page print these after the library's own inline CSS in its
 * {@code wp-block-library-inline-css} element; a classic theme's page in the library's extra element.
 *
 * <p>Each call reads the current site's active theme ({@link ThemeBlockStyles#inlineStylesByBlock()}); nothing is
 * kept. Outside a request, and outside any render, there is no page: the list is empty.
 */
@ApplicationScoped
public class BlockLibraryStyles {

    @Inject
    BlockRenders renders;

    @Inject
    ThemeBlockStyles styles;

    @Inject
    StylePrinter printer;

    /**
     * The CSS added to {@code wp-block-library}, in the order WordPress's registry lists the styles: each declared
     * style's inline CSS whose block type's generated style handle is not registered. Empty outside a request.
     */
    public List<String> additions() {
        try {
            renders.scope();
        } catch (IllegalStateException e) {
            // outside a request and outside any render there is no page to print them on
            return List.of();
        }
        List<String> additions = new ArrayList<>();
        for (Map.Entry<String, List<String>> block :
                styles.inlineStylesByBlock().entrySet()) {
            if (!printer.registeredHandle(BlockAssetHandles.style(block.getKey()))) {
                additions.addAll(block.getValue());
            }
        }
        return List.copyOf(additions);
    }
}
