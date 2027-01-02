package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
    // m3e-escurl-amps-1mb, m3e-escurl-breaks-1mb, m3e-decode-text-amps-5mb and m3e-decode-attribute-notin-360kb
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
                    return q.getTag();
                }))
                .isEqualTo("A".repeat(100_000));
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
        // t2-script-alternating-quotes: WordPress's answer (parity at 2,000 repeats)
        String alternating = "<script>" + "</script=\"</script='".repeat(100_000) + "x";
        assertThat(bounded("alternating-quote script closers", alternating.length(), () -> Functions.toks(alternating)))
                .isEqualTo("INCOMPLETE");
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
        List<String> classList = bounded("t3 many classes", classes.length(), () -> c.classList());
        assertThat(classList).hasSize(100_000).startsWith("c0").endsWith("c99999");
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
        // t3-class-query-50k: a class query over many classed tags, none matching
        String classed = "<p class=\"a b c d\">".repeat(50_000);
        assertThat(bounded("t3 class query", classed.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(classed);
                    return p.nextTag(TagQuery.ofClass("zz"));
                }))
                .isFalse();
    }

    // Task 4: writing; each input is also a programmatic parity case (ht-g274, ht-g335, ht-g336 and t4-*)
    @Test
    void writingIsLinear() {
        // G336
        String paragraphs = "<p>x</p>".repeat(100_000);
        assertThat(bounded("G336 100k edited tags", paragraphs.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(paragraphs);
                    int n = 0;
                    while (p.nextTag("p")) {
                        p.addClass("c");
                        n++;
                    }
                    return List.of(n, p.getUpdatedHtml().length() - paragraphs.length());
                }))
                .containsExactly(100_000, 1_000_000);
        // G335: removing a name removes all of its 100 occurrences
        String attributes = manyAttributes();
        HtmlTagProcessor many = new HtmlTagProcessor(attributes);
        many.nextTag();
        assertThat(many.getAttributeNamesWithPrefix("")).hasSize(100);
        assertThat(many.getAttribute("a7")).isEqualTo("7");
        String removed = bounded("G335 remove", attributes.length(), () -> {
            many.removeAttribute("a5");
            return many.getUpdatedHtml();
        });
        assertThat(removed).isEqualTo(manyAttributesWithout5()).doesNotContain(" a5=");
        // G274: more than 1,000 queued edits
        String italics = "<i>".repeat(1500);
        assertThat(bounded("G274 1500 edits", italics.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(italics);
                    while (p.nextTag()) {
                        p.setAttribute("a", "1");
                    }
                    return p.getUpdatedHtml();
                }))
                .hasSize("<i a=\"1\">".length() * 1500)
                .isEqualTo("<i a=\"1\">".repeat(1500));
        // t4-many-new: 10,000 new attributes on one tag, in the order of their texts
        assertThat(bounded("t4 many new attributes", 200_000, () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor("<a>");
                    p.nextTag();
                    for (int i = 0; i < 10_000; i++) {
                        p.setAttribute("n" + i, "1");
                    }
                    return p.getUpdatedHtml();
                }))
                .isEqualTo(manyNewAttributes());
        // t4-escape-1mb
        String specials = "<>&\"'".repeat(200_000);
        assertThat(bounded("t4 escape 1MB", specials.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor("<a>");
                    p.nextTag();
                    p.setAttribute("t", specials);
                    return p.getUpdatedHtml();
                }))
                .isEqualTo("<a t=\"" + "&lt;&gt;&amp;&quot;&apos;".repeat(200_000) + "\">");
        // t4-class-10k
        assertThat(bounded("t4 10k classes", 200_000, () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor("<a>");
                    p.nextTag();
                    for (int i = 0; i < 10_000; i++) {
                        p.addClass("c" + i);
                    }
                    return p.getUpdatedHtml();
                }))
                .isEqualTo(manyClasses(10_000));
        // D6: 50,000 duplicates of one attribute removed twice; WordPress's output would grow quadratically
        String duplicates = "<a" + " id=1".repeat(50_000) + ">tail";
        assertThat(bounded("t4 50k duplicates removed twice", duplicates.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(duplicates);
                    p.nextTag();
                    p.removeAttribute("id");
                    p.removeAttribute("ID");
                    return p.getUpdatedHtml();
                }))
                .isEqualTo("<a" + " ".repeat(50_000) + ">tail");
    }

    // Task 5: bookmarks and seek; each input is also a programmatic parity case (t5-*)
    @Test
    void bookmarksAreBounded() {
        // t5-seeks: the 1,001st seek is refused (HT32)
        List<Boolean> seeks = bounded("t5 1001 seeks", 6, () -> {
            HtmlTagProcessor p = new HtmlTagProcessor("<a><b>");
            p.nextTag();
            p.setBookmark("a");
            p.nextTag();
            p.setBookmark("b");
            List<Boolean> results = new ArrayList<>();
            for (int i = 0; i < 1001; i++) {
                results.add(p.seek(i % 2 == 0 ? "a" : "b"));
            }
            return results;
        });
        assertThat(seeks).hasSize(1001).containsOnly(true, false);
        assertThat(seeks.subList(0, 1000)).containsOnly(true);
        assertThat(seeks.getLast()).isFalse();
        // t5-seek-edits: 100 rounds of seek back, edit, move on and edit, on 10,000 paragraphs
        String paragraphs = "<p>x</p>".repeat(10_000);
        assertThat(bounded("t5 seek edits", paragraphs.length(), () -> seekEdits(paragraphs)))
                .isEqualTo(seekEditsAnswer());
    }

    // the balanced-tag methods: each edit is applied when the walk moves past it, so these stay linear; smaller
    // copies are programmatic parity cases (t7-hostile-*), as WordPress rebuilds its document for each edit
    @Test
    void balancedWalksAreLinear() {
        String nested = "<div>".repeat(100_000) + "</div>".repeat(100_000);
        assertThat(bounded("balanced closer of 100k nested divs", nested.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(nested);
                    p.nextTag();
                    p.nextBalancedTagCloserTag();
                    p.setBookmark("closer");
                    return p.bookmarkSpan("closer").orElseThrow();
                }))
                .isEqualTo(new HtmlSpan(nested.length() - 6, 6));
        String templates = "<template>t</template>".repeat(100_000);
        assertThat(bounded("appended after 100k templates", 2L * templates.length(), () -> appendAfterEach(templates)))
                .isEqualTo("<template>t</template><i>a</i>".repeat(100_000));
        String paragraphs = "<p>.</p>".repeat(100_000);
        assertThat(bounded("content set in 100k paragraphs", 2L * paragraphs.length(), () -> setEach(paragraphs)))
                .isEqualTo("<p>X</p>".repeat(100_000));
        String content = "x".repeat(1 << 20);
        assertThat(bounded("1 MiB template content", 2L * content.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor("<template>" + content + "</template>");
                    p.nextTag();
                    return p.contentBetweenBalancedTemplateTags().orElseThrow();
                }))
                .isEqualTo(content);
        String svgs = "<svg>".repeat(200_000);
        assertThat(bounded("1 MB of svg openers skipped", svgs.length(), () -> {
                    HtmlTagProcessor p = new HtmlTagProcessor(svgs);
                    p.nextTag();
                    int[] inside = {0};
                    boolean reached = p.skipToTagCloser(() -> inside[0]++);
                    return List.of(reached, inside[0], p.tokenType() == null);
                }))
                .containsExactly(false, 0, true);
    }

    /** Appends {@code <i>a</i>} after every TEMPLATE closer as the walk passes it; the updated HTML. */
    static String appendAfterEach(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        while (p.nextTag(TagQuery.tag("template").visitingClosers())) {
            p.appendContentAfterTemplateTagCloser("<i>a</i>");
        }
        return p.getUpdatedHtml();
    }

    /** Sets the content of every P to {@code X} as the walk passes it; the updated HTML. */
    static String setEach(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        while (p.nextTag("p")) {
            p.setContentBetweenBalancedTags("X");
        }
        return p.getUpdatedHtml();
    }

    /** t5-seek-edits' ops on the processor: bookmark the first P, then 100 rounds; the updated HTML. */
    static String seekEdits(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        p.nextTag();
        p.setBookmark("f");
        for (int i = 0; i < 100; i++) {
            p.seek("f");
            p.addClass("r" + i);
            p.nextTag();
            p.setAttribute("data-i", i);
        }
        return p.getUpdatedHtml();
    }

    /** WordPress's answer to t5-seek-edits. */
    static String seekEditsAnswer() {
        StringBuilder classes = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            classes.append(i == 0 ? "" : " ").append('r').append(i);
        }
        return "<p class=\"" + classes + "\">x</p><p data-i=\"99\">x</p>" + "<p>x</p>".repeat(9_998);
    }

    /** G335's tag after removing {@code a5}: each occurrence's span goes, the space before it stays. */
    static String manyAttributesWithout5() {
        StringBuilder html = new StringBuilder("<a");
        for (int i = 0; i < 10_000; i++) {
            html.append(' ');
            if (i % 100 != 5) {
                html.append('a').append(i % 100).append("=\"").append(i).append('"');
            }
        }
        return html.append('>').toString();
    }

    /** {@code <a>} with the new attributes {@code n0="1"} to {@code n9999="1"}, sorted by their texts. */
    static String manyNewAttributes() {
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            texts.add(" n" + i + "=\"1\"");
        }
        texts.sort(Flush::compareCodePoints);
        return "<a" + String.join("", texts) + ">";
    }

    /** {@code <a class="c0 c1 ... c<n-1>">}. */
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
