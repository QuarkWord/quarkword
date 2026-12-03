package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/**
 * Registration as WordPress's {@code add_shortcode} does it: a later registration of a name replaces the earlier
 * handler, a core one included, and the name keeps its place. WordPress's answer for a later {@code caption} is the
 * driver's {@code do_shortcode} with {@code override}, case {@code sc-override-caption} of
 * {@code render-parity-cases.json}.
 */
class ShortcodeRegistrationTest {

    static CoreShortcodes codes(List<ShortcodeProvider> providers) {
        return new CoreShortcodes(
                providers,
                new CaptionShortcode(TestChain.classicSupports()),
                new GalleryShortcode(new NoRenderMedia(), TestChain.classicSupports()));
    }

    static String render(CoreShortcodes codes, String content) {
        return ScopeAccess.runIn(
                new RequestRenderScope(), () -> codes.shortcodes().apply(content));
    }

    static ShortcodeProvider wrapping(String tag, String label) {
        Map<String, ShortcodeHandler> handlers = new LinkedHashMap<>();
        handlers.put(tag, (sc, ctx) -> "<" + label + ">" + sc.content() + "</" + label + ">");
        return TestChain.provider(handlers);
    }

    @Test
    void aLaterCaptionReplacesTheCoreOneAndLeavesWpCaption() {
        CoreShortcodes codes =
                codes(List.of(TestChain.provider(TestChain.TEST_SHORTCODES), wrapping("caption", "mine")));
        String img = CaptionTest.IMG;
        String out = render(
                codes,
                "[caption id=\"attachment_9\" width=\"300\"]" + img + " Mine[/caption] [wp_caption width=\"300\"]" + img
                        + " Kept[/wp_caption] [u p=1]");
        assertThat(out)
                .isEqualTo("<mine>" + img + " Mine</mine> <div style=\"width: 310px\" class=\"wp-caption alignnone\">"
                        + img + "<p class=\"wp-caption-text\">Kept</p></div> http://x.org/1");
    }

    @Test
    void theNameKeepsItsPlaceInTheRegistry() {
        CoreShortcodes codes = codes(List.of(wrapping("gallery", "ours"), wrapping("year", "y")));
        assertThat(codes.names())
                .containsExactly("wp_caption", "caption", "gallery", "playlist", "audio", "video", "embed", "year");
        assertThat(render(codes, "[gallery ids=\"9\"]")).isEqualTo("<ours></ours>");
    }

    @Test
    void ofTwoProvidersTheLaterWins() {
        CoreShortcodes codes = codes(List.of(wrapping("dup", "first"), wrapping("dup", "second")));
        assertThat(render(codes, "[dup]x[/dup]")).isEqualTo("<second>x</second>");
    }
}
