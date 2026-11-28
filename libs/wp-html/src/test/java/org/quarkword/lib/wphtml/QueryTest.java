package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class QueryTest {

    // G87
    @Test
    void g87MatchOffsetZero() {
        HtmlTagProcessor zero = new HtmlTagProcessor("<a><p><p>");
        HtmlTagProcessor one = new HtmlTagProcessor("<a><p><p>");
        TagQuery q = TagQuery.tag("p");
        for (int i = 0; i < 3; i++) {
            assertThat(zero.nextTag(q.withMatchOffset(0))).isEqualTo(one.nextTag(q.withMatchOffset(1)));
            assertThat(zero.getTag()).isEqualTo(one.getTag());
        }
        assertThat(zero.getTag()).isNull();
    }

    // G100
    @Test
    void g100EmptyTagName() {
        assertThat(new HtmlTagProcessor("<p>").nextTag("")).isFalse();
        assertThat(new HtmlTagProcessor("<p>").nextTag(TagQuery.tag(""))).isFalse();
    }

    // G103: the query is compared with get_tag's form, where NUL is U+FFFD
    @Test
    void g103NulName() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a\u0000b>");
        assertThat(p.nextTag("A�B")).isTrue();
        assertThat(p.getTag()).isEqualTo("A�B");
    }

    // G106, G107
    @Test
    void g106StaysFalse() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a>");
        assertThat(p.nextTag()).isTrue();
        assertThat(p.nextTag()).isFalse();
        assertThat(p.nextTag()).isFalse();
        assertThat(p.nextToken()).isFalse();
        assertThat(p.getTag()).isNull();
        assertThat(p.pausedAtIncompleteToken()).isFalse();
    }

    // G355
    @Test
    void g355ResumesAfterNextToken() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a>t<b>");
        assertThat(p.nextToken()).isTrue();
        assertThat(p.nextToken()).isTrue();
        assertThat(p.tokenType()).isEqualTo(TokenType.TEXT);
        assertThat(p.nextTag()).isTrue();
        assertThat(p.getTag()).isEqualTo("B");
    }

    @Test
    void nullArgumentsAreRefused() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a>");
        assertThatThrownBy(() -> p.nextTag((String) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("tagName");
        assertThatThrownBy(() -> p.nextTag((TagQuery) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("query");
    }
}
