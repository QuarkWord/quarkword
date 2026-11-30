package org.quarkword.media.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.media.markup.ContentPlayers;
import org.quarkword.media.markup.MediaPlayers;
import org.quarkword.media.markup.PlayerCounters;

/**
 * The players of the content filters unless a rendering module replaces this bean: numbered by the request's
 * {@link PlayerCounters} inside a request and by a fresh set outside one, with no content width, nothing collected and
 * no attached files.
 */
@DefaultBean
@ApplicationScoped
public class DefaultContentPlayers implements ContentPlayers {

    @Inject
    PlayerCounters counters;

    @Override
    public MediaPlayers.Env env(long postId) {
        ArcContainer container = Arc.container();
        boolean request = container != null && container.requestContext().isActive();
        return MediaPlayers.Env.plain(postId, request ? counters : new PlayerCounters());
    }
}
