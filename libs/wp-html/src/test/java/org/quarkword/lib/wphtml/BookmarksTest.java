package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BookmarksTest {

    private static HtmlTagProcessor first(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        assertThat(p.nextTag()).isTrue();
        return p;
    }

    private static RecordedCase recorded(String id) {
        return RecordedCases.load().stream()
                .filter(c -> c.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    // G260, hazard 17: PHP stops with a TypeError; Java throws (D2)
    @Test
    void g260BeforeFirstToken() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a>");
        assertThatThrownBy(() -> p.setBookmark("x"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("no current token");
        assertThatThrownBy(() -> p.setBookmark(null)).isInstanceOf(NullPointerException.class);
        assertThat(p.hasBookmark("x")).isFalse();
    }

    // G261: at the end and when paused there is no token to bookmark
    @Test
    void g261AtTheEndOrPaused() {
        HtmlTagProcessor ended = first("<a>");
        assertThat(ended.nextTag()).isFalse();
        assertThat(ended.setBookmark("x")).isFalse();
        HtmlTagProcessor paused = first("<a><b");
        assertThat(paused.nextTag()).isFalse();
        assertThat(paused.pausedAtIncompleteToken()).isTrue();
        assertThat(paused.setBookmark("x")).isFalse();
    }

    // G262: ten distinct names; re-setting one always works; a released name frees its place
    @Test
    void g262TenNames() {
        HtmlTagProcessor p = first("<a>");
        List<Boolean> results = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            results.add(p.setBookmark("b" + i));
        }
        results.add(p.setBookmark("b0"));
        assertThat(results).containsExactly(true, true, true, true, true, true, true, true, true, true, false, true);
        assertThat(HtmlTagProcessor.MAX_BOOKMARKS).isEqualTo(10);
        assertThat(p.releaseBookmark("b3")).isTrue();
        assertThat(p.setBookmark("b10")).isTrue();
        assertThat(p.setBookmark("b11")).isFalse();
    }

    // G263, HT32: from '<' through '>'
    @Test
    void g263Span() {
        HtmlTagProcessor p = first("xx<a href=\"y\">t</a>");
        assertThat(p.setBookmark("h")).isTrue();
        assertThat(p.bookmarkSpan("h")).contains(new HtmlSpan(2, 12));
        assertThat(p.bookmarkSpan("nope")).isEmpty();
    }

    // G264: a special element is one token
    @Test
    void g264SpecialElementSpan() {
        HtmlTagProcessor p = first("<script>x</script>");
        p.setBookmark("h");
        assertThat(p.bookmarkSpan("h")).contains(new HtmlSpan(0, 18));
    }

    // G265: an edit before the bookmark moves it, but only once applied
    @Test
    void g265ShiftAfterFlush() {
        HtmlTagProcessor p = first("<a><b>");
        p.setAttribute("x", "1");
        p.nextTag();
        p.setBookmark("h");
        assertThat(p.bookmarkSpan("h")).contains(new HtmlSpan(3, 3));
        assertThat(p.getUpdatedHtml()).isEqualTo("<a x=\"1\"><b>");
        assertThat(p.bookmarkSpan("h")).contains(new HtmlSpan(9, 3));
    }

    // G266
    @Test
    void g266GrowOnEditedTag() {
        HtmlTagProcessor p = first("<a><b>");
        p.setBookmark("h");
        p.setAttribute("x", "1");
        assertThat(p.bookmarkSpan("h")).contains(new HtmlSpan(0, 3));
        p.getUpdatedHtml();
        assertThat(p.bookmarkSpan("h")).contains(new HtmlSpan(0, 9));
    }

    // G267: seeking to the current token changes nothing and is not counted
    @Test
    void g267SeekToCurrent() {
        HtmlTagProcessor p = first("<a class=x><b>");
        p.setBookmark("x");
        p.addClass("y");
        for (int i = 0; i <= HtmlTagProcessor.MAX_SEEK_OPS; i++) {
            assertThat(p.seek("x")).isTrue();
        }
        // not flushed by the seeks
        assertThat(p.bookmarkSpan("x")).contains(new HtmlSpan(0, 11));
        assertThat(p.getUpdatedHtml()).isEqualTo("<a class=\"x y\"><b>");
        assertThat(p.bookmarkSpan("x")).contains(new HtmlSpan(0, 15));
    }

    // G256, G257, G259, G268
    @Test
    void seekFlushesAndRereads() {
        HtmlTagProcessor p = new HtmlTagProcessor("<figure><img><figcaption>c</figcaption></figure>");
        p.nextTag("figure");
        p.setBookmark("f");
        p.nextTag("img");
        p.setAttribute("alt", "x");
        assertThat(p.seek("f")).isTrue();
        assertThat(p.getTag()).isEqualTo("FIGURE");
        p.addClass("y");
        assertThat(p.nextTag()).isTrue();
        assertThat(p.getTag()).isEqualTo("IMG");
        assertThat(p.getAttribute("alt")).isEqualTo("x");
        assertThat(p.getUpdatedHtml())
                .isEqualTo("<figure class=\"y\"><img alt=\"x\"><figcaption>c</figcaption></figure>");
        assertThat(p.seek("nope")).isFalse();
        assertThat(p.releaseBookmark("f")).isTrue();
        assertThat(p.hasBookmark("f")).isFalse();
        assertThat(p.releaseBookmark("f")).isFalse();
        assertThat(p.seek("f")).isFalse();
    }

    // HT32: seeking back from the end, or from an incomplete token, reads the bookmarked token again
    @Test
    void seekFromTheEndOrPaused() {
        HtmlTagProcessor p = first("<a><b");
        p.setBookmark("a");
        assertThat(p.nextTag()).isFalse();
        assertThat(p.seek("a")).isTrue();
        assertThat(p.pausedAtIncompleteToken()).isFalse();
        assertThat(p.getTag()).isEqualTo("A");
        assertThat(p.nextTag()).isFalse();
        assertThat(p.pausedAtIncompleteToken()).isTrue();
    }

    // HT32: the 1,001st counted seek fails, and every later one but a seek to the current token
    @Test
    void seeksAreCounted() {
        HtmlTagProcessor p = first("<a><b>");
        p.setBookmark("a");
        p.nextTag();
        p.setBookmark("b");
        assertThat(p.seek("zz")).isFalse();
        for (int i = 0; i < HtmlTagProcessor.MAX_SEEK_OPS; i++) {
            assertThat(p.seek(i % 2 == 0 ? "a" : "b")).as("seek %d", i).isTrue();
        }
        assertThat(p.seek("b")).isTrue();
        assertThat(p.seek("a")).isFalse();
        assertThat(p.getTag()).isEqualTo("B");
    }

    // a flush while on the text after PRE: WordPress's newline rule then no longer matches it
    @Test
    void preNewlineAfterFlushAndSeek() {
        HtmlTagProcessor p = first("<pre>\nx<b>");
        p.setAttribute("a", "1");
        p.nextToken();
        assertThat(p.modifiableText()).isEqualTo("x");
        p.getUpdatedHtml();
        assertThat(p.modifiableText()).isEqualTo("\nx");
        HtmlTagProcessor q = first("<p>\nx</p><pre>\ny");
        q.nextToken();
        q.setBookmark("t");
        q.nextToken();
        q.nextToken();
        q.nextToken();
        assertThat(q.modifiableText()).isEqualTo("y");
        q.setBookmark("u");
        q.seek("t");
        assertThat(q.modifiableText()).isEqualTo("\nx");
        q.seek("u");
        assertThat(q.modifiableText()).isEqualTo("y");
    }

    // HT32: WordPress's shifting rule, replacement by replacement; the parity cases t5-bm-diff-end and
    // t5-bm-inside-diff hold the closest reachable shapes (no token ever lies inside an attribute's span)
    @Test
    void flushShiftsSpansAsWordPressDoes() {
        Replacement before = new Replacement(1, 2, "", Replacement.Kind.VALUE, "");
        Replacement inside = new Replacement(12, 0, " y=\"1\"", Replacement.Kind.VALUE, "1");
        Replacement after = new Replacement(30, 1, "", Replacement.Kind.VALUE, "");
        Flush flush = new Flush(List.of(before, inside, after));
        // a replacement ending at the start moves the whole span; one ending at the end changes the length
        assertThat(flush.shift(new HtmlSpan(3, 8))).isEqualTo(new HtmlSpan(1, 8));
        assertThat(flush.shift(new HtmlSpan(10, 10))).isEqualTo(new HtmlSpan(8, 16));
        // a replacement ending exactly at the span's end counts for its length
        assertThat(flush.shift(new HtmlSpan(10, 2))).isEqualTo(new HtmlSpan(8, 8));
        assertThat(flush.shift(new HtmlSpan(20, 5))).isEqualTo(new HtmlSpan(24, 5));
        // a span starting inside a replacement and ending before its end is released; no token span can lie inside an
        // attribute's span (the content replacements of the balanced-tag methods are BalancedTagsTest's)
        Flush covering = new Flush(List.of(new Replacement(4, 10, "", Replacement.Kind.VALUE, "")));
        assertThat(covering.shift(new HtmlSpan(5, 3))).isNull();
        assertThat(covering.shift(new HtmlSpan(3, 3))).isEqualTo(new HtmlSpan(3, 3));
        assertThat(covering.shift(new HtmlSpan(14, 3))).isEqualTo(new HtmlSpan(4, 3));
        // for the processor a released bookmark is gone, and a seek to it fails
        HtmlTagProcessor p = first("<a x=1>t");
        p.setBookmark("a");
        p.removeAttribute("x");
        p.getUpdatedHtml();
        assertThat(p.hasBookmark("a")).isTrue();
        assertThat(p.bookmarkSpan("a")).contains(new HtmlSpan(0, 4));
    }

    // G359: layout.php's stack of open elements, visiting closers
    @Test
    void g359LayoutStack() {
        assertThat(layoutStack("<div class=\"outer\"><img class=\"i\"><p class=\"s\">x</p><div class=\"inner\">"))
                .containsExactly("outer", "inner");
    }

    // G360: </br> is not a closer, and BR is void, so it is not pushed
    @Test
    void g360BrNotPushed() {
        assertThat(layoutStack("<div class=\"a\"></br>")).containsExactly("a");
    }

    /** layout.php's pattern: push each non-void opener's class, pop on each closer. */
    private static List<String> layoutStack(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        List<String> stack = new ArrayList<>();
        while (p.nextTag(TagQuery.any().visitingClosers())) {
            if (p.isTagCloser()) {
                stack.removeLast();
            } else if (!HtmlElements.isVoid(p.getTag())) {
                String className = p.getAttribute("class");
                assertThat(p.hasClass(className)).isTrue();
                stack.add(className);
            }
        }
        return stack;
    }

    // Review Focus 2: edits around bookmarks, with WordPress's recorded answers
    @Test
    void editsAroundBookmarks() {
        for (int i = 1; i <= 8; i++) {
            RecordedCase c = recorded("rf2-bm-" + i);
            assertThat(Functions.ours(c.fn(), c.in(), c.args())).as(c.id()).isEqualTo(c.out());
        }
        // rf2-bm-1 in the typed API: the FIGURE's span grows once the seek applies the edits
        HtmlTagProcessor p = first("<figure class=a><img><figcaption>c</figcaption></figure><p>");
        p.setBookmark("f");
        p.nextTag("img");
        p.setAttribute("alt", "x");
        p.nextTag("p");
        p.addClass("q");
        assertThat(p.seek("f")).isTrue();
        p.addClass("b");
        assertThat(p.getUpdatedHtml())
                .isEqualTo("<figure class=\"a b\"><img alt=\"x\"><figcaption>c</figcaption></figure><p class=\"q\">");
        assertThat(p.bookmarkSpan("f")).contains(new HtmlSpan(0, 20));
    }

    // Review Focus 1: spans count chars; the parity "span" op converts them to bytes
    @Test
    void nonBmpSpans() {
        for (int i = 1; i <= 3; i++) {
            RecordedCase c = recorded("rf1-span-" + i);
            assertThat(Functions.ours(c.fn(), c.in(), c.args())).as(c.id()).isEqualTo(c.out());
        }
        HtmlTagProcessor p = first("\ud83d\ude00<a>");
        p.setBookmark("a");
        assertThat(p.bookmarkSpan("a")).contains(new HtmlSpan(2, 3));
    }
}
