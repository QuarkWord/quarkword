package org.quarkword.testing.wporacle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ParitySkipListTest {

    static final String TEXT = String.join(
            "\n",
            "# comment",
            "",
            "audit-23-* unserialize #23 enums are data",
            "audit-D5-zero-* * D5 zero chunks",
            "none - #29 not observable through PHP");

    @Test
    void parsesEntriesAndMatchesGlobs() {
        ParitySkipList skips = ParitySkipList.parse(TEXT, "skip.txt");
        assertThat(skips.find("audit-23-unknown", "unserialize").map(ParitySkipList.Entry::auditItem))
                .contains("#23");
        assertThat(skips.find("audit-23-unknown", "reserialize")).isEmpty();
        assertThat(skips.find("audit-D5-zero-only", "tree").map(ParitySkipList.Entry::reason))
                .contains("zero chunks");
        assertThat(skips.find("audit-D50", "tree")).isEmpty();
        assertThat(skips.find("none", "-")).isEmpty();
    }

    @Test
    void reportsStaleAndUnusedEntries() {
        ParitySkipList skips = ParitySkipList.parse(TEXT, "skip.txt");
        skips.record(skips.find("audit-23-x", "unserialize").orElseThrow(), false);
        assertThat(skips.problems())
                .hasSize(2)
                .anySatisfy(p -> assertThat(p).contains("line 3").contains("stale"))
                .anySatisfy(p -> assertThat(p).contains("line 4").contains("matches no comparison"));

        skips.record(skips.find("audit-23-y", "unserialize").orElseThrow(), true);
        skips.record(skips.find("audit-D5-zero-only", "tree").orElseThrow(), true);
        assertThat(skips.problems()).isEmpty();
    }

    @Test
    void rejectsMalformedLines() {
        assertThatThrownBy(() -> ParitySkipList.parse("audit-1 unserialize #1", "s"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("s:1");
        assertThatThrownBy(() -> ParitySkipList.parse("audit-1 unserialize item-1 reason", "s"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("#12, D7");
    }

    @Test
    void acceptsTheOpenGapSliceTags() {
        ParitySkipList skips = ParitySkipList.parse(
                String.join(
                        "\n",
                        "page-a head M3h global styles until the theme.json slice",
                        "page-b body M3j scripts until the scripts slice",
                        "page-c head M3l feed links until the feeds slice"),
                "s");
        assertThat(skips.find("page-a", "head").map(ParitySkipList.Entry::auditItem))
                .contains("M3h");
        assertThat(skips.find("page-b", "body").map(ParitySkipList.Entry::auditItem))
                .contains("M3j");
        assertThat(skips.find("page-c", "head").map(ParitySkipList.Entry::auditItem))
                .contains("M3l");
        for (String item : new String[] {"M3x", "M3", "M3hh", "m3h", "M4h", "M3H"}) {
            assertThatThrownBy(() -> ParitySkipList.parse("page-a head " + item + " reason", "s"))
                    .as("audit item %s", item)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("s:1")
                    .hasMessageContaining("M3h, M3j or M3l");
        }
    }

    @Test
    void globsTreatOtherCharactersLiterally() {
        ParitySkipList skips = ParitySkipList.parse("a.b * #1 dots are literal", "s");
        assertThat(skips.find("a.b", "x")).isPresent();
        assertThat(skips.find("axb", "x")).isEmpty();
    }
}
