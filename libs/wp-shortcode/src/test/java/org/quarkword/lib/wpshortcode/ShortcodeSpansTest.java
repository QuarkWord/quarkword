package org.quarkword.lib.wpshortcode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class ShortcodeSpansTest {

    private static final Shortcodes SHORTCODES = Shortcodes.builder(
                    Registries.constant("X", "gallery", "caption", "audio"))
            .build();

    @Test
    void standaloneAndSelfClosingShortcodes() {
        String text = "a [gallery ids=\"1,2\"] b [audio src=x /] c";
        List<ShortcodeSpan> spans = SHORTCODES.spans(text);
        assertThat(spans).hasSize(2);
        ShortcodeSpan gallery = spans.get(0);
        assertThat(gallery.start()).isEqualTo(2);
        assertThat(gallery.end()).isEqualTo(21);
        assertThat(text.substring(gallery.start(), gallery.end())).isEqualTo("[gallery ids=\"1,2\"]");
        assertThat(gallery.shortcode().tag()).isEqualTo("gallery");
        assertThat(gallery.shortcode().attributes().get("ids")).contains("1,2");
        assertThat(text.substring(gallery.attributesStart(), gallery.attributesEnd()))
                .isEqualTo(" ids=\"1,2\"");
        assertThat(gallery.escaped()).isFalse();
        ShortcodeSpan audio = spans.get(1);
        assertThat(text.substring(audio.start(), audio.end())).isEqualTo("[audio src=x /]");
        assertThat(text.substring(audio.attributesStart(), audio.attributesEnd()))
                .isEqualTo(" src=x ");
        assertThat(audio.shortcode().selfClosing()).isTrue();
        assertThat(audio.contentStart()).isEqualTo(audio.contentEnd());
    }

    @Test
    void enclosingShortcodesGiveTheirContentOffsets() {
        String text = "<p>[caption id=\"c1\"]<img src=x> Photo[/caption]</p>";
        ShortcodeSpan caption = SHORTCODES.spans(text).get(0);
        assertThat(text.substring(caption.start(), caption.end()))
                .isEqualTo("[caption id=\"c1\"]<img src=x> Photo[/caption]");
        assertThat(caption.shortcode().enclosing()).isTrue();
        assertThat(text.substring(caption.contentStart(), caption.contentEnd())).isEqualTo("<img src=x> Photo");
        assertThat(caption.shortcode().content()).isEqualTo("<img src=x> Photo");
    }

    @Test
    void nestedShortcodesAreFoundByScanningTheContent() {
        String text = "x [caption]A [gallery ids=\"3\"] B[/caption] y";
        List<ShortcodeSpan> top = SHORTCODES.spans(text);
        assertThat(top).extracting(s -> s.shortcode().tag()).containsExactly("caption");
        ShortcodeSpan caption = top.get(0);
        String content = text.substring(caption.contentStart(), caption.contentEnd());
        List<ShortcodeSpan> inner = SHORTCODES.spans(content);
        assertThat(inner).hasSize(1);
        int at = caption.contentStart() + inner.get(0).start();
        assertThat(at).isEqualTo(text.indexOf("[gallery"));
        assertThat(text.substring(at, caption.contentStart() + inner.get(0).end()))
                .isEqualTo("[gallery ids=\"3\"]");
    }

    @Test
    void escapedShortcodesAreSpansMarkedEscaped() {
        String text = "a [[gallery ids=\"1\"]] b [[caption]x[/caption]] c";
        List<ShortcodeSpan> spans = SHORTCODES.spans(text);
        assertThat(spans).hasSize(2);
        assertThat(text.substring(spans.get(0).start(), spans.get(0).end())).isEqualTo("[[gallery ids=\"1\"]]");
        assertThat(spans.get(0).escaped()).isTrue();
        assertThat(text.substring(spans.get(0).attributesStart(), spans.get(0).attributesEnd()))
                .isEqualTo(" ids=\"1\"");
        assertThat(text.substring(spans.get(1).start(), spans.get(1).end())).isEqualTo("[[caption]x[/caption]]");
        assertThat(spans.get(1).escaped()).isTrue();
        assertThat(text.substring(spans.get(1).contentStart(), spans.get(1).contentEnd()))
                .isEqualTo("x");
    }

    @Test
    void shortcodesInsideHtmlAttributesAreReportedOnTheRawText() {
        String text = "<a title=\"[gallery ids=1]\">&#91;gallery]</a>";
        List<ShortcodeSpan> spans = SHORTCODES.spans(text);
        assertThat(spans).hasSize(1);
        assertThat(spans.get(0).start()).isEqualTo(10);
        assertThat(spans.get(0).shortcode().attributes().get("ids")).contains("1");
    }

    @Test
    void unregisteredNamesAndTextWithoutBracketsGiveNoSpans() {
        assertThat(SHORTCODES.spans("[video src=x] [galleryx]")).isEmpty();
        assertThat(SHORTCODES.spans("plain")).isEmpty();
        assertThat(SHORTCODES.spans("")).isEmpty();
        assertThat(Shortcodes.builder(ShortcodeRegistry.builder().build())
                        .build()
                        .spans("[gallery]"))
                .isEmpty();
    }

    @Test
    void textOutsideTheSpansIsByteIdentical() {
        String text = "é [gallery ids=\"1\"]\n<p>[caption]c[/caption]</p> [[audio]] [/caption] [gallery";
        List<ShortcodeSpan> spans = SHORTCODES.spans(text);
        assertThat(spans).hasSize(3);
        StringBuilder rebuilt = new StringBuilder();
        int last = 0;
        for (ShortcodeSpan span : spans) {
            assertThat(span.start()).isGreaterThanOrEqualTo(last);
            rebuilt.append(text, last, span.start())
                    .append(span.shortcode().match().whole());
            last = span.end();
        }
        rebuilt.append(text, last, text.length());
        assertThat(rebuilt.toString()).isEqualTo(text);
    }

    @Test
    void rewritingOneAttributeInPlaceKeepsEveryOtherByte() {
        String text = "<p>a</p>[gallery  ids=\"1,2\" size=full]tail";
        ShortcodeSpan span = SHORTCODES.spans(text).get(0);
        String rewritten = text.substring(0, span.attributesStart()) + "  ids=\"7,8\" size=full"
                + text.substring(span.attributesEnd());
        assertThat(rewritten).isEqualTo("<p>a</p>[gallery  ids=\"7,8\" size=full]tail");
    }

    // ---- hostile input ----

    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated).as("bytes allocated for %s", label).isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    @Test
    void aHundredThousandShortcodesAreLinear() {
        String one = "[gallery ids=\"1\"]";
        String text = (one + " ").repeat(100_000);
        List<ShortcodeSpan> spans = bounded("100 000 shortcodes", text.length(), () -> SHORTCODES.spans(text));
        assertThat(spans).hasSize(100_000);
        List<Integer> starts = new ArrayList<>();
        for (ShortcodeSpan span : spans) {
            starts.add(span.start());
        }
        assertThat(starts.get(99_999)).isEqualTo(99_999 * (one.length() + 1));
        String unclosed = "[caption]".repeat(100_000);
        assertThat(bounded("100 000 unclosed openers", unclosed.length(), () -> SHORTCODES.spans(unclosed)))
                .hasSize(100_000);
    }
}
