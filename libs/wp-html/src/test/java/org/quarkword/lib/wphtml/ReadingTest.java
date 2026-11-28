package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class ReadingTest {

    private static HtmlTagProcessor first(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        assertThat(p.nextTag()).isTrue();
        return p;
    }

    // G115, DC2: a boolean attribute is present without a value
    @Test
    void g115Boolean() {
        HtmlTagProcessor p = first("<input disabled>");
        assertThat(p.hasAttribute("disabled")).isTrue();
        assertThat(p.getAttribute("disabled")).isNull();
    }

    // G120
    @Test
    void g120Missing() {
        HtmlTagProcessor p = first("<a>");
        assertThat(p.hasAttribute("href")).isFalse();
        assertThat(p.getAttribute("href")).isNull();
    }

    // G122, G121
    @Test
    void g122FirstDuplicateWins() {
        HtmlTagProcessor p = first("<a id=\"1\" ID=\"2\" id=\"3\">");
        assertThat(p.getAttribute("id")).isEqualTo("1");
        assertThat(p.getAttribute("iD")).isEqualTo("1");
        assertThat(p.getAttributeNamesWithPrefix("")).containsExactly("id");
    }

    // G139, HT19
    @Test
    void g139Normalisation() {
        HtmlTagProcessor p = first("<a t=\"a\r\nb\rc\u0000d\">");
        assertThat(p.getAttribute("t")).isEqualTo("a\nb\nc�d");
    }

    // G140: an encoded CR is decoded after the newline normalisation
    @Test
    void g140EncodedCr() {
        assertThat(first("<a t=\"&#13;&#10;\">").getAttribute("t")).isEqualTo("\r\n");
    }

    // G145, G146, G147: NUL in a name is recorded as U+FFFD, and a requested name keeps its NUL
    @Test
    void g147NulName() {
        HtmlTagProcessor p = first("<a b\u0000c=1>");
        assertThat(p.getAttribute("b\u0000c")).isNull();
        assertThat(p.hasAttribute("b\u0000c")).isFalse();
        assertThat(p.getAttribute("b�c")).isEqualTo("1");
        assertThat(p.getAttributeNamesWithPrefix("")).containsExactly("b�c");
    }

    // G148, HT21: only ASCII letters fold
    @Test
    void g148AsciiFoldOnly() {
        HtmlTagProcessor p = first("<a dÉ=1>");
        assertThat(p.getAttributeNamesWithPrefix("")).containsExactly("dÉ");
        assertThat(p.getAttribute("DÉ")).isEqualTo("1");
        assertThat(p.getAttribute("dé")).isNull();
    }

    // G164: WordPress returns null off a tag
    @Test
    void g164HasClassOffTag() {
        HtmlTagProcessor p = new HtmlTagProcessor("x");
        assertThat(p.hasClass("a")).isFalse();
        assertThat(p.nextToken()).isTrue();
        assertThat(p.hasClass("a")).isFalse();
        assertThat(p.classList()).isEmpty();
        assertThat(p.getAttribute("a")).isNull();
        assertThat(p.hasAttribute("a")).isFalse();
    }

    // G170: WordPress returns null on a closer
    @Test
    void g170NamesOnCloser() {
        HtmlTagProcessor p = new HtmlTagProcessor("</div a=1>");
        assertThat(p.nextTag(TagQuery.any().visitingClosers())).isTrue();
        assertThat(p.getAttributeNamesWithPrefix("")).isEmpty();
        assertThat(p.getAttribute("a")).isNull();
        assertThat(p.hasAttribute("a")).isFalse();
        assertThat(p.hasClass("a")).isFalse();
        assertThat(p.classList()).isEmpty();
    }

    // G327: invalid UTF-8 cannot be in a String (D1); a lone surrogate pair in reverse order passes through
    @Test
    void loneSurrogateValue() {
        assertThat(first("<a t=\"\uDC00\uD800\">").getAttribute("t")).isEqualTo("\uDC00\uD800");
    }

    // G157, HT22: the five whitespace characters separate, NBSP does not; first occurrence order
    @Test
    void classListSplitsAndDeduplicates() {
        HtmlTagProcessor p = first("<p class=\"  b a\tb\fc\na\r d \">");
        assertThat(p.classList()).containsExactly("b", "a", "c", " d");
        assertThat(p.hasClass("c")).isTrue();
        assertThat(p.hasClass("d")).isFalse();
        assertThat(p.hasClass("")).isFalse();
        assertThat(p.hasClass("B")).isFalse();
    }

    @Test
    void readResultsAreUnmodifiable() {
        HtmlTagProcessor p = first("<p class=\"a b\" data-x=1>");
        List<String> classes = p.classList();
        List<String> names = p.getAttributeNamesWithPrefix("DATA-");
        assertThat(names).containsExactly("data-x");
        assertThatThrownBy(() -> classes.add("c")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> names.add("c")).isInstanceOf(UnsupportedOperationException.class);
    }

    // HT16: a class query goes through hasClass
    @Test
    void classQuery() {
        HtmlTagProcessor p = new HtmlTagProcessor("<p class=\"a&amp;b\"><div class=\"x c\"><p class=\"c\">");
        assertThat(p.nextTag(TagQuery.tag("p").withClassName("c"))).isTrue();
        assertThat(p.getAttribute("class")).isEqualTo("c");
        p = new HtmlTagProcessor("<p class=\"a&amp;b\">");
        assertThat(p.nextTag(TagQuery.any().withClassName("a&b"))).isTrue();
    }

    @Test
    void nullArguments() {
        HtmlTagProcessor p = first("<a>");
        assertThatThrownBy(() -> p.getAttribute(null)).hasMessage("name");
        assertThatThrownBy(() -> p.hasAttribute(null)).hasMessage("name");
        assertThatThrownBy(() -> p.hasClass(null)).hasMessage("className");
        assertThatThrownBy(() -> p.getAttributeNamesWithPrefix(null)).hasMessage("prefix");
    }
}
