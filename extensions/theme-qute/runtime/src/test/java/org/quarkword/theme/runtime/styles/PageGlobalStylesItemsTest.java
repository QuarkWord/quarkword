package org.quarkword.theme.runtime.styles;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PageGlobalStylesItemsTest {

    @Test
    void anItemWithoutAClosingStyleTagIsKeptAsItIs() {
        assertThat(PageGlobalStylesItems.inlineItem(" :root{--a:1;} ")).isEqualTo(" :root{--a:1;} ");
        assertThat(PageGlobalStylesItems.inlineItem("a<style>b")).isEqualTo("a<style>b");
        assertThat(PageGlobalStylesItems.inlineItem("")).isEmpty();
    }

    @Test
    void aWholeStyleElementLosesItsTags() {
        // a duotone preset whose colours are the text "<style>red</style>"
        assertThat(PageGlobalStylesItems.inlineItem(":root{--wp--preset--duotone--qwgs-bad:<style>red</style>;}"))
                .isEqualTo(":root{--wp--preset--duotone--qwgs-bad:red;}");
        // from the first opener through its '>' to the last closer, letters in any case, then trimmed
        assertThat(PageGlobalStylesItems.inlineItem("\n x<STYLE media=all>y</style>z</Style> \t"))
                .isEqualTo("xy</style>z");
    }

    @Test
    void aClosingTagWithoutAWholeElementIsOnlyTrimmed() {
        assertThat(PageGlobalStylesItems.inlineItem(" color:red</style>x ")).isEqualTo("color:red</style>x");
        // the opener's '>' is the closer's own: nothing is cut
        assertThat(PageGlobalStylesItems.inlineItem("x<style y</style>z")).isEqualTo("x<style y</style>z");
        assertThat(PageGlobalStylesItems.inlineItem("</style><style>")).isEqualTo("</style><style>");
    }
}
