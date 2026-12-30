package org.quarkword.blocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class HeaderListTest {

    @Test
    void aListGivenInCodeIsKeyedFromZeroAndPrintsAsAList() {
        HeaderList list = HeaderList.of(List.of("a", "b"));
        assertThat(list.keys()).containsExactly(0, 1);
        assertThat(list.isList()).isTrue();
        assertThat(list.toJson().toString()).isEqualTo("[\"a\",\"b\"]");
        assertThat(HeaderList.of(List.of()).toJson().toString()).isEqualTo("[]");
    }

    @Test
    void aListWithGapsPrintsAsAnObjectKeyedInOrder() {
        // a pattern file's "Categories: buttons, 0, query, columns" as WordPress's REST answer lists it
        HeaderList gaps = new HeaderList(List.of("buttons", "query", "columns"), List.of(0, 2, 3));
        assertThat(gaps.isList()).isFalse();
        assertThat(gaps.toJson().toString()).isEqualTo("{\"0\":\"buttons\",\"2\":\"query\",\"3\":\"columns\"}");
        HeaderList renamed = gaps.map(value -> value.equals("buttons") ? "call-to-action" : value);
        assertThat(renamed.toJson().toString())
                .isEqualTo("{\"0\":\"call-to-action\",\"2\":\"query\",\"3\":\"columns\"}");
        // a list whose first key is not 0 is not a list either: "Keywords: 0, x" is {"1":"x"}
        assertThat(new HeaderList(List.of("x"), List.of(1)).toJson().toString()).isEqualTo("{\"1\":\"x\"}");
    }

    @Test
    void keysAscendAndMatchTheValues() {
        assertThatThrownBy(() -> new HeaderList(List.of("a"), List.of(0, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HeaderList(List.of("a", "b"), List.of(2, 2)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HeaderList(List.of("a"), List.of(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
