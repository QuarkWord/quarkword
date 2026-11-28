package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TagQueryTest {

    // G87, G88: a match offset that is not a positive integer means 1
    @Test
    void matchOffsetBelowOneIsOne() {
        assertThat(TagQuery.any().withMatchOffset(0).matchOffset()).isEqualTo(1);
        assertThat(TagQuery.any().withMatchOffset(-5).matchOffset()).isEqualTo(1);
        assertThat(TagQuery.any().withMatchOffset(3).matchOffset()).isEqualTo(3);
        assertThat(new TagQuery("p", null, Integer.MIN_VALUE, false).matchOffset())
                .isEqualTo(1);
    }

    @Test
    void anyHasNoRestriction() {
        TagQuery any = TagQuery.any();
        assertThat(any.tagName()).isNull();
        assertThat(any.className()).isNull();
        assertThat(any.matchOffset()).isEqualTo(1);
        assertThat(any.visitClosers()).isFalse();
    }

    @Test
    void factoriesAndWithers() {
        assertThat(TagQuery.tag("p")).isEqualTo(new TagQuery("p", null, 1, false));
        assertThat(TagQuery.ofClass("a")).isEqualTo(new TagQuery(null, "a", 1, false));
        TagQuery q = TagQuery.tag("p").withClassName("a").withMatchOffset(2).visitingClosers();
        assertThat(q).isEqualTo(new TagQuery("p", "a", 2, true));
        assertThat(q.withTagName(null)).isEqualTo(new TagQuery(null, "a", 2, true));
        assertThat(q.withClassName(null)).isEqualTo(new TagQuery("p", null, 2, true));
    }
}
