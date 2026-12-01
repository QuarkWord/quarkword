package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.ContentTags;
import org.quarkword.blocksrender.runtime.SecureRendering;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code wp_filter_content_tags} on {@code the_excerpt}, priority 12: the excerpt's images and iframes are
 * filtered as the content's are ({@link ContentTags}), in the {@code the_excerpt} context, sharing the request's
 * lazy-loading count.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 12 - 0)
public class ExcerptContentTagsFilter implements ExcerptFilter {

    private final ContentTags tags;

    @Inject
    public ExcerptContentTagsFilter(ContentTags tags) {
        this.tags = Objects.requireNonNull(tags, "tags");
    }

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        SecureRendering.note(ctx);
        return tags.filter(excerpt, "the_excerpt", ctx);
    }
}
