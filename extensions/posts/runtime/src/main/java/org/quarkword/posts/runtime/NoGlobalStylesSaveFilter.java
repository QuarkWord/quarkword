package org.quarkword.posts.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.posts.GlobalStylesSaveFilter;
import org.quarkword.posts.SaveFilters;

/** No module filters global styles: every content is saved as kses leaves it. */
@ApplicationScoped
@DefaultBean
public class NoGlobalStylesSaveFilter implements GlobalStylesSaveFilter {

    @Override
    public boolean present() {
        return false;
    }

    @Override
    public Optional<String> filter(String content, SaveFilters filters) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(filters, "filters");
        return Optional.of(content);
    }
}
