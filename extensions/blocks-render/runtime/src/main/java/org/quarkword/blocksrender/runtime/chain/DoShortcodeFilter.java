package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.CoreShortcodes;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.ShortcodeRendering;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpshortcode.ShortcodeException;
import org.quarkword.lib.wpshortcode.Shortcodes;

/**
 * WordPress's {@code do_shortcode} on {@code the_content}, priority 11: every registered shortcode expanded, in
 * attributes too (re-filtered as attribute values), never inside comments or CDATA; {@code [embed]} becomes nothing
 * here, as in WordPress. The handlers see the rendered post as the current post (the gallery's default parent) and
 * the step's render context ({@link ShortcodeRendering}).
 * Shortcode output is neither texturized nor wrapped in paragraphs, which ran before. When
 * handlers nest their expansions beyond the library's depth (WordPress has no limit), the content is passed on as it
 * arrived, with a warning.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 11 - 1)
public class DoShortcodeFilter implements ContentFilter {

    private static final Logger LOG = Logger.getLogger(DoShortcodeFilter.class);

    private final Shortcodes shortcodes;

    @Inject
    public DoShortcodeFilter(CoreShortcodes shortcodes) {
        this.shortcodes = Objects.requireNonNull(shortcodes, "shortcodes").shortcodes();
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        try {
            return ScopeAccess.run(() -> ShortcodeRendering.with(ctx, () -> {
                if (ctx.post().isEmpty()) {
                    return shortcodes.apply(html);
                }
                RenderScope scope = ScopeAccess.current();
                return scope.withPost(ctx.post(), () -> shortcodes.apply(html));
            }));
        } catch (ShortcodeException e) {
            LOG.warnf("do_shortcode skipped: %s; the content is passed on with its shortcodes", e.getMessage());
            return html;
        }
    }
}
