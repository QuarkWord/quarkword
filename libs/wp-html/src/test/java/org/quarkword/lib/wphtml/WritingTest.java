package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WritingTest {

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

    // G178, HT26: new attributes sort by their whole text, whatever the call order
    @Test
    void g178SortedInsertions() {
        HtmlTagProcessor p = first("<img src=\"x\">");
        p.setAttribute("width", "10");
        p.setAttribute("alt", "a");
        p.setAttribute("Zed", "1");
        p.setAttribute("data-x-y", "1");
        p.setAttribute("data-x", "1");
        assertThat(p.getUpdatedHtml())
                .isEqualTo("<img Zed=\"1\" alt=\"a\" data-x-y=\"1\" data-x=\"1\" width=\"10\" src=\"x\">");
    }

    // G185
    @Test
    void g185OnlyFirstDuplicateReplaced() {
        HtmlTagProcessor p = first("<a id=\"1\" id=\"2\" ID=3>");
        assertThat(p.setAttribute("id", "9")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<a id=\"9\" id=\"2\" ID=3>");
    }

    // G207
    @Test
    void g207RemoveEveryDuplicate() {
        HtmlTagProcessor p = first("<a id=\"1\" b id=\"2\" ID=3>");
        assertThat(p.removeAttribute("id")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<a  b  >");
    }

    // t4-remove-twice: removing again queues the duplicates again, and WordPress's flush then copies the overlap
    // from the end of the document (its answers, found by the fuzz)
    @Test
    void removingTwiceCopiesWordPress() {
        HtmlTagProcessor p = first("<a id=\"1\" b id=\"2\" ID=3>");
        p.removeAttribute("id");
        p.removeAttribute("ID");
        assertThat(p.getUpdatedHtml()).isEqualTo("<a  b  >");
        HtmlTagProcessor q = first("<a id=1 ID>tail");
        q.removeAttribute("id");
        q.removeAttribute("id");
        assertThat(q.getUpdatedHtml()).isEqualTo("<a  >ta>tail");
    }

    // G249, HT29: a flush keeps the processor on the same tag, with fresh offsets
    @Test
    void g249CursorStaysAfterFlush() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a><b><c>");
        p.nextTag();
        p.nextTag();
        p.setAttribute("x", "1");
        assertThat(p.getUpdatedHtml()).isEqualTo("<a><b x=\"1\"><c>");
        assertThat(p.getTag()).isEqualTo("B");
        assertThat(p.getAttribute("x")).isEqualTo("1");
        p.setAttribute("y", "2");
        assertThat(p.nextTag()).isTrue();
        assertThat(p.getTag()).isEqualTo("C");
        assertThat(p.getUpdatedHtml()).isEqualTo("<a><b y=\"2\" x=\"1\"><c>");
    }

    // G290: a refused URL changes nothing
    @Test
    void g290RefusedKeepsOld() {
        HtmlTagProcessor p = first("<a href=\"x\">");
        assertThat(p.setAttribute("href", "javascript:alert(1)")).isFalse();
        assertThat(p.getAttribute("href")).isEqualTo("x");
        assertThat(p.getUpdatedHtml()).isEqualTo("<a href=\"x\">");
    }

    // G303
    @Test
    void g303TrueSkipsEscUrl() {
        HtmlTagProcessor p = first("<p>");
        assertThat(p.setAttribute("href", true)).isTrue();
        assertThat(p.hasAttribute("href")).isTrue();
        assertThat(p.getAttribute("href")).isNull();
        assertThat(p.getUpdatedHtml()).isEqualTo("<p href>");
    }

    // G387: an earlier tag's queued change is not seen on the next tag
    @Test
    void g387EarlierTagNotVisible() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a><b>");
        p.nextTag();
        p.setAttribute("x", "1");
        p.nextTag();
        assertThat(p.getTag()).isEqualTo("B");
        assertThat(p.getAttribute("x")).isNull();
        assertThat(p.hasAttribute("x")).isFalse();
        assertThat(p.getUpdatedHtml()).isEqualTo("<a x=\"1\"><b>");
    }

    // G192: null is refused
    @Test
    void g192NullRefused() {
        HtmlTagProcessor p = first("<img>");
        assertThat(p.setAttribute("alt", (String) null)).isFalse();
        assertThat(p.getUpdatedHtml()).isEqualTo("<img>");
    }

    // Review Focus 1: U+FFFD sorts before a supplementary character, as in UTF-8 bytes, in either call order
    @Test
    void nonBmpOrderAndOffsets() {
        HtmlTagProcessor one = first("<a>");
        one.setAttribute("a😀", "1");
        one.setAttribute("a�", "2");
        HtmlTagProcessor two = first("<a>");
        two.setAttribute("a�", "2");
        two.setAttribute("a😀", "1");
        assertThat(one.getUpdatedHtml()).isEqualTo(two.getUpdatedHtml()).isEqualTo("<a a�=\"2\" a😀=\"1\">");
        for (String id : List.of("rf1-sort-1", "rf1-sort-2", "rf1-sort-3", "rf1-sort-4")) {
            RecordedCase c = recorded(id);
            assertThat(Functions.ours(c.fn(), c.in(), c.args())).as(id).isEqualTo(c.out());
        }
        assertThat(recorded("rf1-sort-1").out())
                .isEqualTo(recorded("rf1-sort-2").out());
    }

    // Review Focus 4: copying hostile values never writes a live javascript: URL
    @Test
    void roundTripHostileValues() {
        for (int i = 1; i <= 12; i++) {
            RecordedCase c = recorded("rf4-rt-" + i);
            JsonNode out = Functions.ours(c.fn(), c.in(), c.args());
            assertThat(out).as(c.id()).isEqualTo(c.out());
            HtmlTagProcessor copy = first(out.get(out.size() - 1).asText());
            for (String uri : List.of("src", "href")) {
                String value = copy.getAttribute(uri);
                assertThat(value == null ? "" : Ascii.lower(value))
                        .as("%s %s", c.id(), uri)
                        .doesNotContain("javascript:");
            }
        }
    }

    // G196 with the bytes \xFF, under D1: a lone surrogate in a name is accepted
    @Test
    void loneSurrogateNameAccepted() {
        HtmlTagProcessor p = first("<a>");
        assertThat(p.setAttribute("a\uDC00", "1")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<a a\uDC00=\"1\">");
    }

    // G278's \xFF\xC3 tail and G279, under D1: a lone surrogate in a value is written raw
    @Test
    void loneSurrogateValueRaw() {
        HtmlTagProcessor p = first("<p>");
        assertThat(p.setAttribute("title", "é😀\uD800")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<p title=\"é😀\uD800\">");
    }

    // a flush reads the document again with a new scanner: after an edit shifts a script whose closer quirks the
    // scanner remembers by offset, the tokens are those of a fresh processor over the new document
    @Test
    void flushRereadsScriptsFromTheNewDocument() {
        String html = "<p><script>a</script x=\"b</script>\" c</script a<script>d</script b";
        for (int n = 0; n <= 40; n++) {
            HtmlTagProcessor p = new HtmlTagProcessor(html);
            assertThat(p.nextTag()).isTrue();
            assertThat(p.nextToken()).isTrue();
            p.setAttribute("v", "x".repeat(n));
            String updated = p.getUpdatedHtml();
            assertThat(p.getTag()).isEqualTo("SCRIPT");
            HtmlTagProcessor fresh = new HtmlTagProcessor(updated);
            fresh.nextTag();
            fresh.nextToken();
            assertThat(p.modifiableText()).as("n=%d", n).isEqualTo(fresh.modifiableText());
            assertThat(tokens(p)).as("n=%d", n).isEqualTo(tokens(fresh));
        }
    }

    /** The rest of the tokens: names with their text, then the paused flag. */
    private static List<String> tokens(HtmlTagProcessor p) {
        List<String> out = new ArrayList<>();
        while (p.nextToken()) {
            out.add(p.tokenName() + "{" + p.modifiableText() + "}");
        }
        out.add("paused=" + p.pausedAtIncompleteToken());
        return out;
    }
}
