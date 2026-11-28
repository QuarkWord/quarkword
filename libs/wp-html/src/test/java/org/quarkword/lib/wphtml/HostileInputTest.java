package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpkses.HtmlDecoder;
import org.quarkword.lib.wpkses.Kses;

class HostileInputTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    /**
     * Runs {@code work} under the time limit and bounds what it allocates on its own thread by the input's
     * {@code size} (characters; a JSON input passes its character count).
     */
    static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    // Task 1: lib-wp-kses's esc_url and decoder, which the processor uses; also the kses parity cases
    // m3e-escurl-amps-1mb, m3e-escurl-breaks-1mb, m3e-decode-text-amps-5mb and m3e-decode-attribute-notin-1mb
    @Test
    void escUrlAndDecoderAreLinear() {
        Kses kses = Kses.wordPress();
        String amps = "http://e.com/" + "a&".repeat(500_000);
        assertThat(bounded("esc_url amps", amps.length(), () -> kses.escUrl(amps)))
                .isEqualTo("http://e.com/" + "a&#038;".repeat(500_000));
        // removing each %0d forms another one: WordPress's answer is the bare host
        String breaks = "http://e.com/" + "%0%0dd".repeat(200_000);
        assertThat(bounded("esc_url nested breaks", breaks.length(), () -> kses.escUrl(breaks)))
                .isEqualTo("http://e.com/");
        String entities = "&amp;".repeat(1_000_000);
        assertThat(bounded("decode_text", entities.length(), () -> HtmlDecoder.decodeText(entities)))
                .isEqualTo("&".repeat(1_000_000));
        // WordPress's answer: the legacy "&not" before a letter stays as it is in an attribute
        String notin = "&notin".repeat(200_000);
        assertThat(bounded("decode_attribute", notin.length(), () -> HtmlDecoder.decodeAttribute(notin)))
                .isEqualTo(notin);
    }

    // Task 2: the tokenizer; each input is also a programmatic parity case (ht-g337, ht-g338, ht-g339 and t2-*)
    @Test
    void tokenizerIsLinear() {
        // G337
        String text = "a<3 ".repeat(1_300_000);
        HtmlTagProcessor p = new HtmlTagProcessor(text);
        boolean found = bounded("G337 5MB text", text.length(), () -> p.nextTag());
        assertThat(found).isFalse();
        assertThat(p.getUpdatedHtml()).isSameAs(text);
        // G338
        String nested = "<div>".repeat(50_000);
        assertThat(bounded("G338 50k openers", nested.length(), () -> {
                    HtmlTagProcessor q = new HtmlTagProcessor(nested);
                    int n = 0;
                    while (q.nextTag()) {
                        n++;
                    }
                    return n;
                }))
                .isEqualTo(50_000);
        // G339
        String longName = "<" + "a".repeat(100_000) + ">";
        assertThat(bounded("G339 100k name", longName.length(), () -> {
                    HtmlTagProcessor q = new HtmlTagProcessor(longName);
                    q.nextTag();
                    return q.getTag().length();
                }))
                .isEqualTo(100_000);
        // t2-comment-1mb: an unclosed comment is incomplete
        String comment = "<!--" + "a".repeat(1_000_000);
        HtmlTagProcessor c = new HtmlTagProcessor(comment);
        boolean commentToken = bounded("unclosed comment", comment.length(), () -> c.nextToken());
        assertThat(commentToken).isFalse();
        assertThat(c.pausedAtIncompleteToken()).isTrue();
        // t2-style-partials: each partial closer resumes the search where it stopped matching
        String style = "<style>" + "</styl".repeat(200_000) + "</style>";
        assertThat(bounded("style partial closers", style.length(), () -> Functions.toks(style)))
                .isEqualTo("STYLE");
        // t2-script-escapes
        String script = "<script>" + "<!--<script>".repeat(100_000);
        HtmlTagProcessor s = new HtmlTagProcessor(script);
        boolean scriptToken = bounded("script escapes", script.length(), () -> s.nextToken());
        assertThat(scriptToken).isFalse();
        assertThat(s.pausedAtIncompleteToken()).isTrue();
        // t2-lt-1mb: WordPress's answer is one text token
        String lts = "<".repeat(1_000_000);
        assertThat(bounded("1M '<'", lts.length(), () -> Functions.toks(lts))).isEqualTo("#text{" + lts + "}");
        // t2-attrs-unclosed: WordPress's answer
        String attrs = "<a " + "b=\"".repeat(200_000);
        assertThat(bounded("unclosed attributes", attrs.length(), () -> Functions.toks(attrs)))
                .isEqualTo("INCOMPLETE");
        // t2-funky-1mb: WordPress's answer
        String funky = "</%".repeat(300_000);
        assertThat(bounded("unclosed funky comments", funky.length(), () -> Functions.toks(funky)))
                .isEqualTo("INCOMPLETE");
        // t2-script-names-run-out: a script closer whose last attribute name runs to the end is no closer, and the
        // search goes on; WordPress reads every later candidate's attributes again, which is quadratic
        String namesRunOut = "<script>" + "</script a".repeat(200_000);
        assertThat(bounded(
                        "script closers whose names run out", namesRunOut.length(), () -> Functions.toks(namesRunOut)))
                .isEqualTo("INCOMPLETE");
        String quotedCloser = "<script>" + "</script x=\"</script>\" c".repeat(100_000);
        assertThat(bounded("script closer inside a value", quotedCloser.length(), () -> Functions.toks(quotedCloser)))
                .isEqualTo("SCRIPT #text{\" c} INCOMPLETE");
    }

    // Task 3: reading; each input is also a programmatic parity case (ht-g334, ht-g335a and t3-*)
    @Test
    void readingIsLinear() {
        // G334
        String longValue = "<a t=\"" + "x".repeat(1 << 20) + "\">";
        assertThat(bounded("G334 1MB value", longValue.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(longValue);
                    p.nextTag();
                    return p.getAttribute("t").length();
                }))
                .isEqualTo(1_048_576);
        // G335, the read part: 10,000 attributes, 100 distinct names
        String attributes = manyAttributes();
        HtmlTagProcessor many = new HtmlTagProcessor(attributes);
        many.nextTag();
        assertThat(bounded("G335 names", attributes.length(), () -> many.getAttributeNamesWithPrefix("")))
                .hasSize(100)
                .startsWith("a0", "a1");
        assertThat(many.getAttribute("a7")).isEqualTo("7");
        // t3-entities
        String entities = "<a t=\"" + "&amp;".repeat(200_000) + "\">";
        assertThat(bounded("t3 entities", entities.length(), () -> valueOf(entities, "t")))
                .isEqualTo("&".repeat(200_000));
        // t3-legacy: WordPress's answer, a legacy name before a letter is not decoded in an attribute
        String legacy = "<a t=\"" + "&notit;".repeat(100_000) + "\">";
        assertThat(bounded("t3 legacy", legacy.length(), () -> valueOf(legacy, "t")))
                .isEqualTo("&notit;".repeat(100_000));
        // t3-many-classes
        String classes = manyClasses(100_000);
        HtmlTagProcessor c = new HtmlTagProcessor(classes);
        c.nextTag();
        assertThat(bounded(
                        "t3 many classes", classes.length(), () -> c.classList().size()))
                .isEqualTo(100_000);
        assertThat(bounded("t3 has_class", classes.length(), () -> c.hasClass("c99999")))
                .isTrue();
        // t3-dup-classes
        String duplicates = "<a class=\"" + "a ".repeat(500_000) + "\">";
        assertThat(bounded("t3 duplicate classes", duplicates.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(duplicates);
                    p.nextTag();
                    return p.classList();
                }))
                .containsExactly("a");
        // t3-many-attrs
        String booleans = "<a " + "b ".repeat(500_000) + ">";
        assertThat(bounded("t3 many attributes", booleans.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(booleans);
                    p.nextTag();
                    return p.getAttributeNamesWithPrefix("");
                }))
                .containsExactly("b");
    }

    /** {@code <a class="c0 c1 … c<n-1>">}. */
    static String manyClasses(int n) {
        StringBuilder html = new StringBuilder("<a class=\"");
        for (int i = 0; i < n; i++) {
            html.append(i == 0 ? "" : " ").append('c').append(i);
        }
        return html.append("\">").toString();
    }

    /** G335's tag: 10,000 attributes {@code a<i % 100>="<i>"}. */
    static String manyAttributes() {
        StringBuilder html = new StringBuilder("<a");
        for (int i = 0; i < 10_000; i++) {
            html.append(" a").append(i % 100).append("=\"").append(i).append('"');
        }
        return html.append('>').toString();
    }

    private static String valueOf(String html, String name) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        p.nextTag();
        return p.getAttribute(name);
    }
}
