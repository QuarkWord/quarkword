package org.quarkword.core.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.theme.BlockTemplatesView;

/**
 * The block templates when no theme module lists them: none, as WordPress answers for a theme without templates on a
 * site without stored ones.
 */
@ApplicationScoped
@DefaultBean
public class EmptyBlockTemplatesView implements BlockTemplatesView {

    /** No template. */
    @Override
    public List<TemplateView> templates(String type, TemplateQuery query) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(query, "query");
        return List.of();
    }

    /** No template. */
    @Override
    public Optional<TemplateView> template(String id, String type, boolean fileOnly) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        return Optional.empty();
    }

    /** No template. */
    @Override
    public Optional<TemplateView> lookup(String slug, boolean isCustom, Optional<String> templatePrefix) {
        Objects.requireNonNull(slug, "slug");
        Objects.requireNonNull(templatePrefix, "templatePrefix");
        return Optional.empty();
    }

    /** No template. */
    @Override
    public Optional<TemplateView> fromPost(PostId post, String type) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(type, "type");
        return Optional.empty();
    }
}
