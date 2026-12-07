package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.importwxr.runtime.TermEntries.Entry;
import org.quarkword.importwxr.runtime.TermEntries.Group;
import org.quarkword.lib.wxr.WxrCategory;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.lib.wxr.WxrSite;
import org.quarkword.lib.wxr.WxrTag;
import org.quarkword.lib.wxr.WxrTerm;

/** The order of an export's term definitions and the keys of their map rows. */
class TermEntriesTest {

    private static FirstPass first(List<WxrCategory> categories, List<WxrTag> tags, List<WxrTerm> terms) {
        WxrSite site = new WxrSite(null, null, null, null, null, "1.2", "http://old.example.test", null, null);
        return new FirstPass(site, List.of(), categories, tags, terms, 0, List.of());
    }

    @Test
    void categoriesThenTagsThenTheOtherTerms() {
        List<Entry> entries = TermEntries.of(first(
                List.of(
                        new WxrCategory(31L, "news", "parent-cat", "News", "About", List.of(new WxrMeta("k", "v"))),
                        new WxrCategory(30L, "parent-cat", "", "Parent Cat", null, List.of())),
                List.of(new WxrTag(40L, "t1", "T1", "d", List.of())),
                List.of(
                        new WxrTerm(50L, "genre", "rock-sub", "rock", "Rock Sub", null, List.of()),
                        new WxrTerm(53L, "nav_menu", "main", null, "Main", null, List.of()))));

        assertThat(entries)
                .containsExactly(
                        new Entry(
                                Group.CATEGORY,
                                "category",
                                "news",
                                "News",
                                "About",
                                "parent-cat",
                                List.of(new WxrMeta("k", "v")),
                                "category:31"),
                        new Entry(
                                Group.CATEGORY,
                                "category",
                                "parent-cat",
                                "Parent Cat",
                                "",
                                "",
                                List.of(),
                                "category:30"),
                        new Entry(Group.TAG, "post_tag", "t1", "T1", "d", "", List.of(), "post_tag:40"),
                        new Entry(Group.TERM, "genre", "rock-sub", "Rock Sub", "", "rock", List.of(), "genre:50"),
                        new Entry(Group.TERM, "nav_menu", "main", "Main", "", "", List.of(), "nav_menu:53"));
    }

    @Test
    void anAbsentFieldIsEmpty() {
        List<Entry> entries = TermEntries.of(first(
                List.of(new WxrCategory(null, null, null, null, null, List.of())),
                List.of(new WxrTag(null, null, null, null, List.of())),
                List.of(new WxrTerm(null, null, null, null, null, null, List.of()))));

        assertThat(entries)
                .containsExactly(
                        new Entry(Group.CATEGORY, "category", "", "", "", "", List.of(), "category:slug:"),
                        new Entry(Group.TAG, "post_tag", "", "", "", "", List.of(), "post_tag:slug:"),
                        new Entry(Group.TERM, "", "", "", "", "", List.of(), ":slug:"));
    }

    @Test
    void anEntryWithoutAnIdGoesByItsSlug() {
        assertThat(keys(first(
                        List.of(category(null, "no-id"), category(7L, "seven")),
                        List.of(new WxrTag(null, "plain", "Plain", null, List.of())),
                        List.of(new WxrTerm(null, "genre", "rock", "", "Rock", null, List.of())))))
                .containsExactly("category:slug:no-id", "category:7", "post_tag:slug:plain", "genre:slug:rock");
    }

    @Test
    void anIdOrSlugWrittenAgainGetsAKeyOfItsOwn() {
        assertThat(keys(first(
                        List.of(
                                category(5L, "a"),
                                category(5L, "b"),
                                category(5L, "a"),
                                category(null, "s"),
                                category(null, "s"),
                                // the same id in another taxonomy is another term
                                category(6L, "c")),
                        List.of(new WxrTag(5L, "a", "A", null, List.of()), new WxrTag(5L, "z", "Z", null, List.of())),
                        List.of(new WxrTerm(5L, "category", "late", "", "Late", null, List.of())))))
                .containsExactly(
                        "category:5",
                        "category:again:2:5",
                        "category:again:3:5",
                        "category:slug:s",
                        "category:again:2:slug:s",
                        "category:6",
                        "post_tag:5",
                        "post_tag:again:2:5",
                        "category:again:4:5");
    }

    @Test
    void aTaxonomyWhoseNameHoldsAColonNeverGetsAnotherEntrysKey() {
        // the taxonomy "category:again:2" with id 5 spells the key a second category 5 would get
        assertThat(keys(first(
                        List.of(category(5L, "a"), category(5L, "b"), category(5L, "c")),
                        List.of(),
                        List.of(
                                new WxrTerm(5L, "category:again:2", "x", "", "X", null, List.of()),
                                new WxrTerm(5L, "category:again:3", "y", "", "Y", null, List.of()),
                                new WxrTerm(5L, "category:again:3", "z", "", "Z", null, List.of())))))
                .containsExactly(
                        "category:5",
                        "category:again:2:5",
                        "category:again:3:5",
                        "category:again:2:again:2:5",
                        "category:again:3:again:2:5",
                        "category:again:3:again:3:5")
                .doesNotHaveDuplicates();
        // and the other way round: the taxonomy with the colon comes first
        WxrTerm spelled = new WxrTerm(5L, "genre:again:2", "x", "", "X", null, List.of());
        WxrTerm genre = new WxrTerm(5L, "genre", "g", "", "G", null, List.of());
        assertThat(keys(first(List.of(), List.of(), List.of(spelled, genre, genre, genre))))
                .containsExactly("genre:again:2:5", "genre:5", "genre:again:3:5", "genre:again:4:5")
                .doesNotHaveDuplicates();
    }

    @Test
    void aKeyTheColumnCannotHoldIsHashed() {
        String longSlug = "s".repeat(250);
        List<String> keys = keys(first(
                List.of(
                        category(null, longSlug),
                        category(null, "padded "),
                        category(null, "tab\there"),
                        category(null, "half\uD83D"),
                        category(null, "pair😀"),
                        category(null, "s".repeat(241))),
                List.of(),
                List.of(new WxrTerm(1L, "sha256", "x", "", "X", null, List.of()))));

        assertThat(keys.get(0)).isEqualTo("sha256:" + ImportMap.hash("category:slug:" + longSlug));
        assertThat(keys.get(1)).isEqualTo("sha256:" + ImportMap.hash("category:slug:padded "));
        assertThat(keys.get(2)).isEqualTo("sha256:" + ImportMap.hash("category:slug:tab\there"));
        assertThat(keys.get(3)).isEqualTo("sha256:" + ImportMap.hash("category:slug:half\uD83D"));
        assertThat(keys.get(4)).isEqualTo("category:slug:pair😀");
        // 255 characters fit
        assertThat(keys.get(5)).isEqualTo("category:slug:" + "s".repeat(241)).hasSize(255);
        // a key that looks like a hash is hashed, so no entry can claim another's hashed key
        assertThat(keys.get(6)).isEqualTo("sha256:" + ImportMap.hash("sha256:1"));
        assertThat(keys).allSatisfy(key -> assertThat(key.length()).isLessThanOrEqualTo(TermEntries.MAX_KEY));
    }

    @Test
    void theSameExportGivesTheSameKeys() {
        FirstPass export = first(
                List.of(category(5L, "a"), category(5L, "b"), category(null, "s"), category(null, "s")),
                List.of(),
                List.of());

        assertThat(keys(export)).isEqualTo(keys(export));
    }

    private static WxrCategory category(Long id, String slug) {
        return new WxrCategory(id, slug, "", slug, null, List.of());
    }

    private static List<String> keys(FirstPass first) {
        return TermEntries.of(first).stream().map(Entry::key).toList();
    }
}
