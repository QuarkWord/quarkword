package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code convert_smilies} on {@code the_excerpt}, priority 10, after {@code wptexturize} (on
 * {@code the_content} it runs last, at 20): the same smilies as the content's, with the site's {@code use_smilies}
 * and {@code siteurl}.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 1)
public class ExcerptSmiliesFilter implements ExcerptFilter {

    private final SmiliesFilter smilies;

    @Inject
    public ExcerptSmiliesFilter(SmiliesFilter smilies) {
        this.smilies = Objects.requireNonNull(smilies, "smilies");
    }

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        return smilies.apply(Objects.requireNonNull(excerpt, "excerpt"), ctx);
    }
}
