package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.media.markup.ContentPlayers;
import org.quarkword.media.markup.MediaPlayers;
import org.quarkword.media.markup.PlayerCounters;

/**
 * The players the media module's content filter renders (the attachment's own player on its page), in the render
 * scope as the {@code [audio]} and {@code [video]} shortcodes render theirs: the same numbers, the theme's content
 * width, the styles and scripts collected on the scope. Left out of an application without the media module.
 */
@ApplicationScoped
public class ScopeContentPlayers implements ContentPlayers {

    private final RenderMedia media;
    private final ThemeSupports theme;
    private final PlayerCounters counters;

    /** {@code counters} is the request's (null to always use the scope's). */
    @Inject
    public ScopeContentPlayers(RenderMedia media, ThemeSupports theme, PlayerCounters counters) {
        this.media = Objects.requireNonNull(media, "media");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.counters = counters;
    }

    @Override
    public MediaPlayers.Env env(long postId) {
        return ScopeAccess.run(() -> Players.env(media, theme, counters, postId));
    }
}
