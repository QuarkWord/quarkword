package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.InsecureHomeUrl;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code wp_replace_insecure_home_url} on {@code the_excerpt}, priority 10, last: after a site's move to
 * HTTPS, the {@code http://} copies of its home URL become {@code https://} ({@link InsecureHomeUrl}).
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 5)
public class ExcerptInsecureHomeUrlFilter implements ExcerptFilter {

    private final InsecureHomeUrl insecure;

    @Inject
    public ExcerptInsecureHomeUrlFilter(InsecureHomeUrl insecure) {
        this.insecure = Objects.requireNonNull(insecure, "insecure");
    }

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        return insecure.replace(
                Objects.requireNonNull(excerpt, "excerpt"),
                Objects.requireNonNull(ctx, "ctx").site());
    }
}
