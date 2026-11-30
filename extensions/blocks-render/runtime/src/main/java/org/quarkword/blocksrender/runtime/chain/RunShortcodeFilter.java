package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.runtime.EmbedShortcode;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpshortcode.ShortcodeException;
import org.quarkword.lib.wpshortcode.ShortcodeRegistry;
import org.quarkword.lib.wpshortcode.Shortcodes;

/**
 * WordPress's {@code WP_Embed::run_shortcode} on {@code the_content}, priority 8: {@code do_shortcode} with only the
 * {@code [embed]} shortcode registered ({@link EmbedShortcode}) and shortcodes inside HTML tags left alone, before
 * wpautop. The rendered post is the current post while it runs (the oEmbed cache's post); its cache writes are
 * written with autoembed's, after {@link AutoEmbedFilter}.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 8 - 1)
public class RunShortcodeFilter implements ContentFilter {

    private static final Logger LOG = Logger.getLogger(RunShortcodeFilter.class);

    private final EmbedShortcode embed;
    private final Shortcodes shortcodes;

    @Inject
    public RunShortcodeFilter(EmbedShortcode embed) {
        this.embed = Objects.requireNonNull(embed, "embed");
        this.shortcodes = Shortcodes.builder(ShortcodeRegistry.builder()
                        .add("embed", (shortcode, context) -> this.embed.render(shortcode))
                        .build())
                .build();
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        try {
            return EmbedShortcode.inStep(ctx, () -> shortcodes.apply(html, true));
        } catch (ShortcodeException e) {
            LOG.warnf("run_shortcode skipped: %s; the content is passed on with its shortcodes", e.getMessage());
            return html;
        }
    }
}
