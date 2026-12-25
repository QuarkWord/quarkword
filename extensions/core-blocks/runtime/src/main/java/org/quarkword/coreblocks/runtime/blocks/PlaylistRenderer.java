package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/playlist}, as WordPress's render callback writes it, from its saved markup with its tracks rendered:
 *
 * <ul>
 *   <li>The playlist takes its id from the request's {@code wp_unique_id} counter ({@code playlist-N}) first, even
 *       when it then writes nothing.
 *   <li>Its tracks are its own {@code core/playlist-track} blocks whose {@code id} PHP does not call empty, numbered
 *       {@code track-0}, {@code track-1}, \u2026 in order; tracks nested deeper, or other blocks, do not count. With no
 *       track it writes nothing and queues nothing.
 *   <li>Otherwise it queues {@code @wordpress/block-library/playlist/view} and adds each track to the interactivity
 *       state {@code core/playlist} under {@code playlists.<id>.tracks}: {@code url} and {@code image} through
 *       {@code esc_url}, the title ("Unknown title" when empty), artist, album and image text through
 *       {@code wp_strip_all_tags}, and an {@code ariaLabel} that is the title, or "title by artist from the album
 *       album" when both of those are set, without tags.
 *   <li>WordPress's waveform player element goes right after the first {@code <figure} text of the markup up to the
 *       next {@code >} (wherever it stands, as WordPress's regular expression finds it), with the
 *       {@code waveformColor}, {@code waveformGradient}, {@code waveformBackgroundColor} and
 *       {@code waveformBackgroundGradient} that are set as {@code data-waveform-player-*} attributes,
 *       attribute-escaped. WordPress inserts it with {@code preg_replace}, so a back-reference in those values
 *       ({@code $2}, {@code \3}, {@code ${4}}) is replaced by nothing and a backslash before a backslash or a dollar is
 *       dropped, as here; a back-reference to the whole match writes the figure tag attribute-escaped, where WordPress
 *       writes it raw; a value whose references would write more than the larger of 16 MiB and 64 \u00d7 the markup is
 *       left out, with a warning, where WordPress runs out of memory (D83).
 *   <li>The first {@code figure} element gets {@code data-wp-interactive="core/playlist"} and a {@code data-wp-context}
 *       (the id, the first track, the tracks, {@code waveformStyle}, {@code showPlayButtonArtwork} as PHP reads it and
 *       the labels); after it, the first elements of class {@code wp-block-playlist-track__button}, one per track, get
 *       {@code {"trackId":"track-i"}} in order. The directives are not processed on the server.
 * </ul>
 */
@ApplicationScoped
public class PlaylistRenderer implements BlockRenderer {

    static final String NAME = "core/playlist";

    /** The script module of the player. */
    static final String VIEW_MODULE = "@wordpress/block-library/playlist/view";

    /** The interactivity store of the player. */
    static final String NAMESPACE = "core/playlist";

    /** The id prefix of a playlist, on the request's {@code wp_unique_id} counter. */
    static final String ID_PREFIX = "playlist-";

    /** The button class each track's context goes on. */
    static final String BUTTON_CLASS = "wp-block-playlist-track__button";

    private static final String FIGURE = "<figure";

    /** The waveform player's data attributes, by attribute name, in WordPress's order. */
    private static final String[][] WAVEFORM_ATTRIBUTES = {
        {"waveformColor", "data-waveform-player-color"},
        {"waveformGradient", "data-waveform-player-gradient"},
        {"waveformBackgroundColor", "data-waveform-player-background-color"},
        {"waveformBackgroundGradient", "data-waveform-player-background-gradient"}
    };

    /** The waveform player's markup after its data attributes, as WordPress's run prints it (white space included). */
    private static final String WAVEFORM_END = "\n\t\tdata-wp-watch=\"callbacks.initWaveformPlayer\""
            + "\n\t\tdata-label-play=\"Play\""
            + "\n\t\tdata-label-pause=\"Pause\""
            + "\n\t\tdata-label-seek=\"Seek\""
            + "\n\t\tdata-label-seek-value=\"%1$s of %2$s\""
            + "\n\t></div>";

    private static final Logger LOG = Logger.getLogger(PlaylistRenderer.class);

    /**
     * The waveform values' characters a playlist may write, at least: the larger of this and
     * {@link #EXPANSION_FACTOR} \u00d7 its markup, as the shortcode block bounds {@code wpautop}.
     */
    static final long MIN_EXPANSION_BUDGET = 16L << 20;

    /** The waveform values' characters a playlist may write per character of its markup, at least. */
    static final long EXPANSION_FACTOR = 64;

    private final BlockRenders renders;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PlaylistRenderer(BlockRenders renders) {
        this.renders = Objects.requireNonNull(renders, "renders");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        String playlistId = scope.uniqueId(ID_PREFIX);
        ObjectNode tracks = JsonNodeFactory.instance.objectNode();
        List<String> keys = new ArrayList<>();
        for (BlockInstance inner :
                context.block().map(BlockInstance::innerBlocks).orElse(List.of())) {
            if (!inner.name().filter(PlaylistTrackRenderer.NAME::equals).isPresent()) {
                continue;
            }
            ObjectNode attributes = inner.attributes();
            if (!PhpValues.truthy(attributes.get("id"))) {
                continue;
            }
            String key = "track-" + keys.size();
            keys.add(key);
            tracks.set(key, track(attributes));
        }
        if (keys.isEmpty()) {
            return "";
        }
        scope.assets().enqueueScriptModule(VIEW_MODULE);
        ObjectNode state = JsonNodeFactory.instance.objectNode();
        state.putObject("playlists").putObject(playlistId).set("tracks", tracks);
        scope.interactivity().mergeState(NAMESPACE, state);

        ObjectNode attributes = context.attributes();
        String html = withWaveform(context.content(), attributes);
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        if (processor.nextTag("figure")) {
            processor.setAttribute("data-wp-interactive", NAMESPACE);
            // WordPress removes the attribute when the context cannot be encoded; the schema's enum for waveformStyle
            // and the fixed other values rule that out today
            figureContext(playlistId, keys, attributes)
                    .ifPresent(json -> processor.setAttribute("data-wp-context", json));
            for (String key : keys) {
                if (!processor.nextTag(TagQuery.ofClass(BUTTON_CLASS))) {
                    break;
                }
                ObjectNode trackContext = JsonNodeFactory.instance.objectNode().put("trackId", key);
                processor.setAttribute(
                        "data-wp-context", PhpJsonEncode.tryEncode(trackContext).orElse(""));
            }
        }
        return processor.getUpdatedHtml();
    }

    /** One track's state, from its prepared attributes. */
    private ObjectNode track(ObjectNode attributes) {
        String title = PlaylistTrackRenderer.title(attributes);
        String artist = PlaylistTrackRenderer.text(attributes.get("artist"));
        String album = PlaylistTrackRenderer.text(attributes.get("album"));
        String label = PlaylistTrackRenderer.isSet(artist) && PlaylistTrackRenderer.isSet(album)
                ? title + " by " + artist + " from the album " + album
                : title;
        ObjectNode track = JsonNodeFactory.instance.objectNode();
        track.put("url", kses.escUrl(PlaylistTrackRenderer.text(attributes.get("src"))));
        track.put("title", Kses.stripAllTags(title, false));
        track.put("artist", Kses.stripAllTags(artist, false));
        track.put("album", Kses.stripAllTags(album, false));
        track.put("image", kses.escUrl(PlaylistTrackRenderer.text(attributes.get("image"))));
        track.put("imageAlt", Kses.stripAllTags(PlaylistTrackRenderer.text(attributes.get("imageAlt")), false));
        track.put("ariaLabel", Kses.stripAllTags(label, false));
        return track;
    }

    /** The figure's {@code data-wp-context}, as WordPress encodes it. */
    private static Optional<String> figureContext(String playlistId, List<String> keys, ObjectNode attributes) {
        ObjectNode figure = JsonNodeFactory.instance.objectNode();
        figure.put("playlistId", playlistId);
        figure.put("currentId", keys.get(0));
        figure.put("isPlaying", false);
        keys.forEach(figure.putArray("tracks")::add);
        JsonNode style = attributes.get("waveformStyle");
        figure.set("waveformStyle", style == null ? JsonNodeFactory.instance.nullNode() : style);
        figure.put("showPlayButtonArtwork", PhpValues.truthy(attributes.get("showPlayButtonArtwork")));
        figure.put("labelPauseTrack", "Pause");
        figure.put("labelSelectTrack", "Play");
        return PhpJsonEncode.tryEncode(figure);
    }

    /**
     * {@code html} with the waveform player inserted after the first {@code <figure[^>]*>} match, as WordPress's
     * {@code preg_replace} with the replacement {@code $1<player>} inserts it; {@code html} as it is without a match.
     */
    static String withWaveform(String html, ObjectNode attributes) {
        int start = html.indexOf(FIGURE);
        if (start < 0) {
            return html;
        }
        int end = html.indexOf('>', start + FIGURE.length());
        if (end < 0) {
            return html;
        }
        String escapedFigure = Kses.escAttr(html.substring(start, end + 1));
        long budget = Math.max(MIN_EXPANSION_BUDGET, EXPANSION_FACTOR * html.length());
        long written = 0;
        List<String> leftOut = new ArrayList<>();
        // each value follows a quote, so PHP's walk sees no backslash before it, as when it starts
        StringBuilder player = new StringBuilder("<div class=\"wp-block-playlist__waveform-player\"");
        for (String[] attribute : WAVEFORM_ATTRIBUTES) {
            String value = PlaylistTrackRenderer.text(attributes.get(attribute[0]));
            if (!PlaylistTrackRenderer.isSet(value)) {
                continue;
            }
            String escaped = Kses.escAttr(value);
            long length = replacementLength(escaped, escapedFigure.length());
            if (written + length > budget) {
                leftOut.add(attribute[0]);
                continue;
            }
            written += length;
            player.append(' ').append(attribute[1]).append("=\"");
            appendReplacement(player, escaped, escapedFigure);
            player.append('"');
        }
        if (!leftOut.isEmpty()) {
            LOG.warnf(
                    "playlist waveform values %s left out: their back-references to the figure tag would write more"
                            + " than %d characters for %d characters of markup",
                    leftOut, budget, html.length());
        }
        // the player's fixed tail holds no back-reference and no backslash ("%1$s" is not one)
        player.append(WAVEFORM_END);
        StringBuilder out = new StringBuilder(html.length() + player.length());
        out.append(html, 0, end + 1).append(player);
        return out.append(html, end + 1, html.length()).toString();
    }

    /**
     * How many characters {@link #appendReplacement} writes for {@code replacement} with a whole match of
     * {@code matchLength} characters, counted without writing them.
     */
    private static long replacementLength(CharSequence replacement, int matchLength) {
        int length = replacement.length();
        long count = 0;
        char last = 0;
        int i = 0;
        while (i < length) {
            char c = replacement.charAt(i);
            if (c == '\\' || c == '$') {
                if (last == '\\') {
                    last = 0;
                    i++;
                    continue;
                }
                int backrefEnd = backReferenceEnd(replacement, i);
                if (backrefEnd > 0) {
                    if (group(replacement, i) <= 1) {
                        count += matchLength;
                    }
                    i = backrefEnd;
                    continue;
                }
            }
            count++;
            last = c;
            i++;
        }
        return count;
    }

    /**
     * {@code replacement}, one attribute-escaped waveform value, as PHP's {@code preg_replace} reads it inside the
     * replacement {@code $1<player>}: a backslash before a backslash or a dollar is dropped and the character kept;
     * {@code $n}, {@code \n} and {@code ${n}} (one or two digits) are group {@code n}, which is the matched tag for 0
     * and 1 (written here as {@code escapedMatch}) and nothing for any other; everything else is copied.
     */
    private static void appendReplacement(StringBuilder out, CharSequence replacement, String escapedMatch) {
        int length = replacement.length();
        // a quote comes before the value, so no backslash escapes its first character
        char last = 0;
        int i = 0;
        while (i < length) {
            char c = replacement.charAt(i);
            if (c == '\\' || c == '$') {
                if (last == '\\') {
                    out.setCharAt(out.length() - 1, c);
                    last = 0;
                    i++;
                    continue;
                }
                int backrefEnd = backReferenceEnd(replacement, i);
                if (backrefEnd > 0) {
                    int group = group(replacement, i);
                    if (group <= 1) {
                        out.append(escapedMatch);
                    }
                    i = backrefEnd;
                    continue;
                }
            }
            out.append(c);
            last = c;
            i++;
        }
    }

    /** Where the back-reference at {@code at} ends (exclusive), or 0 when none starts there. */
    private static int backReferenceEnd(CharSequence s, int at) {
        int walk = at;
        if (walk + 1 >= s.length()) {
            return 0;
        }
        boolean brace = false;
        if (s.charAt(walk) == '$' && s.charAt(walk + 1) == '{') {
            brace = true;
            walk++;
        }
        walk++;
        if (walk >= s.length() || !isDigit(s.charAt(walk))) {
            return 0;
        }
        walk++;
        if (walk < s.length() && isDigit(s.charAt(walk))) {
            walk++;
        }
        if (brace) {
            if (walk >= s.length() || s.charAt(walk) != '}') {
                return 0;
            }
            walk++;
        }
        return walk;
    }

    /** The group number of the back-reference at {@code at}, which {@link #backReferenceEnd} accepted. */
    private static int group(CharSequence s, int at) {
        int walk = at + 1;
        if (s.charAt(walk) == '{') {
            walk++;
        }
        int group = s.charAt(walk) - '0';
        walk++;
        if (walk < s.length() && isDigit(s.charAt(walk))) {
            group = group * 10 + s.charAt(walk) - '0';
        }
        return group;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
