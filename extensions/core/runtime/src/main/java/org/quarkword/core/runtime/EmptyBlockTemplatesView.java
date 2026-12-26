package org.quarkword.core.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.theme.BlockTemplatesView;

/** The block templates when no theme module lists them: none. */
@ApplicationScoped
@DefaultBean
public class EmptyBlockTemplatesView implements BlockTemplatesView {

    /** No template. */
    @Override
    public List<TemplateView> templates(String type) {
        Objects.requireNonNull(type, "type");
        return List.of();
    }

    /** No template. */
    @Override
    public Optional<TemplateView> template(String id, String type) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        return Optional.empty();
    }
}
