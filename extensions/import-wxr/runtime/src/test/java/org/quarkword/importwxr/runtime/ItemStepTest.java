package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wxr.WxrComment;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrItemTerm;
import org.quarkword.lib.wxr.WxrMeta;

/** The parts of the items phase that need no database: an item's key, its menu order and its weight. */
class ItemStepTest {

    private static WxrItem.Builder item() {
        return WxrItem.builder()
                .title("Hello")
                .postType("post")
                .postDate("2020-01-02 03:04:05")
                .postName("hello")
                .guid("http://old.example.test/?p=7");
    }

    @Test
    void anItemWithAnIdIsKnownByIt() {
        assertThat(ItemStep.key(item().postId(7L).build())).isEqualTo("7");
        assertThat(ItemStep.key(item().postId(Long.MAX_VALUE).build())).isEqualTo("9223372036854775807");
    }

    @Test
    void anItemWithoutAPositiveIdIsKnownByWhatItIs() {
        String key = ItemStep.key(item().build());

        assertThat(key).startsWith("noid:").hasSize(5 + 64);
        // no id, 0 and a negative id are the same: no id
        assertThat(ItemStep.key(item().postId(0L).build())).isEqualTo(key);
        assertThat(ItemStep.key(item().postId(-7L).build())).isEqualTo(key);
        // the same item again has the same key, whatever its meta, terms and status
        assertThat(ItemStep.key(item().status("draft")
                        .postMeta(List.of(new WxrMeta("k", "v")))
                        .terms(List.of(new WxrItemTerm("category", "news", "News")))
                        .build()))
                .isEqualTo(key);
        // another title, type, date, slug, guid, content or excerpt has another
        assertThat(List.of(
                        ItemStep.key(item().title("Hello!").build()),
                        ItemStep.key(item().postType("page").build()),
                        ItemStep.key(item().postDate("2020-01-02 03:04:06").build()),
                        ItemStep.key(item().postName("hello-2").build()),
                        ItemStep.key(item().guid("http://old.example.test/?p=8").build()),
                        ItemStep.key(item().content("other content").build()),
                        ItemStep.key(item().excerpt("other excerpt").build()),
                        ItemStep.key(item().content("x").excerpt("").build()),
                        ItemStep.key(item().content("").excerpt("x").build()),
                        ItemStep.key(item().title(null).build()),
                        key))
                .doesNotHaveDuplicates();
        // the fields do not run into each other
        assertThat(ItemStep.key(item().title("ab").postType("c").build()))
                .isNotEqualTo(ItemStep.key(item().title("a").postType("bc").build()));
        assertThat(ItemStep.key(WxrItem.builder().build())).startsWith("noid:");
    }

    @Test
    void aMenuOrderIsCutToWhatItsColumnHolds() {
        // WordPress stored 2147483647 for 99999999999, and -3 as it is
        assertThat(ItemStep.menuOrder(99_999_999_999L)).isEqualTo(Integer.MAX_VALUE);
        assertThat(ItemStep.menuOrder(-3L)).isEqualTo(-3);
        assertThat(ItemStep.menuOrder(-99_999_999_999L)).isEqualTo(Integer.MIN_VALUE);
        assertThat(ItemStep.menuOrder(7L)).isEqualTo(7);
        // not a whole number in the export: none
        assertThat(ItemStep.menuOrder(null)).isZero();
    }

    @Test
    void anItemWeighsItsText() {
        WxrItem item = item().title("12345")
                .content("c".repeat(1_000))
                .excerpt("e".repeat(100))
                .postMeta(List.of(new WxrMeta("key", "v".repeat(50)), new WxrMeta(null, null)))
                .terms(List.of(new WxrItemTerm("category", "news", "News"), new WxrItemTerm(null, null, null)))
                .comments(List.of(WxrComment.builder()
                        .content("m".repeat(10))
                        .commentMeta(List.of(new WxrMeta("k", "v")))
                        .build()))
                .build();

        assertThat(ItemStep.weight(item)).isEqualTo(5 + 1_000 + 100 + 3 + 50 + 4 + 4 + 10 + 2);
        assertThat(ItemStep.weight(WxrItem.builder().build())).isZero();
    }
}
