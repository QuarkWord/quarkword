package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.lib.wpshortcode.Shortcode;
import org.quarkword.media.markup.MediaPlayers;
import org.quarkword.media.markup.PlayerCounters;

/**
 * WordPress's {@code [video]} shortcode, {@code wp_video_shortcode}, through the media module's players: numbered
 * {@code video-POST-N} for the current post, its first attached video file when the shortcode names no source of its
 * own. Left out of an application without the media module, where {@code [video]} keeps its text.
 */
@ApplicationScoped
public class VideoShortcode implements PlayerShortcode {

    private final RenderMedia media;
    private final ThemeSupports theme;
    private final PlayerCounters counters;

    /** {@code counters} is the request's (null to always use the scope's). */
    @Inject
    public VideoShortcode(RenderMedia media, ThemeSupports theme, PlayerCounters counters) {
        this.media = Objects.requireNonNull(media, "media");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.counters = counters;
    }

    @Override
    public String name() {
        return "video";
    }

    @Override
    public String render(Shortcode shortcode) {
        Objects.requireNonNull(shortcode, "shortcode");
        return MediaPlayers.video(
                shortcode.attributes().named(), shortcode.content(), Players.env(media, theme, counters));
    }
}
