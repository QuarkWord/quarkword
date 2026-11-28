package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

class TokenizerTest {

    // G8
    @Test
    void g8LoneLessThan() {
        HtmlTagProcessor p = new HtmlTagProcessor("<");
        assertThat(p.nextToken()).isFalse();
        assertThat(p.pausedAtIncompleteToken()).isTrue();
        assertThat(p.tokenType()).isNull();
    }

    // G45, HT12
    @Test
    void g45ScriptIsOneToken() {
        HtmlTagProcessor p = new HtmlTagProcessor("<script>if (a<b) { x = \"</div>\"; }</script><p>");
        assertThat(p.nextToken()).isTrue();
        assertThat(p.tokenType()).isEqualTo(TokenType.TAG);
        assertThat(p.getTag()).isEqualTo("SCRIPT");
        assertThat(p.modifiableText()).isEqualTo("if (a<b) { x = \"</div>\"; }");
        assertThat(p.nextToken()).isTrue();
        assertThat(p.getTag()).isEqualTo("P");
        assertThat(p.nextToken()).isFalse();
        assertThat(p.pausedAtIncompleteToken()).isFalse();
    }

    // G51, HT14
    @Test
    void g51UnclosedScriptNotVisited() {
        HtmlTagProcessor p = new HtmlTagProcessor("<p>a</p><script>x");
        List<String> names = new ArrayList<>();
        while (p.nextToken()) {
            names.add((p.isTagCloser() ? "/" : "") + p.tokenName());
        }
        assertThat(names).containsExactly("P", "#text", "/P");
        assertThat(p.pausedAtIncompleteToken()).isTrue();
        assertThat(p.getTag()).isNull();
        assertThat(p.nextTag()).isFalse();
        assertThat(p.nextToken()).isFalse();
    }

    // G66
    @Test
    void g66SpecialCloserSwallowed() {
        HtmlTagProcessor p = new HtmlTagProcessor("<p><textarea>x</textarea></p>");
        List<String> names = new ArrayList<>();
        while (p.nextTag(TagQuery.any().visitingClosers())) {
            names.add((p.isTagCloser() ? "/" : "") + p.getTag());
        }
        assertThat(names).containsExactly("P", "TEXTAREA", "/P");
    }

    // G72, HT14
    @Test
    void g72IncompleteKeepsDocument() {
        String html = "<div class=\"a\"><img src=\"x\"";
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        assertThat(p.nextToken()).isTrue();
        assertThat(p.getTag()).isEqualTo("DIV");
        assertThat(p.nextToken()).isFalse();
        assertThat(p.pausedAtIncompleteToken()).isTrue();
        assertThat(p.document()).isSameAs(html);
        assertThat(p.getUpdatedHtml()).isEqualTo(html);
    }

    // G153
    @Test
    void g153TokenTypes() {
        HtmlTagProcessor p = new HtmlTagProcessor("<!DOCTYPE x><a>t<!--c--></a></ x></><![CDATA[x]]><?p?>");
        assertThat(p.tokenType()).isNull();
        assertThat(p.tokenName()).isNull();
        List<String> pairs = new ArrayList<>();
        while (p.nextToken()) {
            pairs.add(p.tokenType().wordPressName() + "/" + p.tokenName());
        }
        assertThat(pairs)
                .containsExactly(
                        "#doctype/html",
                        "#tag/A",
                        "#text/#text",
                        "#comment/#comment",
                        "#tag/A",
                        "#funky-comment/#funky-comment",
                        "#presumptuous-tag/#presumptuous-tag",
                        "#comment/#comment",
                        "#processing-instruction/#processing-instruction");
        assertThat(p.tokenType()).isNull();
        assertThat(p.tokenName()).isNull();
    }

    // G326 (D1): WordPress keeps the bytes of an encoded lone surrogate; a Java String holds the lone surrogate itself
    @Test
    void loneSurrogateInName() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a\uD800>");
        assertThat(p.nextTag()).isTrue();
        assertThat(p.getTag()).isEqualTo("A\uD800");
    }

    // HT5: first occurrences by comparable name, duplicates as spans, nothing for closers
    @Test
    void attributesAreRecordedOnOpeners() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a B=\"1\" c b=2 D\u0000='x'></a x=1>");
        assertThat(p.nextTag()).isTrue();
        assertThat(p.attributes().keySet()).containsExactly("b", "c", "d�");
        assertThat(p.attributes().get("b")).isEqualTo(new AttributeToken("B", "b", 6, 1, 3, 5, false));
        assertThat(p.attributes().get("c")).isEqualTo(new AttributeToken("c", "c", 10, 0, 9, 1, true));
        assertThat(p.attributes().get("d�")).isEqualTo(new AttributeToken("D\u0000", "d�", 19, 1, 15, 6, false));
        assertThat(p.duplicateAttributes()).containsExactly(new HtmlSpan(11, 3));
        assertThat(p.nextTag(TagQuery.any().visitingClosers())).isTrue();
        assertThat(p.isTagCloser()).isTrue();
        assertThat(p.attributes()).isEmpty();
        assertThat(p.duplicateAttributes()).isEmpty();
    }

    // Review Focus 3: special-element closers in odd forms; WordPress's outputs are recorded in the case file
    @TestFactory
    Stream<DynamicTest> specialElementClosers() {
        List<RecordedCase> cases = RecordedCases.load().stream()
                .filter(c -> c.id().startsWith("rf3-"))
                .toList();
        assertThat(cases.stream().filter(c -> c.id().startsWith("rf3-close-"))).hasSize(14);
        return cases.stream()
                .map(c -> DynamicTest.dynamicTest(
                        c.id(),
                        () -> assertThat(Functions.ours(c.fn(), c.in(), c.args()))
                                .as("%s %s", c.id(), c.in())
                                .isEqualTo(c.out())));
    }
}
