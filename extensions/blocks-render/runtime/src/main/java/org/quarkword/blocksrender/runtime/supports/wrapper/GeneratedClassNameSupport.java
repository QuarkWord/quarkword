package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.blocksrender.supports.WrapperSupport;

/**
 * WordPress's {@code generated-classname} support (on by default, off with {@code supports.className: false}): the
 * class {@code wp-block-} followed by the block name with every {@code /} turned into {@code -} and a leading
 * {@code core-} removed, so {@code core/group} gives {@code wp-block-group} and {@code core-embed/youtube} gives
 * {@code wp-block-embed-youtube}. There is no {@code block_default_classname} filter.
 */
@ApplicationScoped
@Priority(900)
public class GeneratedClassNameSupport implements WrapperSupport {

    private static final String PREFIX = "wp-block-";
    private static final String CORE = "core-";

    @Override
    public String name() {
        return "generated-classname";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        if (!Supports.hasSupport(Optional.of(type), List.of("className"), true)) {
            return Map.of();
        }
        return Map.of("class", defaultClassName(type.name()));
    }

    /** WordPress's {@code wp_get_block_default_classname(block_name)}. */
    public static String defaultClassName(String blockName) {
        Objects.requireNonNull(blockName, "blockName");
        String name = blockName.replace('/', '-');
        if (name.startsWith(CORE)) {
            name = name.substring(CORE.length());
        }
        return PREFIX + name;
    }
}
