package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * The first image copy of the post featured image block, with the {@code <img>} WordPress 7.1.3 wrote for the same
 * content and block style (PHP 8.4, the block's {@code useFirstImageFromPost} on a post without a featured image).
 */
class FirstImageTest {

    /** The block style of {@code {"height":"100px"}}: the height, then the default {@code object-fit}. */
    private static final String STYLE = "height:100px;object-fit:cover;";

    @Test
    void attributesAreCopiedInNameOrderDecodedAndRequoted() {
        assertThat(FirstImage.copy(
                        "<figure><img src='http://wp.test/a.jpg' alt=\"A &amp; B &hellip;\" class=x CLASS=y"
                                + " style=\"width:10px\"/></figure>",
                        STYLE))
                .hasValue("<img alt=\"A &amp; B …\" class=\"x\" src=\"http://wp.test/a.jpg\""
                        + " style=\"width:10px;height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy(
                        "<img zeta=\"1\" data-b=\"2\" alpha=\"3\" src=\"s\" style=\"a:b;\" width=\"5\">", STYLE))
                .hasValue("<img alpha=\"3\" data-b=\"2\" src=\"http://s\" style=\"a:b;height:100px;object-fit:cover;\""
                        + " width=\"5\" zeta=\"1\">");
        assertThat(FirstImage.copy("<img style=\"\" b=\"1\" a>", STYLE))
                .hasValue("<img a b=\"1\" style=\"height:100px;object-fit:cover;\">");
        // ordered by the written text: "a-=" before "a=", "b1=" before "b="; names lowercased, non-ASCII kept
        assertThat(FirstImage.copy(
                        "<img _a=\"1\" -b=\"2\" b=\"3\" B1=\"4\" a-=\"5\" ä=\"6\" a=\"7\" 1=\"8\" :x=\"9\">", ""))
                .hasValue("<img -b=\"2\" 1=\"8\" :x=\"9\" _a=\"1\" a-=\"5\" a=\"7\" b1=\"4\" b=\"3\" ä=\"6\">");
        // a name the tag processor may not write is left out
        assertThat(FirstImage.copy("<img a=1 a\"b=2 c=3>", "")).hasValue("<img a=\"1\" c=\"3\">");
        // the first of duplicate names
        assertThat(FirstImage.copy("<img src=\"a.jpg\" src=\"b.jpg\" SRC=\"c.jpg\">", STYLE))
                .hasValue("<img src=\"http://a.jpg\" style=\"height:100px;object-fit:cover;\">");
    }

    @Test
    void theBlockStyleFollowsTheImagesOwnStyle() {
        assertThat(FirstImage.copy("<img style=\"a:b;;\">", STYLE))
                .hasValue("<img style=\"a:b;height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<img style=\"a:b ; \">", STYLE))
                .hasValue("<img style=\"a:b ; ;height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<img style=\" \">", STYLE))
                .hasValue("<img style=\" ;height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<img style=\"a\">", STYLE))
                .hasValue("<img style=\"a;height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<img style>", STYLE)).hasValue("<img style=\"height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<img style=\"0\" src=\"a\">", "object-fit:cover;"))
                .hasValue("<img src=\"http://a\" style=\"0;object-fit:cover;\">");
        // without a block style the image's own style is copied as it is
        assertThat(FirstImage.copy("<img style=\"0\" src=\"a\">", "")).hasValue("<img src=\"http://a\" style=\"0\">");
        assertThat(FirstImage.copy("<img style=\"a:b;\" src=\"a\">", ""))
                .hasValue("<img src=\"http://a\" style=\"a:b;\">");
        assertThat(FirstImage.copy("<img style src=\"a\">", "")).hasValue("<img src=\"http://a\" style>");
        assertThat(FirstImage.copy("<img>", "")).hasValue("<img>");
        // a value the block escaped is escaped again
        assertThat(FirstImage.copy("<img src=\"a\">", "aspect-ratio:&#039;4/3&#039;;"))
                .hasValue("<img src=\"http://a\" style=\"aspect-ratio:&amp;#039;4/3&amp;#039;;\">");
    }

    @Test
    void urlsAreEscapedAndOtherValuesWrittenAsReferences() {
        assertThat(FirstImage.copy(
                        "<img src=\"javascript:alert(1)\" onerror=\"x\" title=\"&lt;b&gt; &#039;q&#039; &quot;\">",
                        STYLE))
                .hasValue("<img onerror=\"x\" style=\"height:100px;object-fit:cover;\""
                        + " title=\"&lt;b&gt; &apos;q&apos; &quot;\">");
        assertThat(FirstImage.copy(
                        "<img src=\"https://e.test/a b.jpg?x=1&y=2\" href=\"//e.test\" alt=\"&nbsp;&#x20AC;&euro\">",
                        STYLE))
                .hasValue("<img alt=\" €&amp;euro\" href=\"//e.test\""
                        + " src=\"https://e.test/a%20b.jpg?x=1&#038;y=2\" style=\"height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<img src=\"a.jpg\" data-x=\"a&#0;b\" title=\"a\u0001b\" alt=\"x\ty\r\nz\">", STYLE))
                .hasValue("<img alt=\"x\ty\nz\" data-x=\"a�b\" src=\"http://a.jpg\""
                        + " style=\"height:100px;object-fit:cover;\" title=\"a\u0001b\">");
        assertThat(FirstImage.copy(
                        "<picture><source srcset=\"x\"><img src=\"pic.jpg\" srcset=\"p 1x\" sizes=\"1px\" loading=\"eager\""
                                + " fetchpriority=\"low\" decoding=\"sync\"></picture>",
                        STYLE))
                .hasValue("<img decoding=\"sync\" fetchpriority=\"low\" loading=\"eager\" sizes=\"1px\""
                        + " src=\"http://pic.jpg\" srcset=\"p 1x\" style=\"height:100px;object-fit:cover;\">");
    }

    @Test
    void theFirstImgTagOutsideCommentsAndRawText() {
        assertThat(FirstImage.copy(
                        "<!-- <img src=\"c.jpg\"> --><script><img src=\"s.jpg\"></script><img src=\"real.jpg\">",
                        STYLE))
                .hasValue("<img src=\"http://real.jpg\" style=\"height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<textarea><img src=\"t.jpg\"></textarea><IMG SRC=\"upper.jpg\">", STYLE))
                .hasValue("<img src=\"http://upper.jpg\" style=\"height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<img/src=\"slash.jpg\">", STYLE))
                .hasValue("<img src=\"http://slash.jpg\" style=\"height:100px;object-fit:cover;\">");
        assertThat(FirstImage.copy("<p>no image</p>", STYLE)).isEmpty();
        assertThat(FirstImage.copy("<img", STYLE)).isEmpty();
        assertThat(FirstImage.copy("", STYLE)).isEmpty();
    }
}
