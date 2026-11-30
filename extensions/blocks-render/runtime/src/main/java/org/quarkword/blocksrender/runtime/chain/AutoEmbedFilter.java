package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.EmbedShortcode;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;

/**
 * WordPress's {@code WP_Embed::autoembed} on {@code the_content}, priority 8, after {@link RunShortcodeFilter}: URLs
 * alone on a line or in a paragraph become embeds ({@link EmbedShortcode#autoembed}); an unknown URL stays as written.
 * Then the oEmbed cache changes of both embed steps are written ({@link EmbedShortcode#flush}).
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 8 - 2)
public class AutoEmbedFilter implements ContentFilter {

    private final EmbedShortcode embed;

    @Inject
    public AutoEmbedFilter(EmbedShortcode embed) {
        this.embed = Objects.requireNonNull(embed, "embed");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        return EmbedShortcode.inStep(ctx, () -> {
            try {
                return embed.autoembed(html);
            } finally {
                // the cache writes of this render's run_shortcode and autoembed, in one write per post
                embed.flush();
            }
        });
    }
}
