package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code _wp_add_block_level_presets_class}: a block whose type supports {@code __experimentalSettings}
 * and whose {@code settings} attribute is not PHP-empty gets its presets class ({@link ParsedBlocks#presetsClass} of
 * the parsed block as the data filters left it) on the first tag of non-empty content.
 */
@ApplicationScoped
@Priority(SupportOrder.PRESETS_CLASS)
public class PresetsClassFilter implements BlockOutputFilter {

    private final TypeSupports supports = new TypeSupports();

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (content.isEmpty()) {
            return content;
        }
        JsonNode settings = parsed.attribute("settings");
        if (Supports.phpEmpty(settings)) {
            return content;
        }
        Optional<JsonNode> typeSupports = supports.of(block.type());
        if (typeSupports.isEmpty() || !Supports.hasSupport(typeSupports.get(), PresetsPreRender.FEATURE, false)) {
            return content;
        }
        String presetsClass = PresetsPreRender.presetsClass(scope, parsed);
        return Supports.firstTag(content, processor -> processor.addClass(presetsClass));
    }
}
