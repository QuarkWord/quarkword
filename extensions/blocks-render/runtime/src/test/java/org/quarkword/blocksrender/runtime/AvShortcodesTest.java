package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.RenderPost;

/**
 * The {@code [audio]} and {@code [video]} shortcodes of the content chain (CC36–CC45): the registry's players over
 * the render scope, its counters, its queued handles and the fixture attachments (P2 (5) has {@code song.mp3}, P3 (6)
 * {@code clip.mp4}). Every expected value is WordPress's answer through the parity driver ({@code t11-*} cases).
 */
class AvShortcodesTest {

    private static final String SONG = "http://example.org/wp-content/uploads/2026/11/song.mp3";
    private static final String CLIP = "http://example.org/wp-content/uploads/2026/11/clip.mp4";

    static CoreShortcodes codes(RenderMedia media, ThemeSupports supports) {
        return new CoreShortcodes(
                List.of(TestChain.provider(TestChain.TEST_SHORTCODES)),
                new CaptionShortcode(supports),
                new GalleryShortcode(media, supports),
                List.of(new AudioShortcode(media, supports, null), new VideoShortcode(media, supports, null)));
    }

    /** do_shortcode in {@code scope} with {@code post} as the current post (0: none). */
    static String render(String content, long post, ThemeSupports supports, RequestRenderScope scope) {
        CoreShortcodes codes = codes(FixtureRenderMedia.standard(), supports);
        Optional<RenderPost> current = post == 0 ? Optional.empty() : Optional.of(TestBlocks.post(post, "post"));
        return ScopeAccess.runIn(
                scope, () -> scope.withPost(current, () -> codes.shortcodes().apply(content)));
    }

    /** CC-G91: audio and video count apart; the attached file stands in for a missing source (t11-g91). */
    @Test
    void playersCountApartAndPlayTheAttachedFile() {
        RequestRenderScope scope = new RequestRenderScope();
        String out = render("[video][audio][video]", 6, TestChain.classicSupports(), scope);
        assertThat(out).isEqualTo(video(6, 1, CLIP) + video(6, 2, CLIP)).doesNotContain("audio-");
        assertThat(scope.assets().scripts()).containsExactly("wp-mediaelement", "mediaelement-vimeo");
        assertThat(scope.assets().styles()).containsExactly("wp-mediaelement");
    }

    /** The counters live for the request, across posts and calls (t11-req-a, -b, -c). */
    @Test
    void theCountersLiveForTheRequest() {
        RequestRenderScope scope = new RequestRenderScope();
        ThemeSupports theme = TestChain.classicSupports();
        assertThat(render("[audio src=\"http://example.org/a.mp3\"]", 7, theme, scope))
                .isEqualTo(audio(7, 1, "http://example.org/a.mp3", "audio/mpeg"));
        assertThat(render(
                        "[video src=\"http://example.org/v.mp4\"][audio src=\"http://example.org/a.mp3\"]",
                        5,
                        theme,
                        scope))
                .isEqualTo(video(5, 1, "http://example.org/v.mp4")
                        + audio(5, 2, "http://example.org/a.mp3", "audio/mpeg"));
        assertThat(render("[audio]", 5, theme, scope)).isEqualTo(audio(5, 3, SONG, "audio/mpeg"));
    }

    /** Without a current post nothing is attached, and the empty answers still take their numbers (t11-no-post). */
    @Test
    void withoutAPostTheEmptyPlayersStillCount() {
        assertThat(render(
                        "[audio][video][audio src=\"http://example.org/a.mp3\"]",
                        0,
                        TestChain.classicSupports(),
                        new RequestRenderScope()))
                .isEqualTo(audio(0, 2, "http://example.org/a.mp3", "audio/mpeg"));
    }

    /** CC41: the theme's content width shrinks a wider video (t11-attached-p3). */
    @Test
    void theThemesContentWidthShrinksAVideo() {
        ThemeSupports narrow = TestChain.withContentWidth(TestChain.classicSupports(), OptionalInt.of(640));
        assertThat(render("[video width=\"1280\" height=\"720\"]", 6, narrow, new RequestRenderScope()))
                .isEqualTo(video(6, 1, CLIP));
    }

    /** Without the media module there are no player beans, and the names keep their text (DC14). */
    @Test
    void withoutThePlayersTheNamesKeepTheirText() {
        CoreShortcodes codes = GalleryTest.codes(FixtureRenderMedia.standard(), TestChain.classicSupports());
        assertThat(ScopeAccess.runIn(
                        new RequestRenderScope(),
                        () -> codes.shortcodes().apply("[audio src=\"http://example.org/a.mp3\"] [video]x[/video]")))
                .isEqualTo("[audio src=\"http://example.org/a.mp3\"] [video]x[/video]");
    }

    /** Every recorded Task 11 case gives WordPress's recorded answer (the PHP errors aside, README D35). */
    @Test
    void everyRecordedCaseMatchesWordPress() {
        RenderFunctions functions = new RenderFunctions(new ClassicGlobalSettings());
        Set<String> skipped = Set.of("t11-vid-fatal", "t11-fix-div-zero");
        int seen = 0;
        for (RecordedRenderCase c : RecordedRenderCase.load()) {
            if (!c.id().startsWith("t11-") || skipped.contains(c.id())) {
                continue;
            }
            JsonNode ours = functions.ours(c).orElseThrow();
            if (ours.isTextual()) {
                assertThat(ours.asText()).as(c.id()).isEqualTo(c.out().asText());
            } else {
                assertThat(ours.path("out")).as(c.id()).isEqualTo(c.out().path("out"));
                assertThat(ours.path("scripts")).as(c.id()).isEqualTo(c.out().path("scripts"));
                assertThat(ours.path("styles")).as(c.id()).isEqualTo(c.out().path("styles"));
            }
            seen++;
        }
        assertThat(seen).isGreaterThanOrEqualTo(59);
    }

    private static String audio(long post, int n, String url, String type) {
        return "<audio class=\"wp-audio-shortcode\" id=\"audio-" + post + "-" + n
                + "\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"" + type
                + "\" src=\""
                + url + "?_=" + n + "\" /><a href=\"" + url + "\">" + url + "</a></audio>";
    }

    private static String video(long post, int n, String url) {
        return "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-" + post
                + "-" + n + "\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\""
                + "video/mp4\" src=\"" + url + "?_=" + n + "\" /><a href=\"" + url + "\">" + url + "</a></video></div>";
    }
}
