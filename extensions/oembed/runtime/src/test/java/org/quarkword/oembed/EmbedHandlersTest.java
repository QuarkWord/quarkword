package org.quarkword.oembed;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** The embed handlers as the content's {@code [embed]} runs them; every expectation is a php run on WordPress 7.1.3. */
class EmbedHandlersTest {

    private static Optional<EmbedHandlers.Handled> content(String url) {
        return EmbedHandlers.matchInContent(url, OptionalLong.empty(), OptionalLong.empty());
    }

    private static EmbedHandlers.Handled youtube(String watch) {
        return new EmbedHandlers.YouTube(watch);
    }

    @Test
    void youTubeIsTheLeftmostEmbedUrlWithItsIdUrlEncoded() {
        // CC-G139
        assertThat(content("https://www.youtube.com/embed/abc123"))
                .contains(youtube("https://youtube.com/watch?v=abc123"));
        assertThat(content("https://www.youtube.com/embed/abc123?rel=0"))
                .contains(youtube("https://youtube.com/watch?v=abc123%3Frel%3D0"));
        assertThat(content("https://youtube.com/v/a-b_c/x")).contains(youtube("https://youtube.com/watch?v=a-b_c"));
        assertThat(content("HTTPS://WWW.YOUTUBE.COM/EMBED/Xy")).contains(youtube("https://youtube.com/watch?v=Xy"));
        assertThat(content("https://www.youtube.com/V/b")).contains(youtube("https://youtube.com/watch?v=b"));
        assertThat(content("https://www.youtube.com/embed/a%41b"))
                .contains(youtube("https://youtube.com/watch?v=a%2541b"));
        assertThat(content("https://www.youtube.com/embed/x?y#z"))
                .contains(youtube("https://youtube.com/watch?v=x%3Fy%23z"));
        // anywhere in the text, the leftmost match, the id running to the next '/'
        assertThat(content("see http://youtube.com/embed/q.z more"))
                .contains(youtube("https://youtube.com/watch?v=q.z+more"));
        assertThat(content("http://www.youtube.com/embed/a https://youtube.com/v/b"))
                .contains(youtube("https://youtube.com/watch?v=a+https%3A"));
        assertThat(content("zhttps://youtube.com/v/b")).contains(youtube("https://youtube.com/watch?v=b"));
        // no match: an empty id, another host or path, no dot
        assertThat(content("https://www.youtube.com/embed/")).isEmpty();
        assertThat(content("https://www.youtube.com/embed//x")).isEmpty();
        assertThat(content("https://m.youtube.com/embed/zz")).isEmpty();
        assertThat(content("https://www.youtube.com/embedded/zz")).isEmpty();
        assertThat(content("https://wwwXyoutube.com/embed/x")).isEmpty();
        assertThat(content("https://youtubeXcom/embed/x")).isEmpty();
    }

    @Test
    void filesGetTheShortcodeWithTheUrlEscapedForDisplay() {
        assertThat(content("https://example.org/a&b c.mp3"))
                .contains(new EmbedHandlers.Shortcode("[audio src=\"https://example.org/a&#038;b%20c.mp3\" /]"));
        assertThat(content("https://example.org/a.mp3\n"))
                .contains(new EmbedHandlers.Shortcode("[audio src=\"https://example.org/a.mp3\" /]"));
        assertThat(content("https://example.org/a.mp3\n\n")).isEmpty();
        assertThat(content("https://example.org/a.mp4 ")).isEmpty();
        assertThat(content("https://example.org/a&b\".mp4"))
                .contains(new EmbedHandlers.Shortcode("[video  src=\"https://example.org/a&#038;b.mp4\" /]"));
        // the dimensions as given, whatever their sign
        assertThat(EmbedHandlers.matchInContent("https://example.org/a.mp4", OptionalLong.of(0), OptionalLong.of(300)))
                .contains(new EmbedHandlers.Shortcode(
                        "[video width=\"0\" height=\"300\"  src=\"https://example.org/a.mp4\" /]"));
        assertThat(EmbedHandlers.matchInContent("https://example.org/a.mp4", OptionalLong.of(-5), OptionalLong.of(3)))
                .contains(new EmbedHandlers.Shortcode(
                        "[video width=\"-5\" height=\"3\"  src=\"https://example.org/a.mp4\" /]"));
    }
}
