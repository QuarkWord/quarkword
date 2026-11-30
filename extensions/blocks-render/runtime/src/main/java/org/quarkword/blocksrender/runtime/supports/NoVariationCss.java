package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocksrender.supports.BlockStyleVariationCss;

/**
 * The shipped {@link BlockStyleVariationCss}: no stylesheet for any variation, since rendering theme.json
 * stylesheets belongs to the theme-styles module that replaces this bean. A block whose class names a styled
 * variation still takes its instance number, so the request's later unique ids are WordPress's, but gets no instance
 * class (see the module README).
 */
@ApplicationScoped
@DefaultBean
public class NoVariationCss implements BlockStyleVariationCss {

    @Override
    public String css(
            String blockName,
            String instance,
            JsonNode variation,
            JsonNode elements,
            JsonNode blocks,
            JsonNode viewport) {
        return "";
    }
}
