package org.quarkword.posts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.posts.Bounded.bounded;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The content pages of a post and the text {@code get_the_content()} gives for one of them, recorded with WordPress
 * 7.1.3's {@code generate_postdata} and {@code get_the_content} under PHP (post 1016 titled "More", the host written
 * {@code wp.test}).
 */
class ContentPagesTest {

    private static final long ID = 1016;
    private static final String PERMALINK = "http://wp.test/?p=1016";
    private static final String MORE_TEXT = "<span aria-label=\"Continue reading More\">(more&hellip;)</span>";
    private static final String MORE_LINK =
            " <a href=\"http://wp.test/?p=1016#more-1016\" class=\"more-link\">" + MORE_TEXT + "</a>";

    private static final String MORE_POST = "<!-- wp:paragraph -->\n<p>Teaser text.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:more -->\n<!--more-->\n<!-- /wp:more -->\n\n"
            + "<!-- wp:paragraph -->\n<p>Rest text.</p>\n<!-- /wp:paragraph -->";

    private static final String PAGED_POST = "<!-- wp:paragraph -->\n<p>Page one.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->\n\n"
            + "<!-- wp:paragraph -->\n<p>Page two.</p>\n<!-- /wp:paragraph -->";

    private static String shown(String content, int page, boolean more) {
        return ContentPages.shown(content, ID, page, more, PERMALINK, MORE_TEXT);
    }

    @Test
    void theReferencePostHasThreePages() {
        assertThat(ContentPages.count("Intro<!--more-->Rest of one\n<!--nextpage-->\nTwo<!--nextpage-->Three"))
                .isEqualTo(3);
    }

    @Test
    void aTrailingMarkerLeavesAnEmptyLastPage() {
        assertThat(ContentPages.count("A<!--nextpage-->")).isEqualTo(2);
    }

    @Test
    void aLeadingMarkerIsDropped() {
        assertThat(ContentPages.count("<!--nextpage-->A")).isEqualTo(1);
    }

    @Test
    void theBlockDelimitersAroundAMarkerAreRemoved() {
        assertThat(ContentPages.count("A\n<!-- wp:nextpage --><!--nextpage--><!-- /wp:nextpage -->\nB"))
                .isEqualTo(2);
        assertThat(ContentPages.count("<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->A"))
                .isEqualTo(1);
    }

    @Test
    void contentWithoutAMarkerIsOnePage() {
        assertThat(ContentPages.count("Plain")).isEqualTo(1);
        assertThat(ContentPages.count("")).isEqualTo(1);
        assertThat(ContentPages.count("A<!--nextpage--><!--nextpage-->B")).isEqualTo(3);
    }

    @Test
    void theRawMarkerCountIgnoresEveryOtherRule() {
        assertThat(ContentPages.markers("<!--nextpage-->A\n<!--nextpage-->\nB")).isEqualTo(2);
        assertThat(ContentPages.markers("Plain")).isZero();
    }

    @Test
    void moreTagOnTheSingularView() {
        assertThat(shown(MORE_POST, 1, true))
                .isEqualTo("<!-- wp:paragraph -->\n<p>Teaser text.</p>\n<!-- /wp:paragraph -->\n\n\n"
                        + "<span id=\"more-1016\"></span>\n\n\n"
                        + "<!-- wp:paragraph -->\n<p>Rest text.</p>\n<!-- /wp:paragraph -->");
        // only the first more tag becomes the span
        assertThat(shown("A<!--more-->B<!--more-->C", 1, true))
                .isEqualTo("A<span id=\"more-1016\"></span>B<!--more-->C");
    }

    @Test
    void teaserWithTheMoreLink() {
        assertThat(shown(MORE_POST, 1, false))
                .isEqualTo("<!-- wp:paragraph -->\n<p>Teaser text.</p>\n<!-- /wp:paragraph -->\n\n\n" + MORE_LINK);
        // the teaser and its link are tag-balanced
        assertThat(shown("<p>A<!--more-->B</p>", 1, false)).isEqualTo("<p>A" + MORE_LINK + "</p>");
        // a more tag cut by a line feed is not one; the next on its line is
        assertThat(shown("A<!--more\nx-->B<!--more y-->C", 1, false))
                .isEqualTo("A<!--more\nx-->B <a href=\"http://wp.test/?p=1016#more-1016\" class=\"more-link\">y</a>");
        // on a later content page too
        assertThat(shown("P1<!--nextpage-->A<!--more-->B", 2, false)).isEqualTo("A" + MORE_LINK);
    }

    @Test
    void customMoreTextAndNoTeaser() {
        String link = " <a href=\"http://wp.test/?p=1016#more-1016\" class=\"more-link\">";
        assertThat(shown("A<!--more Read <b>on</b> -->B", 1, false)).isEqualTo("A" + link + "Read on</a>");
        // a custom text that trims to nothing, or to "0", writes no link at all
        assertThat(shown("A<!--more -->B", 1, false)).isEqualTo("A");
        assertThat(shown("A<!--more 0-->B", 1, false)).isEqualTo("A");
        // a text that is "0" as written is no text: the default link stays
        assertThat(shown("A<!--more0-->B", 1, false)).isEqualTo("A" + MORE_LINK);
        assertThat(shown("A<!--more00-->B", 1, false)).isEqualTo("A" + link + "00</a>");
        assertThat(shown("A<!--more <b></b> -->B", 1, false)).isEqualTo("A");
        // trimmed, then NUL bytes and backslash-zero runs removed, then tags stripped
        assertThat(shown("A<!--more \t x\u000B -->B", 1, false)).isEqualTo("A" + link + "x</a>");
        assertThat(shown("A<!--more R\u0000x -->B", 1, false)).isEqualTo("A" + link + "Rx</a>");
        assertThat(shown("A<!--more R\\\\00x -->B", 1, false)).isEqualTo("A" + link + "Rx</a>");
        assertThat(shown("A<!--more  x  -->B", 1, false)).isEqualTo("A" + link + " x </a>");
        // without a link text from the caller, a custom text is not used either
        assertThat(ContentPages.shown("A<!--more Read on -->B", ID, 1, false, PERMALINK, ""))
                .isEqualTo("A");
        // noteaser drops the teaser on the full view of a one-page post or of page 1, never on a later page
        assertThat(shown("A<!--more-->B<!--noteaser-->", 1, true))
                .isEqualTo("<span id=\"more-1016\"></span>B<!--noteaser-->");
        assertThat(shown("A<!--more-->B<!--noteaser--><!--nextpage-->X", 1, true))
                .isEqualTo("<span id=\"more-1016\"></span>B<!--noteaser-->");
        assertThat(shown("X<!--nextpage-->A<!--more-->B<!--noteaser-->", 2, true))
                .isEqualTo("A<span id=\"more-1016\"></span>B<!--noteaser-->");
        // and keeps it in the teaser view
        assertThat(shown("A<!--more-->B<!--noteaser-->", 1, false)).isEqualTo("A" + MORE_LINK);
    }

    @Test
    void pagesClampAndSplit() {
        assertThat(ContentPages.pages(PAGED_POST))
                .isEqualTo(List.of(
                        "<!-- wp:paragraph -->\n<p>Page one.</p>\n<!-- /wp:paragraph -->\n\n",
                        "\n\n<!-- wp:paragraph -->\n<p>Page two.</p>\n<!-- /wp:paragraph -->"));
        String one = "<!-- wp:paragraph -->\n<p>Page one.</p>\n<!-- /wp:paragraph -->\n\n";
        String two = "\n\n<!-- wp:paragraph -->\n<p>Page two.</p>\n<!-- /wp:paragraph -->";
        assertThat(shown(PAGED_POST, 1, true)).isEqualTo(one);
        assertThat(shown(PAGED_POST, 2, true)).isEqualTo(two);
        assertThat(shown(PAGED_POST, 9, true)).isEqualTo(two);
        assertThat(shown(PAGED_POST, 0, true)).isEqualTo(one);
        assertThat(shown(PAGED_POST, 2, false)).isEqualTo(two);
    }

    @Test
    void largeContentIsLinear() {
        String content = "x<!--nextpage-->".repeat(50_000) + "<!--more\n".repeat(50_000) + "y".repeat(100_000);
        String shown = bounded("content page", content.length(), () -> shown(content, 50_001, false));
        assertThat(shown).isEqualTo("<!--more\n".repeat(50_000) + "y".repeat(100_000));
        String tags = "<p><!--more-->".repeat(50_000) + "</p>".repeat(50_000);
        String balanced = bounded("balanced teaser", tags.length(), () -> shown(tags, 1, false));
        assertThat(balanced).isEqualTo("<p>" + MORE_LINK + "</p>");
    }
}
