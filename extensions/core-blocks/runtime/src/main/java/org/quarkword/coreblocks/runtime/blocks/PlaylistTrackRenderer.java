package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/playlist-track}, as WordPress's render callback writes it: nothing for a track whose {@code id} PHP calls
 * empty, otherwise
 * {@code <li wrapper><button … class="wp-block-playlist-track__button">image<span
 * class="wp-block-playlist-track__content">title artist</span>length<span class="screen-reader-text" …>Play</span>
 * </button></li>}.
 *
 * <ul>
 *   <li>The image ({@code image} through {@code esc_url}, {@code imageAlt} escaped) is written when {@code image} is
 *       not empty as PHP reads it and the context's {@code showImages} is missing or true as PHP reads it.
 *   <li>The title is {@code title}, or "Unknown title" when it is empty as PHP reads it, HTML-escaped. The artist and
 *       the length ("Duration:" for screen readers) are written, HTML-escaped, when they are not empty as PHP reads
 *       them; the context's {@code showArtists} does not change the markup.
 *   <li>The button's directives are not processed on the server, so its screen-reader text keeps "Play".
 * </ul>
 *
 * The track reads only its own attributes: no attachment is looked up.
 */
@ApplicationScoped
public class PlaylistTrackRenderer implements BlockRenderer {

    static final String NAME = "core/playlist-track";

    /** The title of a track whose {@code title} is empty. */
    static final String UNKNOWN_TITLE = "Unknown title";

    private final BlockWrapper wrapper;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PlaylistTrackRenderer(BlockWrapper wrapper) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        if (!PhpValues.truthy(attributes.get("id"))) {
            return "";
        }
        JsonNode showImages = context.blockContext().get("showImages");
        String image = text(attributes.get("image"));
        String artist = text(attributes.get("artist"));
        String length = text(attributes.get("length"));

        StringBuilder out = new StringBuilder("<li ")
                .append(wrapper.attributes())
                .append("><button data-wp-on--click=\"actions.changeTrack\""
                        + " data-wp-bind--aria-current=\"state.isCurrentTrack\""
                        + " class=\"wp-block-playlist-track__button\">");
        if ((showImages == null || PhpValues.truthy(showImages)) && isSet(image)) {
            out.append("<img class=\"wp-block-playlist-track__image\" src=\"")
                    .append(kses.escUrl(image))
                    .append("\" alt=\"")
                    .append(Kses.escAttr(text(attributes.get("imageAlt"))))
                    .append("\" />");
        }
        out.append("<span class=\"wp-block-playlist-track__content\"><span class=\"wp-block-playlist-track__title\">")
                .append(Kses.escAttr(title(attributes)))
                .append("</span>");
        if (isSet(artist)) {
            out.append("<span class=\"wp-block-playlist-track__artist\">")
                    .append(Kses.escAttr(artist))
                    .append("</span>");
        }
        out.append("</span>");
        if (isSet(length)) {
            out.append("<span class=\"wp-block-playlist-track__length\"><span class=\"screen-reader-text\">Duration:"
                            + " </span>")
                    .append(Kses.escAttr(length))
                    .append("</span>");
        }
        return out.append("<span class=\"screen-reader-text\" data-wp-text=\"state.trackButtonActionLabel\">Play</span>"
                        + "</button></li>")
                .toString();
    }

    /** The track's title: {@code title}, or "Unknown title" when PHP calls it empty. */
    static String title(ObjectNode attributes) {
        String title = text(attributes.get("title"));
        return isSet(title) ? title : UNKNOWN_TITLE;
    }

    /** A saved text value, or {@code ""} for anything else (the schema keeps only texts). */
    static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : "";
    }

    /** Whether PHP calls {@code text} not empty. */
    static boolean isSet(String text) {
        return !text.isEmpty() && !text.equals("0");
    }
}
