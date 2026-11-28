package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ClassesTest {

    private static HtmlTagProcessor first(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        assertThat(p.nextTag()).isTrue();
        return p;
    }

    // G216, G244: nothing changed, so the bytes stay as written
    @Test
    void g216NoChangeKeepsBytes() {
        HtmlTagProcessor p = first("<p class='a  b'>");
        assertThat(p.addClass("b")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<p class='a  b'>");
        HtmlTagProcessor q = first("<p class=\"a a b\">");
        q.removeClass("z");
        assertThat(q.getUpdatedHtml()).isEqualTo("<p class=\"a a b\">");
    }

    // G217: trimmed and de-duplicated, inner separators kept
    @Test
    void g217Normalises() {
        HtmlTagProcessor p = first("<p class='  a\t\tb a  '>");
        p.addClass("c");
        assertThat(p.getUpdatedHtml()).isEqualTo("<p class=\"a\t\tb c\">");
    }

    // G220, G381: a class left empty removes every class attribute
    @Test
    void g220EmptyRemovesAll() {
        HtmlTagProcessor p = first("<p class=\"a\" id=1 class=\"b\">");
        p.removeClass("a");
        assertThat(p.getUpdatedHtml()).isEqualTo("<p  id=1 >");
    }

    // G229, G230
    @Test
    void g229EmptyName() {
        HtmlTagProcessor p = first("<p class=\"a\">");
        p.addClass("");
        assertThat(p.getUpdatedHtml()).isEqualTo("<p class=\"a \">");
        HtmlTagProcessor q = first("<p>");
        q.addClass("");
        assertThat(q.getUpdatedHtml()).isEqualTo("<p>");
    }

    // G236, G237
    @Test
    void g236SetClassClearsMap() {
        HtmlTagProcessor p = first("<p class=\"a\">");
        p.addClass("b");
        p.setAttribute("class", "z");
        assertThat(p.getUpdatedHtml()).isEqualTo("<p class=\"z\">");
        HtmlTagProcessor q = first("<p class=\"a\">");
        q.setAttribute("class", "z  y");
        q.addClass("b");
        assertThat(q.getUpdatedHtml()).isEqualTo("<p class=\"z  y b\">");
    }

    // G382, G383: the class list is a snapshot, so removing while iterating is safe
    @Test
    void g382RemoveWhileIterating() {
        HtmlTagProcessor p = first("<div class=\"wp-container-1 is-layout-flex a wp-container-core-x\">");
        List<String> classes = p.classList();
        for (String c : classes) {
            if (c.startsWith("wp-container-")) {
                p.removeClass(c);
            }
        }
        assertThat(classes).hasSize(4);
        assertThat(p.getUpdatedHtml()).isEqualTo("<div class=\"is-layout-flex a\">");
    }

    // Review Focus 5: WordPress's answers for mixed class edits and reads on one tag
    @Test
    void mixedSequences() {
        for (int i = 1; i <= 10; i++) {
            String id = "rf5-cls-" + i;
            RecordedCase c = RecordedCases.load().stream()
                    .filter(r -> r.id().equals(id))
                    .findFirst()
                    .orElseThrow();
            assertThat(Functions.ours(c.fn(), c.in(), c.args())).as(id).isEqualTo(c.out());
        }
        HtmlTagProcessor p = first("<p class=\"a\" CLASS=\"b\"><i>");
        p.addClass("q\"<&");
        assertThat(p.getAttribute("class")).isEqualTo("a q\"<&");
        assertThat(p.hasClass("q\"<&")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<p class=\"a q&quot;&lt;&amp;\" CLASS=\"b\"><i>");
    }

    // t4-int-class-1 to -11: a class name PHP stores as an integer array key never equals a name in the value, so
    // WordPress appends it on add_class even when present and removes nothing on remove_class
    @Test
    void integerKeyNamesFollowPhp() {
        HtmlTagProcessor p = first("<p class=\"1 a\">");
        assertThat(p.addClass("1")).isTrue();
        assertThat(p.getAttribute("class")).isEqualTo("1 a 1");
        assertThat(p.classList()).containsExactly("1", "a");
        assertThat(p.getUpdatedHtml()).isEqualTo("<p class=\"1 a 1\">");
        HtmlTagProcessor q = first("<p class=\"1 a\">");
        assertThat(q.removeClass("1")).isTrue();
        assertThat(q.getUpdatedHtml()).isEqualTo("<p class=\"1 a\">");
        q.removeClass("a");
        assertThat(q.getUpdatedHtml()).isEqualTo("<p class=\"1\">");
        HtmlTagProcessor r = first("<p class=\"12 007 -0 +1 z\">");
        r.removeClass("007");
        r.removeClass("12");
        r.removeClass("-0");
        r.removeClass("+1");
        assertThat(r.getUpdatedHtml()).isEqualTo("<p class=\"12 z\">");
        HtmlTagProcessor s = first("<p class=\"0 z\">");
        s.removeClass("0");
        s.addClass("0");
        assertThat(s.getUpdatedHtml()).isEqualTo("<p class=\"0 z 0\">");
        HtmlTagProcessor t = first("<p class=\"2 3\">");
        t.addClass("2");
        t.removeClass("3");
        t.addClass("x");
        t.removeClass("2");
        t.addClass("3");
        assertThat(t.getUpdatedHtml()).isEqualTo("<p class=\"2 3 3 x\">");
        HtmlTagProcessor u = first("<p>");
        u.addClass("-5");
        assertThat(u.hasClass("-5")).isTrue();
        assertThat(u.getUpdatedHtml()).isEqualTo("<p class=\"-5\">");
        HtmlTagProcessor v = first("<p class=\"9223372036854775807 9223372036854775808\">");
        v.removeClass("9223372036854775807");
        v.removeClass("9223372036854775808");
        assertThat(v.getUpdatedHtml()).isEqualTo("<p class=\"9223372036854775807\">");
    }
}
