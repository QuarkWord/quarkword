package org.quarkword.front.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.Queried;
import org.quarkword.core.PostId;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.QueriedObject;
import org.quarkword.front.QueryVars;
import org.quarkword.posts.PostPage;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;

/**
 * The front end's mapping into the blocks' main-query view: the conditional tags by WordPress name, and the query
 * string as PHP's {@code $_GET}, bounded on hostile query strings.
 */
class FrontMainQueryViewTest {

    @Test
    void conditionalsAreWordPressNames() {
        FrontFlags flags = FrontFlags.none()
                .withArchive(true)
                .withCategory(true)
                .withPaged(true)
                .withFeed(true)
                .withPostsPage(true);
        // flags WordPress has no conditional of this set for (the feed, the posts page) are not named
        assertThat(FrontMainQueryView.conditionals(flags, false))
                .containsExactly("is_archive", "is_category", "is_paged");
        assertThat(FrontMainQueryView.conditionals(FrontFlags.none().withHome(true), true))
                .containsExactly("is_home", "is_front_page");
        assertThat(FrontMainQueryView.conditionals(FrontFlags.notFound(), false))
                .containsExactly("is_404");
    }

    @Test
    void getIsThePhpParseOfTheRawQuery() {
        assertThat(FrontMainQueryView.get("a=1&b%5B%5D=x&b%5B%5D=y&c%5Bk%5D=%C3%A9&d.e=2"))
                .isEqualTo(Map.of("a", "1", "b", Map.of("0", "x", "1", "y"), "c", Map.of("k", "é"), "d_e", "2"));
        assertThat(FrontMainQueryView.get("")).isEmpty();
    }

    @Test
    void getValuesAreSlashedAsWpMagicQuotesSlashesThem() {
        assertThat(FrontMainQueryView.get("q=a%27b&r%5B%5D=c%22d&s=x%5Cy&query-1-page=2%27&n%27k=v"))
                .isEqualTo(Map.of(
                        "q", "a\\'b",
                        "r", Map.of("0", "c\\\"d"),
                        "s", "x\\\\y",
                        "query-1-page", "2\\'",
                        "n'k", "v"));
        assertThat(PhpStrings.addslashes("a\u0000b")).isEqualTo("a\\0b");
    }

    /** A rendered page for {@code request} at {@code target}. */
    private static CurrentPage.Page page(FrontRequest request, String target) {
        int question = target.indexOf('?');
        return new CurrentPage.Page(
                new FrontRoute.Entry(
                        "GET", target.substring(0, question), target.substring(question + 1), "wp.test", "http"),
                request,
                Optional.empty(),
                false);
    }

    /** A 404 the main query ran for: its posts and queried object kept, nothing shown, as the front end leaves it. */
    private static FrontRequest notFound(
            QueryVars vars, PostQuery query, List<PostSnapshot> posts, QueriedObject queried) {
        return new FrontRequest(
                vars,
                vars,
                FrontFlags.notFound(),
                Optional.ofNullable(queried),
                Optional.of(query),
                new PostPage(posts, posts.size(), posts.isEmpty() ? 0 : 1),
                0,
                0,
                404,
                Optional.empty(),
                false,
                Optional.empty(),
                Instant.EPOCH);
    }

    @Test
    void notFoundThatFoundAPostKeepsItAsTheGlobalPost() {
        // php: /?p=4&page=5 gives [is_404], found 1, max 0, $post 4, no queried object
        PostSnapshot alpha = FlagParserTest.snapshot(4, "post", "publish", "alpha");
        FrontRequest request = notFound(
                QueryVars.of(Map.of("p", "4", "page", "5")),
                PostQuery.builder().id(PostId.of(4)).types("post").build(),
                List.of(alpha),
                new QueriedObject.Post(alpha));
        org.quarkword.blocksrender.MainQuery main =
                FrontMainQueryView.of(page(request, "/?p=4&page=5"), FlagParserTest.BLOG_FRONT, query -> false);
        assertThat(main.conditionals()).containsExactly("is_404");
        assertThat(main.found()).isEqualTo(1);
        assertThat(main.maxPages()).isZero();
        assertThat(main.globalPost()).contains(alpha);
        assertThat(main.queried()).isEmpty();
    }

    @Test
    void notFoundKeepsThePageOfAPagePath() {
        // php: /?pagename=parent-page&page=3 gives [is_404], queried post 18, $post 18
        PostSnapshot parent = FlagParserTest.snapshot(18, "page", "publish", "parent-page");
        FrontRequest request = notFound(
                QueryVars.of(Map.of("pagename", "parent-page", "page", "3")),
                PostQuery.builder().id(PostId.of(18)).types("page").build(),
                List.of(parent),
                new QueriedObject.Post(parent));
        org.quarkword.blocksrender.MainQuery main = FrontMainQueryView.of(
                page(request, "/?pagename=parent-page&page=3"), FlagParserTest.BLOG_FRONT, query -> false);
        assertThat(main.queried()).contains(new Queried.Post(parent));
        assertThat(main.globalPost()).contains(parent);
    }

    @Test
    void hiddenPostOfAOnePostQueryIsFound() {
        // php: /?p=9 (a private post) for a visitor gives [is_404], found 1, no posts, no $post
        FrontRequest request = notFound(
                QueryVars.of(Map.of("p", "9")),
                PostQuery.builder().id(PostId.of(9)).types("post").build(),
                List.of(),
                null);
        org.quarkword.blocksrender.MainQuery main =
                FrontMainQueryView.of(page(request, "/?p=9"), FlagParserTest.BLOG_FRONT, query -> true);
        assertThat(main.found()).isEqualTo(1);
        assertThat(main.posts()).isEmpty();
        assertThat(main.globalPost()).isEmpty();
        assertThat(FrontMainQueryView.of(page(request, "/?p=9"), FlagParserTest.BLOG_FRONT, query -> false)
                        .found())
                .isZero();
    }

    @Test
    void hostileQueriesAreBounded() {
        String deep = "a" + "%5B%5D".repeat(100_000) + "=1";
        Bounded.bounded("deep query", deep.length(), () -> FrontMainQueryView.get(deep));
        String wide = "k=v&".repeat(250_000);
        Map<String, Object> parsed = Bounded.bounded("wide query", wide.length(), () -> FrontMainQueryView.get(wide));
        assertThat(parsed).containsExactly(Map.entry("k", "v"));
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            names.append('n').append(i).append("=1&");
        }
        Map<String, Object> limited =
                Bounded.bounded("many names", names.length(), () -> FrontMainQueryView.get(names.toString()));
        assertThat(limited).hasSize(1000);
    }
}
