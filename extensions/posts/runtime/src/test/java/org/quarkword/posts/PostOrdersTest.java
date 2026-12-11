package org.quarkword.posts;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * WordPress 7.1.3's reading of a Query block's {@code orderBy} and {@code order}, as php recorded the {@code ORDER BY}
 * clause it builds for each pair.
 */
class PostOrdersTest {

    private static PostOrder asc(OrderKey key) {
        return new PostOrder(key, true);
    }

    private static PostOrder desc(OrderKey key) {
        return new PostOrder(key, false);
    }

    @Test
    void textKeysAsWordPressReadsThem() {
        // ORDER BY post_title DESC, post_date DESC
        assertThat(PostOrders.parse("title date", "bogus")).containsExactly(desc(OrderKey.TITLE), desc(OrderKey.DATE));
        assertThat(PostOrders.parse("title date", "asc")).containsExactly(asc(OrderKey.TITLE), asc(OrderKey.DATE));
        // the injection keeps only its first token: ORDER BY post_title DESC
        assertThat(PostOrders.parse("post_title DESC, (SELECT SLEEP(1))", "desc"))
                .containsExactly(desc(OrderKey.TITLE));
        assertThat(PostOrders.parse("post_title DESC, (SELECT SLEEP(1))", "x")).containsExactly(desc(OrderKey.TITLE));
        // exactly "rand" drops the direction: ORDER BY RAND()
        assertThat(PostOrders.parse("rand", "asc")).containsExactly(asc(OrderKey.RAND));
        assertThat(PostOrders.parse("rand", "x")).containsExactly(asc(OrderKey.RAND));
        assertThat(PostOrders.parse("Rand", "x")).containsExactly(desc(OrderKey.DATE));
        assertThat(PostOrders.parse("rand title", "x")).containsExactly(desc(OrderKey.RAND), desc(OrderKey.TITLE));
        // a seeded RAND(n) anywhere in a token, in any case: ORDER BY RAND(3) ASC, random in QuarkWord
        assertThat(PostOrders.parse("RAND(3)", "asc")).containsExactly(asc(OrderKey.RAND));
        assertThat(PostOrders.parse("xRAND(3)y", "x")).containsExactly(desc(OrderKey.RAND));
        assertThat(PostOrders.parse("rAnD(07)", "ASC")).containsExactly(asc(OrderKey.RAND));
        assertThat(PostOrders.parse("RAND(99999999999999999999)", "asc")).containsExactly(asc(OrderKey.RAND));
        assertThat(PostOrders.parse("RAND(3) RAND(4)", "asc")).containsExactly(asc(OrderKey.RAND), asc(OrderKey.RAND));
        assertThat(PostOrders.parse("rand(12 rand(1x) RAND(5))", "asc")).containsExactly(asc(OrderKey.RAND));
        // no digits, or a sign: not a seed, so the date in the order's direction
        assertThat(PostOrders.parse("RAND()", "asc")).containsExactly(asc(OrderKey.DATE));
        assertThat(PostOrders.parse("RAND(-1)", "x")).containsExactly(desc(OrderKey.DATE));
        assertThat(PostOrders.parse("comment_count", "x")).containsExactly(desc(OrderKey.COMMENT_COUNT));
        assertThat(PostOrders.parse("comment_count title", "asc"))
                .containsExactly(asc(OrderKey.COMMENT_COUNT), asc(OrderKey.TITLE));
        assertThat(PostOrders.parse("menu_order title", "ASC"))
                .containsExactly(asc(OrderKey.MENU_ORDER), asc(OrderKey.TITLE));
        // decoded once more, then split on single spaces
        assertThat(PostOrders.parse("title+date", "asc")).containsExactly(asc(OrderKey.TITLE), asc(OrderKey.DATE));
        assertThat(PostOrders.parse("title%20date", "x")).containsExactly(desc(OrderKey.TITLE), desc(OrderKey.DATE));
        assertThat(PostOrders.parse("title%2Bdate", "asc")).containsExactly(asc(OrderKey.DATE));
        assertThat(PostOrders.parse("date  title", "asc")).containsExactly(asc(OrderKey.DATE), asc(OrderKey.TITLE));
        assertThat(PostOrders.parse(" title", "asc")).containsExactly(asc(OrderKey.TITLE));
        assertThat(PostOrders.parse("title\tdate", "asc")).containsExactly(asc(OrderKey.DATE));
        assertThat(PostOrders.parse("title\u0000date", "x")).containsExactly(desc(OrderKey.DATE));
        // "none" only as the whole value
        assertThat(PostOrders.parse("none", "asc")).containsExactly(asc(OrderKey.NONE));
        assertThat(PostOrders.parse("title none", "x")).containsExactly(desc(OrderKey.TITLE));
        // nothing left: the date in the order's direction
        assertThat(PostOrders.parse("", "asc")).containsExactly(asc(OrderKey.DATE));
        assertThat(PostOrders.parse("  ", "x")).containsExactly(desc(OrderKey.DATE));
        assertThat(PostOrders.parse("id", "x")).containsExactly(desc(OrderKey.DATE));
        assertThat(PostOrders.parse("ID", "asc")).containsExactly(asc(OrderKey.ID));
        assertThat(PostOrders.parse("relevance", "asc")).containsExactly(asc(OrderKey.DATE));
        assertThat(PostOrders.parse(
                        "post_date post_modified post_name name author post_author parent post_parent type"
                                + " post_type modified",
                        "asc"))
                .containsExactly(
                        asc(OrderKey.DATE),
                        asc(OrderKey.MODIFIED),
                        asc(OrderKey.NAME),
                        asc(OrderKey.NAME),
                        asc(OrderKey.AUTHOR),
                        asc(OrderKey.AUTHOR),
                        asc(OrderKey.PARENT),
                        asc(OrderKey.PARENT),
                        asc(OrderKey.TYPE),
                        asc(OrderKey.TYPE),
                        asc(OrderKey.MODIFIED));
        // the order: "ASC" in any case, anything else descending
        assertThat(PostOrders.parse("title", "aSc")).containsExactly(asc(OrderKey.TITLE));
        assertThat(PostOrders.parse("title", "asc ")).containsExactly(desc(OrderKey.TITLE));
        assertThat(PostOrders.parse("title", "aſc")).containsExactly(desc(OrderKey.TITLE));
    }

    @Test
    void listKeys() {
        // the whole value: its list's position, or without the list the date with no direction (ascending)
        assertThat(PostOrders.parse("post_parent__in", "desc"))
                .containsExactly(asc(OrderKey.PARENT_IN), asc(OrderKey.DATE));
        assertThat(PostOrders.parse("post__in", "x")).containsExactly(asc(OrderKey.POST_IN), asc(OrderKey.DATE));
        assertThat(PostOrders.parse("post_name__in", "x")).containsExactly(asc(OrderKey.NAME_IN), asc(OrderKey.DATE));
        // as a token it takes the order's direction: FIELD(post_parent, 19, 18) DESC, post_title DESC
        assertThat(PostOrders.parse("post_parent__in title", "desc"))
                .containsExactly(desc(OrderKey.PARENT_IN), desc(OrderKey.TITLE));
        assertThat(PostOrders.parse("title post_parent__in", "asc"))
                .containsExactly(asc(OrderKey.TITLE), asc(OrderKey.PARENT_IN));
        assertThat(PostOrders.parse("post__in title", "x"))
                .containsExactly(desc(OrderKey.POST_IN), desc(OrderKey.TITLE));
    }

    @Test
    void arrayForm() {
        Map<String, String> titleAndDate = new LinkedHashMap<>();
        titleAndDate.put("title", "ASC");
        titleAndDate.put("date", "x");
        // ORDER BY post_title ASC, post_date DESC
        assertThat(PostOrders.parse(titleAndDate)).containsExactly(asc(OrderKey.TITLE), desc(OrderKey.DATE));

        Map<String, String> loose = new LinkedHashMap<>();
        loose.put("title", "asc ");
        loose.put("date", "aSc");
        assertThat(PostOrders.parse(loose)).containsExactly(desc(OrderKey.TITLE), asc(OrderKey.DATE));

        Map<String, String> withBogus = new LinkedHashMap<>();
        withBogus.put("title", "DESC");
        withBogus.put("bogus", "ASC");
        assertThat(PostOrders.parse(withBogus)).containsExactly(desc(OrderKey.TITLE));

        Map<String, String> commentCount = new LinkedHashMap<>();
        commentCount.put("comment_count", "asc");
        commentCount.put("title", "desc");
        assertThat(PostOrders.parse(commentCount)).containsExactly(asc(OrderKey.COMMENT_COUNT), desc(OrderKey.TITLE));

        assertThat(PostOrders.parse(Map.of("rand", "ASC"))).containsExactly(asc(OrderKey.RAND));
        // keys are URL-decoded: ORDER BY post_title ASC; a decoded NUL leaves no known key
        assertThat(PostOrders.parse(Map.of("post%5Ftitle", "ASC"))).containsExactly(asc(OrderKey.TITLE));
        assertThat(PostOrders.parse(Map.of("post_title%00", "ASC"))).containsExactly(asc(OrderKey.NONE));
        assertThat(PostOrders.parse(Map.of("RAND(3)", "desc"))).containsExactly(desc(OrderKey.RAND));
        assertThat(PostOrders.parse(Map.of("post_parent__in", "desc"))).containsExactly(desc(OrderKey.PARENT_IN));
        // nothing known: no ORDER BY at all
        assertThat(PostOrders.parse(Map.of())).containsExactly(asc(OrderKey.NONE));
        assertThat(PostOrders.parse(Map.of("bogus", "ASC"))).containsExactly(asc(OrderKey.NONE));
        assertThat(PostOrders.parse(Map.of("none", "asc"))).containsExactly(asc(OrderKey.NONE));
        assertThat(PostOrders.parse(Map.of("0", "title"))).containsExactly(asc(OrderKey.NONE));
        assertThat(PostOrders.parse(Map.of("relevance", "asc"))).containsExactly(asc(OrderKey.NONE));
        assertThat(PostOrders.parse(Map.of("title date", "asc"))).containsExactly(asc(OrderKey.NONE));
    }

    @Test
    void hostileTokensAreLinear() {
        String tokens = "title date ".repeat(95_325);
        List<PostOrder> many =
                Bounded.bounded("1 MB of tokens", tokens.length(), () -> PostOrders.parse(tokens, "asc"));
        assertThat(many).hasSize(190_650);
        assertThat(many.get(0)).isEqualTo(asc(OrderKey.TITLE));
        assertThat(many.get(190_649)).isEqualTo(asc(OrderKey.DATE));

        String one = "x".repeat(1_048_576);
        assertThat(Bounded.bounded("1 MB token", one.length(), () -> PostOrders.parse(one, "asc")))
                .containsExactly(asc(OrderKey.DATE));

        String withNul = "title\u0000" + tokens;
        List<PostOrder> afterNul =
                Bounded.bounded("1 MB of tokens after a NUL", withNul.length(), () -> PostOrders.parse(withNul, "asc"));
        assertThat(afterNul).hasSize(190_649);
        assertThat(afterNul.get(0)).isEqualTo(asc(OrderKey.DATE));

        String seeds = "rand(".repeat(200_000) + "7";
        assertThat(Bounded.bounded("unclosed seeds", seeds.length(), () -> PostOrders.parse(seeds, "asc")))
                .containsExactly(asc(OrderKey.DATE));
    }
}
