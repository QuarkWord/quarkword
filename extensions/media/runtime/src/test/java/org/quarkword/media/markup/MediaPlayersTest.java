package org.quarkword.media.markup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * WordPress's {@code [audio]} and {@code [video]} shortcodes (CC36–CC45, H8–H10). Every expected value is WordPress
 * 7.1.3's answer to the same call ({@code wp_audio_shortcode}/{@code wp_video_shortcode} through blocks-render's
 * parity driver, fn {@code av_players}, case ids {@code t11-*}): CC-G55–CC-G92 and CC-G119, plus the php probes of
 * the integer casts, the content-width arithmetic, the empty attributes and the URL rewriting. The posts are the
 * content-chain fixtures: P2 (5) has the audio file {@code song.mp3}, P3 (6) the video {@code clip.mp4}, P4 (7)
 * neither.
 */
class MediaPlayersTest {

    private static final String UPLOADS = "http://example.org/wp-content/uploads/2026/11/";

    /** One request: its counters and the handles it queued, for one current post. */
    private static final class Run {

        final Set<String> scripts = new LinkedHashSet<>();
        final Set<String> styles = new LinkedHashSet<>();
        private final MediaPlayers.Env env;

        Run(long post, OptionalInt contentWidth, boolean admin) {
            this.env = new MediaPlayers.Env(
                    post,
                    new PlayerCounters(),
                    contentWidth,
                    admin,
                    styles::add,
                    scripts::add,
                    kind -> attached(post, kind));
        }

        String audio(Map<String, String> attrs) {
            return MediaPlayers.audio(attrs, env);
        }

        String video(Map<String, String> attrs, String content) {
            return MediaPlayers.video(attrs, content, env);
        }
    }

    private static Optional<String> attached(long post, String kind) {
        if (post == 5 && kind.equals("audio")) {
            return Optional.of(UPLOADS + "song.mp3");
        }
        if (post == 6 && kind.equals("video")) {
            return Optional.of(UPLOADS + "clip.mp4");
        }
        return Optional.empty();
    }

    private static Map<String, String> attrs(String... pairs) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put(pairs[i], pairs[i + 1]);
        }
        return out;
    }

    /** CC-G119 / H8: WordPress's boolean rule. */
    @Test
    void wordPressBooleans() {
        for (String falsy : List.of("", "0", "false", "FALSE", "False", "fAlSe")) {
            assertThat(MediaPlayers.wordPressBoolean(falsy)).as(falsy).isFalse();
        }
        for (String truthy : List.of("1", "true", "no", "off", " false", "false ", "00", " ", "0.0", "nope")) {
            assertThat(MediaPlayers.wordPressBoolean(truthy)).as(truthy).isTrue();
        }
    }

    /**
     * README D35: where WordPress must shrink a width without a number, or scale a height without one, PHP stops
     * with a type error (php: {@code TypeError: Unsupported operand types}); QuarkWord keeps the given dimensions.
     */
    @Test
    void dimensionsWithoutANumberAreKeptWhereWordPressStops() {
        Run run = new Run(0, OptionalInt.of(500), false);
        assertThat(run.video(attrs("src", "http://x/a.mp4", "width", "abc", "height", "10"), ""))
                .startsWith("<div style=\"width: 0px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\""
                        + " id=\"video-0-1\" height=\"10\" preload=\"metadata\"");
        assertThat(run.video(attrs("src", "http://x/a.mp4", "width", "1000", "height", ""), ""))
                .startsWith("<div style=\"width: 1000px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\""
                        + " id=\"video-0-2\" width=\"1000\" preload=\"metadata\"");
    }

    /** The counters advance on every call, a link or an empty answer included (H1, php probe). */
    @Test
    void everyCallTakesANumber() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "a.txt")))
                .isEqualTo("<a class=\"wp-embedded-audio\" href=\"http://a.txt\">a.txt</a>");
        assertThat(run.audio(attrs())).isEmpty();
        assertThat(run.audio(attrs("src", "http://x/b.mp3")))
                .contains("id=\"audio-0-3\"")
                .contains("b.mp3?_=3");
        assertThat(run.video(attrs("src", "http://x/b.mov"), "")).startsWith("<a class=\"wp-embedded-video\"");
        assertThat(run.video(attrs("src", "http://x/b.mp4"), ""))
                .contains("id=\"video-0-2\"")
                .contains("b.mp4?_=2");
    }

    /** CC-G55: WordPress's answer (php, render-driver av_players t11-g55). */
    @Test
    void g55() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://example.org/wp-content/uploads/a.mp3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G56: WordPress's answer (php, render-driver av_players t11-g56). */
    @Test
    void g56() {
        Run run = new Run(7, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://example.org/a.mp3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-7-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/a.mp3?_=1\" /><a href=\"http://example.org/a.mp3\">http://example.org/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://example.org/a.ogg")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-7-2\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/ogg\" src=\"http://example.org/a.ogg?_=2\" /><a href=\"http://example.org/a.ogg\">http://example.org/a.ogg</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G57: WordPress's answer (php, render-driver av_players t11-g57). */
    @Test
    void g57() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs(
                        "src",
                        "http://example.org/wp-content/uploads/a.mp3",
                        "loop",
                        "on",
                        "autoplay",
                        "1",
                        "muted",
                        "true",
                        "preload",
                        "auto")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" loop autoplay muted preload=\"auto\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G58: WordPress's answer (php, render-driver av_players t11-g58). */
    @Test
    void g58() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs(
                        "src",
                        "http://example.org/wp-content/uploads/a.mp3",
                        "loop",
                        "false",
                        "autoplay",
                        "0",
                        "muted",
                        "no",
                        "preload",
                        "none")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" muted preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G59: WordPress's answer (php, render-driver av_players t11-g59). */
    @Test
    void g59() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://example.org/wp-content/uploads/a.mp3", "preload", "eager")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://example.org/wp-content/uploads/a.mp3", "preload", "")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-2\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=2\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G60: WordPress's answer (php, render-driver av_players t11-g60). */
    @Test
    void g60() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs(
                        "src",
                        "http://example.org/wp-content/uploads/a.mp3",
                        "class",
                        "my-audio",
                        "style",
                        "width: 50%; color: 'red'")))
                .isEqualTo(
                        "<audio class=\"my-audio\" id=\"audio-0-1\" preload=\"none\" style=\"width: 50%; color: &#039;red&#039;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G61: WordPress's answer (php, render-driver av_players t11-g61). */
    @Test
    void g61() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://example.org/a.txt")))
                .isEqualTo(
                        "<a class=\"wp-embedded-audio\" href=\"http://example.org/a.txt\">http://example.org/a.txt</a>");
        assertThat(run.audio(attrs("src", "http://example.org/a&b<c>.aac")))
                .isEqualTo(
                        "<a class=\"wp-embedded-audio\" href=\"http://example.org/a&#038;bc.aac\">http://example.org/a&amp;b&lt;c&gt;.aac</a>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of());
        assertThat(run.styles).containsExactlyElementsOf(List.of());
    }

    /** CC-G62: WordPress's answer (php, render-driver av_players t11-g62). */
    @Test
    void g62() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs(
                        "mp3",
                        "http://example.org/a.mp3",
                        "ogg",
                        "http://example.org/a.ogg",
                        "wav",
                        "http://example.org/a.wav")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/a.mp3?_=1\" /><source type=\"audio/ogg\" src=\"http://example.org/a.ogg?_=1\" /><source type=\"audio/wav\" src=\"http://example.org/a.wav?_=1\" /><a href=\"http://example.org/a.mp3\">http://example.org/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G63: WordPress's answer (php, render-driver av_players t11-g63). */
    @Test
    void g63() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("mp3", "http://example.org/a.ogg"))).isEqualTo("");
        assertThat(run.scripts).containsExactlyElementsOf(List.of());
        assertThat(run.styles).containsExactlyElementsOf(List.of());
    }

    /** CC-G63: WordPress's answer (php, render-driver av_players t11-g63-loop). */
    @Test
    void g63Loop() {
        Run run = new Run(5, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("mp3", "http://example.org/a.ogg")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-5-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/2026/11/song.mp3?_=1\" /><source type=\"audio/ogg\" src=\"http://example.org/a.ogg?_=1\" /><a href=\"http://example.org/wp-content/uploads/2026/11/song.mp3\">http://example.org/wp-content/uploads/2026/11/song.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G64: WordPress's answer (php, render-driver av_players t11-g64). */
    @Test
    void g64() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://example.org/a.mp3", "ogg", "http://example.org/a.ogg")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/a.mp3?_=1\" /><source type=\"audio/ogg\" src=\"http://example.org/a.ogg?_=1\" /><a href=\"http://example.org/a.mp3\">http://example.org/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G65: WordPress's answer (php, render-driver av_players t11-g65). */
    @Test
    void g65() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://example.org/a.mp3?x=1&y=2")))
                .isEqualTo(
                        "<a class=\"wp-embedded-audio\" href=\"http://example.org/a.mp3?x=1&#038;y=2\">http://example.org/a.mp3?x=1&amp;y=2</a>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of());
        assertThat(run.styles).containsExactlyElementsOf(List.of());
    }

    /** CC-G66: WordPress's answer (php, render-driver av_players t11-g66). */
    @Test
    void g66() {
        Run run = new Run(5, OptionalInt.empty(), false);
        assertThat(run.audio(Map.of()))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-5-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/2026/11/song.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/2026/11/song.mp3\">http://example.org/wp-content/uploads/2026/11/song.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G67: WordPress's answer (php, render-driver av_players t11-g67). */
    @Test
    void g67() {
        Run run = new Run(7, OptionalInt.empty(), false);
        assertThat(run.audio(Map.of())).isEqualTo("");
        assertThat(run.scripts).containsExactlyElementsOf(List.of());
        assertThat(run.styles).containsExactlyElementsOf(List.of());
    }

    /** CC-G68: WordPress's answer (php, render-driver av_players t11-g68). */
    @Test
    void g68() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://example.org/A.MP3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/A.MP3?_=1\" /><a href=\"http://example.org/A.MP3\">http://example.org/A.MP3</a></audio>");
        assertThat(run.audio(attrs("src", "http://example.org/a.m4a")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-2\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/a.m4a?_=2\" /><a href=\"http://example.org/a.m4a\">http://example.org/a.m4a</a></audio>");
        assertThat(run.audio(attrs("src", "http://example.org/a.flac")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-3\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/flac\" src=\"http://example.org/a.flac?_=3\" /><a href=\"http://example.org/a.flac\">http://example.org/a.flac</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G70: WordPress's answer (php, render-driver av_players t11-g70). */
    @Test
    void g70() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://e.org/my song.mp3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://e.org/my%20song.mp3?_=1\" /><a href=\"http://e.org/my%20song.mp3\">http://e.org/my%20song.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://e.org/a.mp3?_=9")))
                .isEqualTo("<a class=\"wp-embedded-audio\" href=\"http://e.org/a.mp3?_=9\">http://e.org/a.mp3?_=9</a>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G119 (CC39, H8): WordPress's answer (php, render-driver av_players t11-g119). */
    @Test
    void g119() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs(
                        "src",
                        "http://example.org/wp-content/uploads/a.mp3",
                        "loop",
                        "no",
                        "muted",
                        "off",
                        "autoplay",
                        " false")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" loop autoplay muted preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.audio(attrs(
                        "src",
                        "http://example.org/wp-content/uploads/a.mp3",
                        "loop",
                        "FALSE",
                        "muted",
                        "0",
                        "autoplay",
                        "")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-2\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=2\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G71, CC-G72: WordPress's answer (php, render-driver av_players t11-g71). */
    @Test
    void g71() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G73: WordPress's answer (php, render-driver av_players t11-g73). */
    @Test
    void g73() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1920", "height", "1080"), ""))
                .isEqualTo(
                        "<div style=\"width: 1920px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"1920\" height=\"1080\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G74: WordPress's answer (php, render-driver av_players t11-g74). */
    @Test
    void g74() {
        Run run = new Run(0, OptionalInt.of(640), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1920", "height", "1080"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G75: WordPress's answer (php, render-driver av_players t11-g75). */
    @Test
    void g75() {
        Run run = new Run(0, OptionalInt.of(500), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1000", "height", "563"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"500\" height=\"282\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G76: WordPress's answer (php, render-driver av_players t11-g76). */
    @Test
    void g76() {
        Run run = new Run(0, OptionalInt.of(500), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"500\" height=\"281\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "400", "height", "300"), ""))
                .isEqualTo(
                        "<div style=\"width: 400px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"400\" height=\"300\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=2\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G76: WordPress's answer (php, render-driver av_players t11-g76-800). */
    @Test
    void g76800() {
        Run run = new Run(0, OptionalInt.of(800), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "400", "height", "300"), ""))
                .isEqualTo(
                        "<div style=\"width: 400px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"400\" height=\"300\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G77: WordPress's answer (php, render-driver av_players t11-g77). */
    @Test
    void g77() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "50%", "height", "abc"), ""))
                .isEqualTo(
                        "<div style=\"width: 50px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"50\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G78: WordPress's answer (php, render-driver av_players t11-g78). */
    @Test
    void g78() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "0", "height", "0"), ""))
                .isEqualTo(
                        "<div style=\"\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G79: WordPress's answer (php, render-driver av_players t11-g79). */
    @Test
    void g79() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(
                        attrs("src", "http://example.org/v.webm", "poster", "http://example.org/p.jpg?a=1&b=2"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" poster=\"http://example.org/p.jpg?a=1&#038;b=2\" preload=\"metadata\" controls=\"controls\"><source type=\"video/webm\" src=\"http://example.org/v.webm?_=1\" /><a href=\"http://example.org/v.webm\">http://example.org/v.webm</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G80: WordPress's answer (php, render-driver av_players t11-g80). */
    @Test
    void g80() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(
                        attrs(
                                "src",
                                "http://example.org/v.mp4",
                                "loop",
                                "yes",
                                "autoplay",
                                "true",
                                "muted",
                                "1",
                                "preload",
                                "none"),
                        ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" loop autoplay muted preload=\"none\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G81: WordPress's answer (php, render-driver av_players t11-g81). */
    @Test
    void g81() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "preload", "lazy"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G82: WordPress's answer (php, render-driver av_players t11-g82). */
    @Test
    void g82() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://www.youtube.com/watch?v=abc123&feature=share"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/youtube\" src=\"https://www.youtube.com/watch?v=abc123&#038;_=1\" /><a href=\"https://www.youtube.com/watch?v=abc123\">https://www.youtube.com/watch?v=abc123</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G83: WordPress's answer (php, render-driver av_players t11-g83). */
    @Test
    void g83() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "https://youtu.be/abc123"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/youtube\" src=\"https://youtu.be/abc123?_=1\" /><a href=\"https://youtu.be/abc123\">https://youtu.be/abc123</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G84: WordPress's answer (php, render-driver av_players t11-g84). */
    @Test
    void g84() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://vimeo.com/12345?autoplay=1", "loop", "1"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" loop preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://vimeo.com/12345?loop=1&#038;_=1\" /><a href=\"https://vimeo.com/12345?loop=1\">https://vimeo.com/12345?loop=1</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("mediaelement-vimeo", "wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G85: WordPress's answer (php, render-driver av_players t11-g85). */
    @Test
    void g85() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "https://player.vimeo.com/video/12345"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://player.vimeo.com/video/12345?loop=0&#038;_=1\" /><a href=\"https://player.vimeo.com/video/12345?loop=0\">https://player.vimeo.com/video/12345?loop=0</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("mediaelement-vimeo", "wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G86: WordPress's answer (php, render-driver av_players t11-g86). */
    @Test
    void g86() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(
                        attrs("src", "http://example.org/v.mp4"), "\n\t<track kind=\"captions\" src=\"c.vtt\" />\n"))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><track kind=\"captions\" src=\"c.vtt\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4"), "  <track kind=\"captions\" src=\"c.vtt\" />  "))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=2\" /><track kind=\"captions\" src=\"c.vtt\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G87: WordPress's answer (php, render-driver av_players t11-g87). */
    @Test
    void g87() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.avi"), ""))
                .isEqualTo(
                        "<a class=\"wp-embedded-video\" href=\"http://example.org/v.avi\">http://example.org/v.avi</a>");
        assertThat(run.video(attrs("src", "http://example.org/v.mov"), ""))
                .isEqualTo(
                        "<a class=\"wp-embedded-video\" href=\"http://example.org/v.mov\">http://example.org/v.mov</a>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of());
        assertThat(run.styles).containsExactlyElementsOf(List.of());
    }

    /** CC-G88: WordPress's answer (php, render-driver av_players t11-g88). */
    @Test
    void g88() {
        Run run = new Run(6, OptionalInt.empty(), false);
        assertThat(run.video(Map.of(), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-6-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/wp-content/uploads/2026/11/clip.mp4?_=1\" /><a href=\"http://example.org/wp-content/uploads/2026/11/clip.mp4\">http://example.org/wp-content/uploads/2026/11/clip.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G88: WordPress's answer (php, render-driver av_players t11-g88-none). */
    @Test
    void g88None() {
        Run run = new Run(7, OptionalInt.empty(), false);
        assertThat(run.video(Map.of(), "")).isEqualTo("");
        assertThat(run.scripts).containsExactlyElementsOf(List.of());
        assertThat(run.styles).containsExactlyElementsOf(List.of());
    }

    /** CC-G89: WordPress's answer (php, render-driver av_players t11-g89). */
    @Test
    void g89() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.m4v", "class", "big"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"big\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.m4v?_=1\" /><a href=\"http://example.org/v.m4v\">http://example.org/v.m4v</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** CC-G92: WordPress's answer (php, render-driver av_players t11-g92). */
    @Test
    void g92() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("flv", "http://example.org/v.flv"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/x-flv\" src=\"http://example.org/v.flv?_=1\" /><a href=\"http://example.org/v.flv\">http://example.org/v.flv</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-admin). */
    @Test
    void vidAdmin() {
        Run run = new Run(0, OptionalInt.of(800), true);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1000", "height", "563"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "700", "height", "563"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"640\" height=\"515\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=2\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-3\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=3\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-cw-neg). */
    @Test
    void vidCwNeg() {
        Run run = new Run(0, OptionalInt.of(-5), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1000", "height", "563"), ""))
                .isEqualTo(
                        "<div style=\"width: -5px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"5\" height=\"3\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-cw-zero). */
    @Test
    void vidCwZero() {
        Run run = new Run(0, OptionalInt.of(0), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1000", "height", "563"), ""))
                .isEqualTo(
                        "<div style=\"width: 1000px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"1000\" height=\"563\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-int-cast). */
    @Test
    void vidIntCast() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "-50", "height", "1e3"), ""))
                .isEqualTo(
                        "<div style=\"width: -50px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"50\" height=\"1000\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1.9", "height", "2.5"), ""))
                .isEqualTo(
                        "<div style=\"width: 1px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"1\" height=\"2\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=2\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(
                        attrs("src", "http://example.org/v.mp4", "width", "1e400", "height", "0.99999999999999999"),
                        ""))
                .isEqualTo(
                        "<div style=\"width: 0px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-3\" height=\"1\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=3\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "9e99", "height", "-9e30"), ""))
                .isEqualTo(
                        "<div style=\"width: 9223372036854775807px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-4\" width=\"9223372036854775807\" height=\"9.2233720368548E+18\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=4\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(
                        attrs(
                                "src",
                                "http://example.org/v.mp4",
                                "width",
                                "9007199254740993.5",
                                "height",
                                "2.9999999999999999"),
                        ""))
                .isEqualTo(
                        "<div style=\"width: 9007199254740994px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-5\" width=\"9007199254740994\" height=\"3\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=5\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-int-cast-cw). */
    @Test
    void vidIntCastCw() {
        Run run = new Run(0, OptionalInt.of(500), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1000", "height", "56.3"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"500\" height=\"28\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1000", "height", "50%"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"500\" height=\"25\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=2\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", " 1000", "height", "563"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-3\" width=\"500\" height=\"282\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=3\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1000 ", "height", "563"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-4\" width=\"500\" height=\"282\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=4\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "1e3", "height", "1e400"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-5\" width=\"500\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=5\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "0x400", "height", "5"), ""))
                .isEqualTo(
                        "<div style=\"width: 0px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-6\" height=\"5\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=6\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "600.5", "height", "300"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-7\" width=\"500\" height=\"250\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=7\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "9e99", "height", "9e99"), ""))
                .isEqualTo(
                        "<div style=\"width: 500px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-8\" width=\"500\" height=\"500\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=8\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "width", "400", "height", "-9e30"), ""))
                .isEqualTo(
                        "<div style=\"width: 400px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-9\" width=\"400\" height=\"9.2233720368548E+18\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=9\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-empty-attrs). */
    @Test
    void vidEmptyAttrs() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "class", "", "poster", "0"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video id=\"video-0-1\" width=\"640\" height=\"360\" poster=\"http://0\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://example.org/v.mp4", "class", "0", "preload", ""), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video id=\"video-0-2\" width=\"640\" height=\"360\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=2\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.audio(attrs(
                        "src",
                        "http://example.org/wp-content/uploads/a.mp3",
                        "class",
                        "0",
                        "style",
                        "0",
                        "preload",
                        "0")))
                .isEqualTo(
                        "<audio class=\"0\" id=\"audio-0-1\" style=\"0\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=1\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://example.org/wp-content/uploads/a.mp3", "class", "", "style", "")))
                .isEqualTo(
                        "<audio class=\"\" id=\"audio-0-2\" preload=\"none\" style=\"\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/wp-content/uploads/a.mp3?_=2\" /><a href=\"http://example.org/wp-content/uploads/a.mp3\">http://example.org/wp-content/uploads/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-urls). */
    @Test
    void vidUrls() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "https://youtu.be/abc?feature=x&t=1 "), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/youtube\" src=\"https://youtu.be/abc?t=1+&#038;_=1\" /><a href=\"https://youtu.be/abc?t=1+\">https://youtu.be/abc?t=1+</a></video></div>");
        assertThat(run.video(attrs("src", "http://evil.com/x.vimeo.com/y", "loop", "false"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://evil.com/x.vimeo.com/y?loop=1&#038;_=2\" /><a href=\"https://evil.com/x.vimeo.com/y?loop=1\">https://evil.com/x.vimeo.com/y?loop=1</a></video></div>");
        assertThat(run.video(attrs("src", "https://vimeo.com/1#x?y", "loop", "0"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-3\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://vimeo.com/1?loop=0&#038;_=3\" /><a href=\"https://vimeo.com/1?loop=0\">https://vimeo.com/1?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "http:///x.vimeo.com/"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-4\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://?loop=0&#038;_=4\" /><a href=\"https://?loop=0\">https://?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "https://VIMEO.com/x"), ""))
                .isEqualTo("<a class=\"wp-embedded-video\" href=\"https://VIMEO.com/x\">https://VIMEO.com/x</a>");
        assertThat(run.video(attrs("src", "https://vimeo.com:8080/x?q#f"), ""))
                .isEqualTo(
                        "<a class=\"wp-embedded-video\" href=\"https://vimeo.com:8080/x?q#f\">https://vimeo.com:8080/x?q#f</a>");
        assertThat(run.video(attrs("src", "https://u:p@vimeo.com/x"), ""))
                .isEqualTo(
                        "<a class=\"wp-embedded-video\" href=\"https://u:p@vimeo.com/x\">https://u:p@vimeo.com/x</a>");
        assertThat(run.video(attrs("src", "http://vimeo.com/x\ny"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-8\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://vimeo.com/x_y?loop=0&#038;_=8\" /><a href=\"https://vimeo.com/x_y?loop=0\">https://vimeo.com/x_y?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "HTTPS://YOUTU.BE/abc"), ""))
                .isEqualTo("<a class=\"wp-embedded-video\" href=\"https://YOUTU.BE/abc\">HTTPS://YOUTU.BE/abc</a>");
        assertThat(run.video(attrs("src", "http://youtube.com/watchme"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-10\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/youtube\" src=\"https://youtube.com/watchme?_=10\" /><a href=\"https://youtube.com/watchme\">https://youtube.com/watchme</a></video></div>");
        assertThat(run.video(attrs("src", "https://youtu.be/x?_=7"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-11\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/youtube\" src=\"https://youtu.be/x?_=11\" /><a href=\"https://youtu.be/x?_=7\">https://youtu.be/x?_=7</a></video></div>");
        assertThat(run.video(
                        attrs(
                                "src",
                                "https://www.youtube.com/watch?v=1&feature=a&feature=b#t",
                                "mp4",
                                "http://x/a.mp4?_=4"),
                        ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-12\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/youtube\" src=\"https://www.youtube.com/watch?v=1&#038;_=12#t\" /><source type=\"\" src=\"http://x/a.mp4?_=12\" /><a href=\"https://www.youtube.com/watch?v=1#t\">https://www.youtube.com/watch?v=1#t</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-aud-sources). */
    @Test
    void audSources() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://x/a.mp3", "mp3", "http://x/b.txt", "ogg", "http://x/c")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=1\" /><source type=\"text/plain\" src=\"http://x/b.txt?_=1\" /><source type=\"\" src=\"http://x/c?_=1\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.audio(attrs("ogg", "http://x/a.ogg", "mp3", "http://x/b.mp3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-2\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/b.mp3?_=2\" /><source type=\"audio/ogg\" src=\"http://x/a.ogg?_=2\" /><a href=\"http://x/b.mp3\">http://x/b.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "0"))).isEqualTo("");
        assertThat(run.audio(attrs("mp3", "0"))).isEqualTo("");
        assertThat(run.audio(attrs("src", "http://x/a.m4b")))
                .isEqualTo("<a class=\"wp-embedded-audio\" href=\"http://x/a.m4b\">http://x/a.m4b</a>");
        assertThat(run.audio(attrs("src", "javascript:alert(1)//a.mp3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-6\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"\" /><a href=\"\"></a></audio>");
        assertThat(run.audio(attrs("src", "http://x/a.mp3\n")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-7\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=7\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://x/a b&amp;c.mp3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-8\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a%20b&#038;c.mp3?_=8\" /><a href=\"http://x/a%20b&#038;c.mp3\">http://x/a%20b&#038;c.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-aud-query). */
    @Test
    void audQuery() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs(
                        "src",
                        "http://x/a.mp3",
                        "mp3",
                        "http://x/b.mp3?a=1&a=2",
                        "ogg",
                        "http://x/c.ogg?a.b=1&c d=2#f",
                        "wav",
                        "http://x/d.wav?x=%26y&q=a%20b+c&z[]=1&z[]=2&e")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=1\" /><source type=\"\" src=\"http://x/b.mp3?a=2&#038;_=1\" /><source type=\"\" src=\"http://x/c.ogg?a_b=1&#038;c_d=2&#038;_=1#f\" /><source type=\"\" src=\"http://x/d.wav?x=%26y&#038;q=a+b+c&#038;z%5B0%5D=1&#038;z%5B1%5D=2&#038;e&#038;_=1\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** php probe: WordPress's answer (php, render-driver av_players t11-vid-content). */
    @Test
    void vidContent() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://x/a.mp4"), "a\r\n\tb  "))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://x/a.mp4?_=1\" />ab<a href=\"http://x/a.mp4\">http://x/a.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://x/a.mp4"), "0"))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://x/a.mp4?_=2\" /><a href=\"http://x/a.mp4\">http://x/a.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://x/a.mp4"), "\n0\n"))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-3\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://x/a.mp4?_=3\" />0<a href=\"http://x/a.mp4\">http://x/a.mp4</a></video></div>");
        assertThat(run.video(attrs("src", "http://x/a.mp4"), "a\rb\t"))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-4\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://x/a.mp4?_=4\" />a\rb<a href=\"http://x/a.mp4\">http://x/a.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** Fix round (review finding): WordPress's answer (php, render-driver av_players t11-fix-scheme). */
    @Test
    void fixScheme() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "HTTP://example.org/a.mp3")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://example.org/a.mp3?_=1\" /><a href=\"http://example.org/a.mp3\">http://example.org/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://x/a.mp3", "ogg", "HTTPS://x/b.ogg?b=1")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-2\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=2\" /><source type=\"\" src=\"https://x/b.ogg?b=1&#038;_=2\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.video(attrs("src", "HTTP://example.org/v.mp4"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://example.org/v.mp4?_=1\" /><a href=\"http://example.org/v.mp4\">http://example.org/v.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** Fix round (review finding): WordPress's answer (php, render-driver av_players t11-fix-mangle). */
    @Test
    void fixMangle() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs(
                        "src",
                        "http://x/a.mp3",
                        "ogg",
                        "http://x/b.ogg?a[.b=1&a[b[c.d=2&[x=3&y=4& [z=5&a b[c d=6&a[b%00c]=7")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=1\" /><source type=\"\" src=\"http://x/b.ogg?a__b=1&#038;a_b_c_d=6&#038;y=4&#038;a_b=7&#038;_=1\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** Fix round (review finding): WordPress's answer (php, render-driver av_players t11-fix-nul). */
    @Test
    void fixNul() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.audio(attrs("src", "http://x/a.mp3", "ogg", "http://x/b.ogg?a=1\u0000&c=2")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-1\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=1\" /><source type=\"\" src=\"http://x/b.ogg?a=1&#038;_=1\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://x/a.mp3", "ogg", "http://x/b.ogg?a%00b=1&c=2")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-2\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=2\" /><source type=\"\" src=\"http://x/b.ogg?a=1&#038;c=2&#038;_=2\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://x/a.mp3", "ogg", "http://x/b.ogg?a\u0000b=1&c=2")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-3\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=3\" /><source type=\"\" src=\"http://x/b.ogg?a&#038;_=3\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.audio(attrs("src", "http://x/a.mp3", "ogg", "http://x/b.ogg?x=a%00b")))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-0-4\" preload=\"none\" style=\"width: 100%;\" controls=\"controls\"><source type=\"audio/mpeg\" src=\"http://x/a.mp3?_=4\" /><source type=\"\" src=\"http://x/b.ogg?x=a%00b&#038;_=4\" /><a href=\"http://x/a.mp3\">http://x/a.mp3</a></audio>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** Fix round (review finding): WordPress's answer (php, render-driver av_players t11-fix-port). */
    @Test
    void fixPort() {
        Run run = new Run(0, OptionalInt.empty(), false);
        assertThat(run.video(attrs("src", "http://h:0x/a.vimeo.com/1"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://h/a.vimeo.com/1?loop=0&#038;_=1\" /><a href=\"https://h/a.vimeo.com/1?loop=0\">https://h/a.vimeo.com/1?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "http://h:12ab/a.vimeo.com/2"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-2\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://h/a.vimeo.com/2?loop=0&#038;_=2\" /><a href=\"https://h/a.vimeo.com/2?loop=0\">https://h/a.vimeo.com/2?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "http://h: 1/a.vimeo.com/3"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-3\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://h/a.vimeo.com/3?loop=0&#038;_=3\" /><a href=\"https://h/a.vimeo.com/3?loop=0\">https://h/a.vimeo.com/3?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "http://h:-1/a.vimeo.com/4"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-4\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://?loop=0&#038;_=4\" /><a href=\"https://?loop=0\">https://?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "http://h:+1/a.vimeo.com/5"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-5\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://h/a.vimeo.com/5?loop=0&#038;_=5\" /><a href=\"https://h/a.vimeo.com/5?loop=0\">https://h/a.vimeo.com/5?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "http://h:99999/a.vimeo.com/6"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-6\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://?loop=0&#038;_=6\" /><a href=\"https://?loop=0\">https://?loop=0</a></video></div>");
        assertThat(run.video(attrs("src", "http://h:00080/a.vimeo.com/7"), ""))
                .isEqualTo(
                        "<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-7\" width=\"640\" height=\"360\" preload=\"metadata\" controls=\"controls\"><source type=\"video/vimeo\" src=\"https://h/a.vimeo.com/7?loop=0&#038;_=7\" /><a href=\"https://h/a.vimeo.com/7?loop=0\">https://h/a.vimeo.com/7?loop=0</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("mediaelement-vimeo", "wp-mediaelement"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /** Fix round (review finding): WordPress's answer (php, render-driver av_players t11-fix-int-min). */
    @Test
    void fixIntMin() {
        Run run = new Run(0, OptionalInt.of(-5), false);
        assertThat(run.video(attrs("src", "http://x/a.mp4", "width", "5.", "height", "-9223372036854775808"), ""))
                .isEqualTo(
                        "<div style=\"width: -5px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\" width=\"5\" height=\"9.2233720368548E+18\" preload=\"metadata\" controls=\"controls\"><source type=\"video/mp4\" src=\"http://x/a.mp4?_=1\" /><a href=\"http://x/a.mp4\">http://x/a.mp4</a></video></div>");
        assertThat(run.scripts).containsExactlyElementsOf(List.of("wp-mediaelement", "mediaelement-vimeo"));
        assertThat(run.styles).containsExactlyElementsOf(List.of("wp-mediaelement"));
    }

    /**
     * README D35: a zero width scaled to a negative content width stops WordPress with a DivisionByZeroError (php,
     * t11-fix-div-zero); QuarkWord keeps the given dimensions.
     */
    @Test
    void aZeroWidthScaledToANegativeContentWidthIsKept() {
        Run run = new Run(0, OptionalInt.of(-5), false);
        assertThat(run.video(attrs("src", "http://x/a.mp4", "width", "0", "height", "10"), ""))
                .startsWith("<div style=\"\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-0-1\""
                        + " height=\"10\" preload=\"metadata\"");
    }

    /** An attached file whose URL is empty plays nothing, as WordPress stops on an empty attachment URL. */
    @Test
    void anAttachedFileWithoutAUrlPlaysNothing() {
        Set<String> styles = new LinkedHashSet<>();
        MediaPlayers.Env env = new MediaPlayers.Env(
                5, new PlayerCounters(), OptionalInt.empty(), false, styles::add, h -> {}, kind -> Optional.of(""));
        assertThat(MediaPlayers.audio(attrs(), env)).isEmpty();
        assertThat(MediaPlayers.video(attrs(), "", env)).isEmpty();
        assertThat(styles).isEmpty();
    }
}
