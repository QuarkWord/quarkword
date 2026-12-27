package org.quarkword.posts.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.posts.GlobalStylesSaveFilter;
import org.quarkword.posts.SaveFilters;

class KsesContentSanitizerTest {

    static final SaveFilters FILTERED = new SaveFilters(true, true);

    final KsesContentSanitizer sanitizer = new KsesContentSanitizer();

    @Test
    void titlesAreTrimmedThenFiltered() {
        assertThat(sanitizer.title("  <em>Hello</em> <img src=x>  ", FILTERED)).isEqualTo("<em>Hello</em> ");
        assertThat(sanitizer.title(" <img src=x> Hello", FILTERED)).isEqualTo(" Hello");
        assertThat(sanitizer.title("<script>alert(1)</script>Hi", FILTERED)).isEqualTo("alert(1)Hi");
        assertThat(sanitizer.title("Tom & Jerry", FILTERED)).isEqualTo("Tom &amp; Jerry");
        assertThat(sanitizer.title("A &amp; B < C", FILTERED)).isEqualTo("A &amp; B &lt; C");
    }

    @Test
    void unfilteredTitlesAreOnlyTrimmed() {
        assertThat(sanitizer.title("  Tom & Jerry  ", SaveFilters.NONE)).isEqualTo("Tom & Jerry");
        assertThat(sanitizer.title("<script>x</script>", SaveFilters.NONE)).isEqualTo("<script>x</script>");
    }

    @Test
    void aNulAtEitherEndOfATitleIsNotTrimmed() {
        assertThat(sanitizer.title("Title \0", SaveFilters.NONE)).isEqualTo("Title \0");
        assertThat(sanitizer.title("\0 Title", SaveFilters.NONE)).isEqualTo("\0 Title");
        assertThat(sanitizer.title("\t\n Title \013\r ", SaveFilters.NONE)).isEqualTo("Title");
        assertThat(sanitizer.title("\t\n Title \013\0", FILTERED)).isEqualTo("Title ");
    }

    @Test
    void contentIsFilteredWithThePostTagSet() {
        assertThat(sanitizer.content("<p onclick=\"x()\">Hi</p>", FILTERED)).isEqualTo("<p>Hi</p>");
        assertThat(sanitizer.content("<iframe src=\"x\"></iframe>ok", FILTERED)).isEqualTo("ok");
        assertThat(sanitizer.content("<div class=\"a\" style=\"color:red\">x</div>", FILTERED))
                .isEqualTo("<div class=\"a\" style=\"color:red\">x</div>");
    }

    @Test
    void invalidEntitiesAreConvertedForEveryone() {
        assertThat(sanitizer.content("a &#150; b", FILTERED)).isEqualTo("a &#8211; b");
        assertThat(sanitizer.content("a &#150; b", SaveFilters.NONE)).isEqualTo("a &#8211; b");
        assertThat(sanitizer.excerpt("a &#150; b", SaveFilters.NONE)).isEqualTo("a &#8211; b");
    }

    @Test
    void blockCustomCssIsStrippedOnlyForCallersWithoutEditCss() {
        String content = "<!-- wp:paragraph {\"style\":{\"css\":\"color:red\"}} --><p>x</p><!-- /wp:paragraph -->";
        assertThat(sanitizer.content(content, FILTERED))
                .isEqualTo("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
        assertThat(sanitizer.content(content, SaveFilters.NONE)).isEqualTo(content);
        assertThat(sanitizer.content(content, new SaveFilters(false, true)))
                .isEqualTo("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
    }

    @Test
    void excerptsAreFilteredWithThePostTagSet() {
        assertThat(sanitizer.excerpt("<p onclick=\"x()\">Hi</p>", FILTERED)).isEqualTo("<p>Hi</p>");
        assertThat(sanitizer.excerpt("<p onclick=\"x()\">Hi</p>", SaveFilters.NONE))
                .isEqualTo("<p onclick=\"x()\">Hi</p>");
    }

    @Test
    void theGlobalStylesFilterRunsOnFilteredContentBeforeTheEntitiesAndKses() {
        Recording styles = new Recording(Optional.of("<p onclick=\"x()\">&#150;</p>"));
        KsesContentSanitizer filtering = new KsesContentSanitizer(styles);
        String content = "<!-- wp:paragraph {\"style\":{\"css\":\"color:red\"}} --><p>x</p><!-- /wp:paragraph -->";

        // it gets the content without its custom CSS, and its answer goes through the entities and kses
        assertThat(filtering.content(content, FILTERED)).isEqualTo("<p>&#8211;</p>");
        assertThat(styles.seen).containsExactly("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
        assertThat(styles.filters).containsExactly(FILTERED);
        // with the caller's own filters, custom CSS kept
        filtering.content("{}", new SaveFilters(true, false));
        assertThat(styles.filters).containsExactly(FILTERED, new SaveFilters(true, false));
    }

    @Test
    void contentTheGlobalStylesFilterRefusesIsSavedEmpty() {
        KsesContentSanitizer filtering = new KsesContentSanitizer(new Recording(Optional.empty()));

        assertThat(filtering.content("{\"version\":3}", FILTERED)).isEmpty();
    }

    @Test
    void unfilteredContentAndExcerptsNeverReachTheGlobalStylesFilter() {
        Recording styles = new Recording(Optional.of("changed"));
        KsesContentSanitizer filtering = new KsesContentSanitizer(styles);

        assertThat(filtering.content("{\"a\": 1 }", SaveFilters.NONE)).isEqualTo("{\"a\": 1 }");
        assertThat(filtering.content("{\"a\": 1 }", new SaveFilters(false, true)))
                .isEqualTo("{\"a\": 1 }");
        assertThat(filtering.excerpt("{\"a\": 1 }", FILTERED)).isEqualTo("{\"a\": 1 }");
        assertThat(filtering.title("{\"a\": 1 }", FILTERED)).isEqualTo("{\"a\": 1 }");
        assertThat(styles.seen).isEmpty();
    }

    @Test
    void withoutAGlobalStylesModuleFilteredContentOnlyGetsKses() {
        String flagged = "{\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"<b>x</b>\"}}}";

        assertThat(sanitizer.content(flagged, FILTERED)).isEqualTo(flagged);
        assertThat(new NoGlobalStylesSaveFilter().present()).isFalse();
    }

    /** A global styles filter that answers one value and records what it was asked. */
    static final class Recording implements GlobalStylesSaveFilter {

        final Optional<String> answer;

        final List<String> seen = new ArrayList<>();

        final List<SaveFilters> filters = new ArrayList<>();

        Recording(Optional<String> answer) {
            this.answer = answer;
        }

        @Override
        public boolean present() {
            return true;
        }

        @Override
        public Optional<String> filter(String content, SaveFilters filters) {
            seen.add(content);
            this.filters.add(filters);
            return answer;
        }
    }
}
