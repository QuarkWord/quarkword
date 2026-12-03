package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * {@code wp_strip_inline_note_markers}, the items recorded on Twenty Twenty-Five, and the many-marker neighbours where WordPress is exact (1,001 siblings, 1,001
 * nested, one block of 1,001 notes, 1,001 blocks of one note). Above that WordPress's output is its own defect
 * (README D17); QuarkWord unwraps every marker.
 */
class InlineNoteMarkersTest {

    private static final String MARKER = "<mark class=\"wp-note\">a</mark>";

    private static String strip(String in) {
        return InlineNoteMarkersFilter.strip(in);
    }

    private static void same(String in) {
        assertThat(strip(in)).isSameAs(in);
    }

    @Test
    void directCalls() {
        assertThat(strip("<p>a <mark class=\"wp-note\" data-id=\"7\">b</mark> c</p>"))
                .isEqualTo("<p>a b c</p>");
        assertThat(strip("<p><mark data-id=\"1\" id=\"m\" class=\"x wp-note y\" style=\"color:red\">b</mark></p>"))
                .isEqualTo("<p>b</p>");
        assertThat(
                        strip(
                                "<p><mark class=\"wp-note-foo\">a</mark> <mark class=\"wp-notes\">b</mark> <mark class=\"awp-note\">c</mark></p>"))
                .isEqualTo(
                        "<p><mark class=\"wp-note-foo\">a</mark> <mark class=\"wp-notes\">b</mark> <mark class=\"awp-note\">c</mark></p>");
        same("<p>a <mark class=\"WP-NOTE\" data-id=\"1\">b</mark> c <mark>d</mark></p>");
        assertThat(strip("<p class=\"wp-note\"><mark class=\"WP-NOTE\">b</mark> <mark class=\"Wp-Note\">c</mark></p>"))
                .isEqualTo(
                        "<p class=\"wp-note\"><mark class=\"WP-NOTE\">b</mark> <mark class=\"Wp-Note\">c</mark></p>");
        assertThat(strip("<p><MARK CLASS=\"wp-note\">b</MARK> <Mark class=\"wp-note\">c</mArK></p>"))
                .isEqualTo("<p>b c</p>");
        assertThat(
                        strip(
                                "<p><mark class='wp-note'>a</mark> <mark class=wp-note>b</mark> <mark class=wp-note data-id=1>c</mark></p>"))
                .isEqualTo("<p>a b c</p>");
        assertThat(strip("<p><mark class=\"wp&#45;note\">a</mark> <mark class=\"wp-note\">b</mark></p>"))
                .isEqualTo("<p>a b</p>");
        same("<p><mark class=\"wp&#45;note\">a</mark></p>");
        assertThat(strip("<p><mark class=\"wp-note\">a<mark>b</mark>c</mark></p>"))
                .isEqualTo("<p>a<mark>b</mark>c</p>");
        assertThat(strip("<p><mark class=\"hl\">a<mark class=\"wp-note\">b</mark>c</mark></p>"))
                .isEqualTo("<p><mark class=\"hl\">abc</mark></p>");
        assertThat(strip("<p><mark class=\"wp-note\">a<mark>b</mark>c</mark>d</mark></p>"))
                .isEqualTo("<p>a<mark>b</mark>cd</mark></p>");
        assertThat(strip("<p>a</mark> <mark class=\"wp-note\">b</mark></p>")).isEqualTo("<p>a</mark> b</p>");
        assertThat(strip("<p><mark class=\"wp-note\">b</p><p>c</p>")).isEqualTo("<p>b</p><p>c</p>");
        assertThat(
                        strip(
                                "<p><!-- </mark> --><mark class=\"wp-note\" title=\"</mark>\">a</mark><!-- <mark class=\"wp-note\"> -->b</p>"))
                .isEqualTo("<p><!-- </mark> -->a<!-- <mark class=\"wp-note\"> -->b</p>");
        assertThat(
                        strip(
                                "<script>var a = \"<mark class=\\\"wp-note\\\">x</mark>\";</script><textarea><mark class=\"wp-note\">y</mark></textarea><style>/* <mark class=\"wp-note\"> */</style><p><mark class=\"wp-note\">z</mark></p>"))
                .isEqualTo(
                        "<script>var a = \"<mark class=\\\"wp-note\\\">x</mark>\";</script><textarea><mark class=\"wp-note\">y</mark></textarea><style>/* <mark class=\"wp-note\"> */</style><p>z</p>");
        assertThat(
                        strip(
                                "<p><mark class=\"x\" class=\"wp-note\">a</mark> <mark class=\"wp-note\" class=\"x\">b</mark></p>"))
                .isEqualTo("<p><mark class=\"x\" class=\"wp-note\">a</mark> b</p>");
        assertThat(strip("<p><mark class=\"wp-note\"/>a</mark> b</p>")).isEqualTo("<p>a b</p>");
        assertThat(strip("<p><mark class=\"wp-note\">a</mark></p><mark class=\"wp-note"))
                .isEqualTo("<p>a</p><mark class=\"wp-note");
        assertThat(strip("<p><mark class=\" wp-note \">a</mark> <mark class=\"x\twp-note\ny\">b</mark></p>"))
                .isEqualTo("<p>a b</p>");
        assertThat(strip("<p><span class=\"wp-note\">a</span><div class=\"wp-note\">b</div></p>"))
                .isEqualTo("<p><span class=\"wp-note\">a</span><div class=\"wp-note\">b</div></p>");
        assertThat(
                        strip(
                                "<p><mark class=\"wp-note\">a</mark><mark class=\"wp-note\"></mark><mark class=\"wp-note\">b</mark></p>"))
                .isEqualTo("<p>ab</p>");
        assertThat(strip("<p class=\"wp-note\"><mark class>a</mark></p>"))
                .isEqualTo("<p class=\"wp-note\"><mark class>a</mark></p>");
        assertThat(strip("<p>é<mark class=\"wp-note\">ü€</mark>😀</p>")).isEqualTo("<p>éü€😀</p>");
        same("<p>wp-note</p>");
        same("");
    }

    @Test
    void throughDoBlocks() {
        String tt5 = "twentytwentyfive";
        assertThat(
                        SupportsPipelines.doBlocks(
                                tt5,
                                "<!-- wp:paragraph --><p>a <mark class=\"wp-note\" data-id=\"3\">b</mark> c</p><!-- /wp:paragraph -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">a b c</p>");
        // the first tag the later filters see is the one that remains
        assertThat(SupportsPipelines.doBlocks(
                        tt5, "<!-- wp:paragraph --><mark class=\"wp-note\">x</mark><p>y</p><!-- /wp:paragraph -->"))
                .isEqualTo("x<p class=\"wp-block-paragraph\">y</p>");
        // the paragraph keeps the stray closer, the group pairs it with its opener
        assertThat(
                        SupportsPipelines.doBlocks(
                                tt5,
                                "<!-- wp:group --><div class=\"wp-block-group\"><mark class=\"wp-note\">x<!-- wp:paragraph --><p>a</mark>b</p><!-- /wp:paragraph --></div><!-- /wp:group -->"))
                .isEqualTo("<div class=\"wp-block-group\">x<p class=\"wp-block-paragraph\">ab</p></div>");
        // free-form content
        assertThat(SupportsPipelines.doBlocks(tt5, "<p>a <mark class=\"wp-note\">b</mark> c</p>"))
                .isEqualTo("<p>a b c</p>");
        // the typography filter runs first, then the notes filter
        assertThat(
                        SupportsPipelines.doBlocks(
                                tt5,
                                "<!-- wp:paragraph {\"style\":{\"typography\":{\"fontSize\":\"20px\"}}} --><p style=\"font-size:20px\"><mark class=\"wp-note\">a</mark></p><!-- /wp:paragraph -->"))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.588), 20px);\">a</p>");
        assertThat(
                        SupportsPipelines.doBlocks(
                                tt5,
                                "<!-- wp:paragraph --><p><mark style=\"background-color:rgba(0, 0, 0, 0.33)\" class=\"has-inline-color has-vivid-red-color\">a</mark> <mark class=\"wp-note\" data-id=\"9\">b</mark></p><!-- /wp:paragraph -->"))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\"><mark style=\"background-color:rgba(0, 0, 0, 0.33)\" class=\"has-inline-color has-vivid-red-color\">a</mark> b</p>");
    }

    /** The counts where WordPress's own output is right, and the larger ones where every marker goes here. */
    @Test
    void manyMarkers() {
        for (int n : new int[] {500, 999, 1000, 1001, 1002, 1500, 2001}) {
            assertThat(strip(MARKER.repeat(n))).as("%d siblings", n).isEqualTo("a".repeat(n));
        }
        for (int n : new int[] {999, 1000, 1001, 1500}) {
            assertThat(strip(nested(n))).as("%d nested", n).isEqualTo("a");
        }
        assertThat(SupportsPipelines.doBlocks(
                        "twentytwentyfive",
                        "<!-- wp:paragraph --><p>" + MARKER.repeat(1001) + "</p><!-- /wp:paragraph -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">" + "a".repeat(1001) + "</p>");
        assertThat(SupportsPipelines.doBlocks(
                        "twentytwentyfive",
                        ("<!-- wp:paragraph --><p>" + MARKER + "</p><!-- /wp:paragraph -->").repeat(1001)))
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p>".repeat(1001));
    }

    static String nested(int n) {
        return "<mark class=\"wp-note\">".repeat(n) + "a" + "</mark>".repeat(n);
    }
}
