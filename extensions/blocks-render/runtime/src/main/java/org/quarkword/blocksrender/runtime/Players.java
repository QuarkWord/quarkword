package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.media.markup.MediaPlayers;
import org.quarkword.media.markup.PlayerCounters;

/** Where the audio and video shortcodes render: the current scope's post, counters, content width and assets. */
final class Players {

    private Players() {}

    /**
     * The player environment of the current render scope. Inside a request the players are numbered by the
     * request's {@link PlayerCounters}, which the REST API's attachment fields share; outside one by counters the
     * scope holds.
     */
    static MediaPlayers.Env env(RenderMedia media, ThemeSupports theme, PlayerCounters requestCounters) {
        RenderScope scope = ScopeAccess.current();
        return env(
                media,
                theme,
                requestCounters,
                scope.currentPost().map(p -> p.id().value()).orElse(0L));
    }

    /** The player environment of the current render scope for the post {@code post}. */
    static MediaPlayers.Env env(RenderMedia media, ThemeSupports theme, PlayerCounters requestCounters, long post) {
        RenderScope scope = ScopeAccess.current();
        PlayerCounters counters = requestActive() && requestCounters != null
                ? requestCounters
                : scope.slot(PlayerCounters.class, PlayerCounters::new);
        return new MediaPlayers.Env(
                post,
                counters,
                theme.contentWidth(),
                false,
                scope.assets()::enqueueStyle,
                scope.assets()::enqueueScript,
                prefix -> media.firstChildOfType(post, prefix));
    }

    private static boolean requestActive() {
        ArcContainer container = Arc.container();
        return container != null && container.requestContext().isActive();
    }
}
