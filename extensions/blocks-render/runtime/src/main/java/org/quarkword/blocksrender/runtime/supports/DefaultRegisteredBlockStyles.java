package org.quarkword.blocksrender.runtime.supports;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;

/**
 * The block style registry of an application without a theme module: no theme code or style partial registers a
 * block style, and WordPress never registers the styles a block type lists in its {@code block.json}, so no name is
 * registered. A theme module replaces it with the active theme's declared block styles and the styles its style
 * partials register.
 */
@ApplicationScoped
@DefaultBean
public class DefaultRegisteredBlockStyles implements RegisteredBlockStyles {

    @Override
    public boolean has(String blockName, String styleName) {
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(styleName, "styleName");
        return false;
    }
}
