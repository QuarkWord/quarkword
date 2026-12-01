package org.quarkword.front.deployment;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * A {@code render_block} filter of the render test, standing in for a plugin that stores block-support CSS: a block
 * whose output holds {@code store-me} stores {@code .wp-elements-1 a{color:#f00}} in the {@code block-supports} store
 * and {@code .my-x{color:blue}} in the {@code my-store} store, and adds the bare support style
 * {@code .direct{color:green}} at priority 10.
 */
@ApplicationScoped
public class StoringOutputFilter implements BlockOutputFilter {

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (!content.contains("store-me")) {
            return content;
        }
        StyleEngine.stylesheetFromCssRules(
                List.of(CssRuleEntry.of(".wp-elements-1 a", Map.of("color", "#f00"))),
                StylesheetOptions.defaults().withContext(scope.styleStores(), "block-supports"));
        StyleEngine.stylesheetFromCssRules(
                List.of(CssRuleEntry.of(".my-x", Map.of("color", "blue"))),
                StylesheetOptions.defaults().withContext(scope.styleStores(), "my-store"));
        scope.assets().addSupportStyle(".direct{color:green}", 10);
        return content;
    }
}
