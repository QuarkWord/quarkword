package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.TemplatePartFiles;

/** The template part files while no theme engine provides them: no theme has any. */
@DefaultBean
@ApplicationScoped
public class NoTemplatePartFiles implements TemplatePartFiles {

    @Override
    public Optional<FilePart> find(String theme, String slug) {
        Objects.requireNonNull(theme, "theme");
        Objects.requireNonNull(slug, "slug");
        return Optional.empty();
    }
}
