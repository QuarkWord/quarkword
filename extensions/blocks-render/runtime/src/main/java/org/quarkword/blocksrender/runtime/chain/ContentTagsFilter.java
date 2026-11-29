package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.ContentTags;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code wp_filter_content_tags} on {@code the_content}, priority 12: the content's images get their
 * dimensions, srcset, sizes and loading attributes, its iframes their loading attribute ({@link ContentTags}), in the
 * {@code the_content} context.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 12 - 0)
public class ContentTagsFilter implements ContentFilter {

    private final ContentTags tags;

    @Inject
    public ContentTagsFilter(ContentTags tags) {
        this.tags = Objects.requireNonNull(tags, "tags");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        return tags.filter(html, "the_content", ctx);
    }
}
