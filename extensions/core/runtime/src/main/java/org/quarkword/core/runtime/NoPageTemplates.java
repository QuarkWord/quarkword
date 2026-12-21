package org.quarkword.core.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import org.quarkword.core.theme.PageTemplateCatalog;

/** Used when no theme module is installed: the synthetic theme offers no page template, to any post type. */
@DefaultBean
@ApplicationScoped
public class NoPageTemplates implements PageTemplateCatalog {

    @Override
    public Map<String, String> pageTemplates(String postType) {
        return Map.of();
    }
}
