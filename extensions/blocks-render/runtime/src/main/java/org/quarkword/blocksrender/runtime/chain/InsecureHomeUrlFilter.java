package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.InsecureHomeUrl;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code wp_replace_insecure_home_url} on {@code the_content}, priority 10 after
 * {@code prepend_attachment}: after a site's move to HTTPS, the {@code http://} copies of its home URL become
 * {@code https://} ({@link InsecureHomeUrl}).
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 4)
public class InsecureHomeUrlFilter implements ContentFilter {

    private final InsecureHomeUrl insecure;

    @Inject
    public InsecureHomeUrlFilter(InsecureHomeUrl insecure) {
        this.insecure = Objects.requireNonNull(insecure, "insecure");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        return insecure.replace(
                Objects.requireNonNull(html, "html"),
                Objects.requireNonNull(ctx, "ctx").site());
    }
}
