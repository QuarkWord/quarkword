package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/playlist} and {@code core/playlist-track}, with the markup, the interactivity state, the script modules
 * and the styles WordPress 7.1.3 writes for the same saved blocks (its php runs with directive processing off,
 * {@link PlaylistExpected}): the tracks with an id, their texts, images and lengths, the waveform player after the
 * first figure text, the figure's and the buttons' contexts, and the request's {@code wp_unique_id} counter.
 */
class PlaylistBlockTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(PlaylistBlockTest.class, CoreRenders.class, PlaylistExpected.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Test
    void twoTracks() throws Exception {
        // a track without an id is left out, a javascript: source is emptied in the state, the waveform player follows
        // the figure, each button gets its track's context in order, the title defaults to "Unknown title", the
        // length has its screen-reader "Duration:", and "Play" stays, as the directives are not processed
        assertRenders(
                PlaylistExpected.TWO_TRACKS_IN,
                PlaylistExpected.TWO_TRACKS_HTML,
                PlaylistExpected.TWO_TRACKS_STATE,
                PlaylistExpected.TWO_TRACKS_MODULES,
                PlaylistExpected.TWO_TRACKS_STYLES);
        assertRenders(
                PlaylistExpected.ONE_TRACK_IN,
                PlaylistExpected.ONE_TRACK_HTML,
                PlaylistExpected.ONE_TRACK_STATE,
                PlaylistExpected.ONE_TRACK_MODULES,
                PlaylistExpected.ONE_TRACK_STYLES);
    }

    @Test
    void noTracks() throws Exception {
        // no track with an id: nothing written and nothing queued, but the playlist has taken its id, so the search
        // after it is the second
        assertRenders(
                PlaylistExpected.NO_TRACKS_IN,
                PlaylistExpected.NO_TRACKS_HTML,
                PlaylistExpected.NO_TRACKS_STATE,
                PlaylistExpected.NO_TRACKS_MODULES,
                PlaylistExpected.NO_TRACKS_STYLES);
        assertThat(PlaylistExpected.NO_TRACKS_HTML).isEmpty();
        assertRenders(
                PlaylistExpected.EMPTY_THEN_SEARCH_IN,
                PlaylistExpected.EMPTY_THEN_SEARCH_HTML,
                PlaylistExpected.EMPTY_THEN_SEARCH_STATE,
                PlaylistExpected.EMPTY_THEN_SEARCH_MODULES,
                PlaylistExpected.EMPTY_THEN_SEARCH_STYLES);
        assertRenders(
                PlaylistExpected.NO_IDS_THEN_SEARCH_IN,
                PlaylistExpected.NO_IDS_THEN_SEARCH_HTML,
                PlaylistExpected.NO_IDS_THEN_SEARCH_STATE,
                PlaylistExpected.NO_IDS_THEN_SEARCH_MODULES,
                PlaylistExpected.NO_IDS_THEN_SEARCH_STYLES);
    }

    @Test
    void trackTexts() throws Exception {
        // the aria label joins title, artist and album only when both of those are set; the state's texts lose their
        // tags and are trimmed; the markup's are HTML-escaped as saved
        assertRenders(
                PlaylistExpected.TEXTS_IN,
                PlaylistExpected.TEXTS_HTML,
                PlaylistExpected.TEXTS_STATE,
                PlaylistExpected.TEXTS_MODULES,
                PlaylistExpected.TEXTS_STYLES);
        assertRenders(
                PlaylistExpected.STRIPPED_TEXTS_IN,
                PlaylistExpected.STRIPPED_TEXTS_HTML,
                PlaylistExpected.STRIPPED_TEXTS_STATE,
                PlaylistExpected.STRIPPED_TEXTS_MODULES,
                PlaylistExpected.STRIPPED_TEXTS_STYLES);
        // lengths "0" and "" are left out, others written escaped; images through esc_url, written when not empty
        assertRenders(
                PlaylistExpected.LENGTHS_IN,
                PlaylistExpected.LENGTHS_HTML,
                PlaylistExpected.LENGTHS_STATE,
                PlaylistExpected.LENGTHS_MODULES,
                PlaylistExpected.LENGTHS_STYLES);
        assertRenders(
                PlaylistExpected.IMAGES_IN,
                PlaylistExpected.IMAGES_HTML,
                PlaylistExpected.IMAGES_STATE,
                PlaylistExpected.IMAGES_MODULES,
                PlaylistExpected.IMAGES_STYLES);
        // sources of each scheme through esc_url in the state; the playlist's order changes nothing
        assertRenders(
                PlaylistExpected.SOURCES_IN,
                PlaylistExpected.SOURCES_HTML,
                PlaylistExpected.SOURCES_STATE,
                PlaylistExpected.SOURCES_MODULES,
                PlaylistExpected.SOURCES_STYLES);
        assertRenders(
                PlaylistExpected.ORDER_IN,
                PlaylistExpected.ORDER_HTML,
                PlaylistExpected.ORDER_STATE,
                PlaylistExpected.ORDER_MODULES,
                PlaylistExpected.ORDER_STYLES);
    }

    @Test
    void contextAndAttributes() throws Exception {
        // showImages off (also 0) leaves the images out; showArtists changes nothing in the markup
        assertRenders(
                PlaylistExpected.CONTEXT_OFF_IN,
                PlaylistExpected.CONTEXT_OFF_HTML,
                PlaylistExpected.CONTEXT_OFF_STATE,
                PlaylistExpected.CONTEXT_OFF_MODULES,
                PlaylistExpected.CONTEXT_OFF_STYLES);
        assertRenders(
                PlaylistExpected.CONTEXT_CASTS_IN,
                PlaylistExpected.CONTEXT_CASTS_HTML,
                PlaylistExpected.CONTEXT_CASTS_STATE,
                PlaylistExpected.CONTEXT_CASTS_MODULES,
                PlaylistExpected.CONTEXT_CASTS_STYLES);
        // the waveform style and artwork in the figure's context, the waveform colours and gradients as data
        // attributes of the player when set, attribute-escaped
        assertRenders(
                PlaylistExpected.ATTRIBUTES_IN,
                PlaylistExpected.ATTRIBUTES_HTML,
                PlaylistExpected.ATTRIBUTES_STATE,
                PlaylistExpected.ATTRIBUTES_MODULES,
                PlaylistExpected.ATTRIBUTES_STYLES);
        assertRenders(
                PlaylistExpected.WAVEFORM_ATTRIBUTES_IN,
                PlaylistExpected.WAVEFORM_ATTRIBUTES_HTML,
                PlaylistExpected.WAVEFORM_ATTRIBUTES_STATE,
                PlaylistExpected.WAVEFORM_ATTRIBUTES_MODULES,
                PlaylistExpected.WAVEFORM_ATTRIBUTES_STYLES);
        // back-references to other groups are replaced by nothing and a backslash before a backslash or a dollar is
        // dropped, as PHP's preg_replace reads its replacement
        assertRenders(
                PlaylistExpected.ESCAPES_IN,
                PlaylistExpected.ESCAPES_HTML,
                PlaylistExpected.ESCAPES_STATE,
                PlaylistExpected.ESCAPES_MODULES,
                PlaylistExpected.ESCAPES_STYLES);
    }

    @Test
    void figureAndButtons() throws Exception {
        for (String[] c : new String[][] {
            // no figure: no player, no directive and no context, though the state and the module are there
            {PlaylistExpected.NO_FIGURE_IN, PlaylistExpected.NO_FIGURE_HTML, PlaylistExpected.NO_FIGURE_STATE},
            {PlaylistExpected.NO_CONTENT_IN, PlaylistExpected.NO_CONTENT_HTML, PlaylistExpected.NO_CONTENT_STATE},
            // the player after the first "<figure" text up to the next ">" (case-sensitive, inside an attribute or a
            // comment too, "<figurex>" included); the directives on the first figure element (any case)
            {
                PlaylistExpected.FIGURE_SHAPES_IN,
                PlaylistExpected.FIGURE_SHAPES_HTML,
                PlaylistExpected.FIGURE_SHAPES_STATE
            },
            {
                PlaylistExpected.FIGURE_ATTRIBUTES_IN,
                PlaylistExpected.FIGURE_ATTRIBUTES_HTML,
                PlaylistExpected.FIGURE_ATTRIBUTES_STATE
            },
            {
                PlaylistExpected.FIGURE_QUOTED_GT_IN,
                PlaylistExpected.FIGURE_QUOTED_GT_HTML,
                PlaylistExpected.FIGURE_QUOTED_GT_STATE
            },
            {
                PlaylistExpected.FIGURE_TEXT_FIRST_IN,
                PlaylistExpected.FIGURE_TEXT_FIRST_HTML,
                PlaylistExpected.FIGURE_TEXT_FIRST_STATE
            },
            {
                PlaylistExpected.FIGURE_IN_COMMENT_IN,
                PlaylistExpected.FIGURE_IN_COMMENT_HTML,
                PlaylistExpected.FIGURE_IN_COMMENT_STATE
            },
            // the track contexts go on the first elements of the button class after the figure, one per track
            {
                PlaylistExpected.EXTRA_BUTTONS_IN,
                PlaylistExpected.EXTRA_BUTTONS_HTML,
                PlaylistExpected.EXTRA_BUTTONS_STATE
            },
            {PlaylistExpected.SPAN_BUTTON_IN, PlaylistExpected.SPAN_BUTTON_HTML, PlaylistExpected.SPAN_BUTTON_STATE},
            // only the playlist's own tracks count; a nested playlist takes the first id, and its buttons get the
            // outer playlist's contexts as far as those reach
            {
                PlaylistExpected.NESTED_TRACKS_IN,
                PlaylistExpected.NESTED_TRACKS_HTML,
                PlaylistExpected.NESTED_TRACKS_STATE
            },
            {
                PlaylistExpected.NESTED_PLAYLISTS_IN,
                PlaylistExpected.NESTED_PLAYLISTS_HTML,
                PlaylistExpected.NESTED_PLAYLISTS_STATE
            },
            {PlaylistExpected.OTHER_BLOCKS_IN, PlaylistExpected.OTHER_BLOCKS_HTML, PlaylistExpected.OTHER_BLOCKS_STATE},
            // tracks are numbered, not keyed by their ids; ids PHP does not call empty count
            {PlaylistExpected.ONE_ID_TWICE_IN, PlaylistExpected.ONE_ID_TWICE_HTML, PlaylistExpected.ONE_ID_TWICE_STATE},
            {PlaylistExpected.MORE_IDS_IN, PlaylistExpected.MORE_IDS_HTML, PlaylistExpected.MORE_IDS_STATE},
            // a track outside a playlist: its markup without a context, no state
            {PlaylistExpected.TRACK_ALONE_IN, PlaylistExpected.TRACK_ALONE_HTML, PlaylistExpected.TRACK_ALONE_STATE}
        }) {
            Rendered rendered = render(PlaylistExpected.markup(c[0]));
            assertThat(rendered.html()).as(c[0]).isEqualTo(PlaylistExpected.html(c[1]));
            assertState(rendered, c[2]);
        }
        // the block supports: the track's custom class on its item, the playlist's elements class on the figure
        Rendered supports = render(PlaylistExpected.markup(PlaylistExpected.SUPPORTS_IN));
        assertThat(supports.html()).isEqualTo(PlaylistExpected.html(PlaylistExpected.SUPPORTS_HTML));
        assertThat(supports.supportCss()).isEqualTo(PlaylistExpected.SUPPORTS_CSS);
        assertThat(supports.styles()).isEqualTo(PlaylistExpected.SUPPORTS_STYLES);
    }

    @Test
    void sharedIdCounter() throws Exception {
        // one wp_unique_id counter for the request: playlist-1, wp-block-search__input-2, playlist-3
        assertRenders(
                PlaylistExpected.BETWEEN_SEARCH_IN,
                PlaylistExpected.BETWEEN_SEARCH_HTML,
                PlaylistExpected.BETWEEN_SEARCH_STATE,
                PlaylistExpected.BETWEEN_SEARCH_MODULES,
                PlaylistExpected.BETWEEN_SEARCH_STYLES);
    }

    @Test
    void backReferencesToTheMatchAreEscaped() throws Exception {
        // a waveform value holding a back-reference to the whole match ($0, \1, ${1}, $01) writes the figure tag
        // attribute-escaped; WordPress writes it raw, which ends the attribute and puts the figure's attributes on the
        // player
        assertRenders(
                PlaylistExpected.BACKREFERENCES_IN,
                PlaylistExpected.BACKREFERENCES_HTML,
                PlaylistExpected.BACKREFERENCES_STATE,
                PlaylistExpected.BACKREFERENCES_MODULES,
                PlaylistExpected.BACKREFERENCES_STYLES);
        assertThat(PlaylistExpected.BACKREFERENCES_WP_HTML).isNotEqualTo(PlaylistExpected.BACKREFERENCES_HTML);
        assertThat(render(PlaylistExpected.markup(PlaylistExpected.BACKREFERENCES_IN))
                        .html())
                .doesNotContain("data-waveform-player-color=\"<figure");
    }

    // ---- helpers

    private void assertRenders(String in, String html, String state, List<String> modules, List<String> styles)
            throws Exception {
        Rendered rendered = render(PlaylistExpected.markup(in));
        assertThat(rendered.html()).isEqualTo(PlaylistExpected.html(html).replace("{home}", home()));
        assertState(rendered, state);
        assertThat(rendered.scriptModules()).isEqualTo(modules);
        assertThat(rendered.styles()).isEqualTo(styles);
    }

    /** The render's {@code core/playlist} state is WordPress's ({@code ""}: none). */
    static void assertState(Rendered rendered, String state) throws Exception {
        if (state.isEmpty()) {
            assertThat(rendered.interactivityState()).doesNotContainKey("core/playlist");
            return;
        }
        JsonNode expected = JSON.readTree(PlaylistExpected.state(state));
        assertThat((JsonNode) rendered.interactivityState().get("core/playlist"))
                .isEqualTo(expected);
    }

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    private String home() {
        return CoreRenders.inRequest(scope -> links.home()).html();
    }
}
