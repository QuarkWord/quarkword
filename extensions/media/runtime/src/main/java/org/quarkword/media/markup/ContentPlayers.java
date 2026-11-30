package org.quarkword.media.markup;

/**
 * Where the players a content filter renders for a post take their numbers, content width, styles and scripts from.
 * The media module's default numbers them from the request's {@link PlayerCounters} (inside a request; a fresh set
 * otherwise), with no content width and nothing collected; a rendering module replaces it with its own render
 * state.
 */
public interface ContentPlayers {

    /** The environment of a player rendered in the content of the post {@code postId} (0 for none). */
    MediaPlayers.Env env(long postId);
}
