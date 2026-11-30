package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.ThemeSupports;

/**
 * The caption shortcode against WordPress 7.1.3's answers (CC14–CC19, items CC-G2–CC-G25; the recorded values are
 * the driver's {@code do_shortcode} answers of {@code render-parity-cases.json}, ids {@code t10-cap-*}), in old markup
 * and with HTML5 captions. CC-G21 needs the {@code img_caption_shortcode_width} filter, which is not built (D28).
 */
class CaptionTest {

    static final String IMG = "<img class=\"size-medium wp-image-9\""
            + " src=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300\""
            + " height=\"200\" />";

    /** do_shortcode with the test shortcodes and the caption shortcode, in a fresh request. */
    static String render(String content, ThemeSupports supports) {
        CoreShortcodes codes = new CoreShortcodes(
                List.of(TestChain.provider(TestChain.TEST_SHORTCODES)),
                new CaptionShortcode(supports),
                new GalleryShortcode(new NoRenderMedia(), supports));
        return ScopeAccess.runIn(
                new RequestRenderScope(), () -> codes.shortcodes().apply(content));
    }

    static String old(String content) {
        return render(content, TestChain.classicSupports());
    }

    static String html5(String content) {
        return render(content, TestChain.theme("quarkword"));
    }

    @Test
    void oldMarkupPointsTheImageAtTheCaptionParagraph() {
        // CC-G2
        assertThat(old("[caption id=\"attachment_9\" align=\"alignleft\" width=\"300\"]" + IMG
                        + " My caption[/caption]"))
                .isEqualTo(
                        "<div id=\"attachment_9\" style=\"width: 310px\" class=\"wp-caption alignleft\"><img aria-describedby"
                                + "=\"caption-attachment-9\" class=\"size-medium wp-image-9\" src=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300\" height=\"200\" /><p id=\"caption-attac"
                                + "hment-9\" class=\"wp-caption-text\">My caption</p></div>");
    }

    @Test
    void html5MarkupIsAFigureAtTheGivenWidth() {
        // CC-G3
        assertThat(html5("[caption id=\"attachment_9\" align=\"alignleft\" width=\"300\"]" + IMG
                        + " My caption[/caption]"))
                .isEqualTo(
                        "<figure id=\"attachment_9\" aria-describedby=\"caption-attachment-9\" style=\"width: 300px\" class="
                                + "\"wp-caption alignleft\"><img class=\"size-medium wp-image-9\" src=\"http://example.org/wp-content/u"
                                + "ploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300\" height=\"200\" /><figcaption id="
                                + "\"caption-attachment-9\" class=\"wp-caption-text\">My caption</figcaption></figure>");
    }

    @Test
    void theCaptionAttributeKeepsThePostsAllowedHtml() {
        // CC-G4, CC-G5
        assertThat(old("[caption width=\"300\" caption=\"Attr <b>bold</b> <script>x</script>\"]" + IMG + "[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 310px\" class=\"wp-caption alignnone\"><img class=\"size-medium wp-image-9\" src"
                                + "=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300"
                                + "\" height=\"200\" /><p class=\"wp-caption-text\">Attr <b>bold</b> x</p></div>");
        assertThat(old("[caption width=\"300\" caption=\"Plain\"]" + IMG + " ignored text[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 310px\" class=\"wp-caption alignnone\"><img class=\"size-medium wp-image-9\" src"
                                + "=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300"
                                + "\" height=\"200\" /> ignored text<p class=\"wp-caption-text\">Plain</p></div>");
    }

    @Test
    void aLinkedImageKeepsItsAnchor() {
        // CC-G6
        assertThat(old(
                        "[caption id=\"attachment_9\" align=\"aligncenter\" width=\"300\"]<a href=\"http://example.org/x\">"
                                + IMG + "</a> Linked <strong>cap</strong>[/caption]"))
                .isEqualTo(
                        "<div id=\"attachment_9\" style=\"width: 310px\" class=\"wp-caption aligncenter\"><a href=\"http://ex"
                                + "ample.org/x\"><img aria-describedby=\"caption-attachment-9\" class=\"size-medium wp-image-9\" src="
                                + "\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300"
                                + "\" height=\"200\" /></a><p id=\"caption-attachment-9\" class=\"wp-caption-text\">Linked <strong>cap<"
                                + "/strong></p></div>");
    }

    @Test
    void noWidthOrNoCaptionGivesTheImageAlone() {
        // CC-G7, CC-G8, CC-G10, CC-G18, CC-G19
        assertThat(old("[caption]" + IMG + " cap[/caption]")).isEqualTo(IMG);
        assertThat(old("[caption width=\"0\"]" + IMG + " cap[/caption]")).isEqualTo(IMG);
        assertThat(old("[caption width=\"-5\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .isEqualTo("<img src=\"x\">");
        assertThat(old("[caption width=\"300\"]" + IMG + "[/caption]")).isEqualTo(IMG);
        assertThat(old("[caption width=\"300\"]<img src=\"x.jpg\"> 0[/caption]"))
                .isEqualTo("<img src=\"x.jpg\">");
        assertThat(old("[caption width=\"300\"][audio src=\"http://example.org/a.mp3\"] Cap[/caption]"))
                .isEqualTo("[audio src=\"http://example.org/a.mp3\"] Cap");
        assertThat(old("[caption]before <img src=\"x.jpg\"> after[/caption]")).isEqualTo("<img src=\"x.jpg\">");
    }

    @Test
    void theWidthIsPhpsIntegerCast() {
        // CC-G9, H5
        assertThat(old("[caption width=\"300px\"]" + IMG + " cap[/caption]"))
                .startsWith("<div style=\"width: 310px\" ");
        assertThat(old("[caption width=\" 12px\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .startsWith("<div style=\"width: 22px\" ");
        assertThat(old("[caption width=\"1e2\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .startsWith("<div style=\"width: 110px\" ");
        // ten more than the largest integer is a float in PHP, which casts back to the smallest
        assertThat(old("[caption width=\"9223372036854775807\" caption=\"c\"]<img src=x>[/caption]"))
                .startsWith("<div style=\"width: -9223372036854775808px\" ");
        assertThat(old("[caption width=\"9223372036854775797\" caption=\"c\"]<img src=x>[/caption]"))
                .startsWith("<div style=\"width: 9223372036854775807px\" ");
        assertThat(html5("[caption width=\"9223372036854775807\" caption=\"c\"]<img src=x>[/caption]"))
                .startsWith("<figure style=\"width: 9223372036854775807px\" ");
    }

    @Test
    void theClassIsTrimmedAndEscaped() {
        // CC-G11, CC-G20
        assertThat(old("[caption class=\"extra one\" align=\"alignright\" width=\"300\"]" + IMG + " cap[/caption]"))
                .contains("class=\"wp-caption alignright extra one\"");
        assertThat(old("[caption align='a\"b' width=\"300\" caption=\"c\"]" + IMG + "[/caption]"))
                .contains("class=\"wp-caption a&quot;b\"");
        assertThat(old("[caption width=\"5\" align=\"\" class=\"\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 15px\" class=\"wp-caption\"><img src=\"x\"><p class=\"wp-caption-text\">c</p></d"
                                + "iv>");
    }

    @Test
    void idsAreUniquePerRequestAndPrefix() {
        // CC-G12, CC-G13, CC-G14, CC-G15
        String three = "[caption id=\"attachment_9\" width=\"300\"]" + IMG + " a[/caption][caption id=\"attachment_9\""
                + " width=\"300\"]" + IMG + " b[/caption][caption id=\"attachment_9\" width=\"300\"]" + IMG
                + " c[/caption]";
        assertThat(old(three))
                .isEqualTo(
                        "<div id=\"attachment_9\" style=\"width: 310px\" class=\"wp-caption alignnone\"><img aria-describedby"
                                + "=\"caption-attachment-9\" class=\"size-medium wp-image-9\" src=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300\" height=\"200\" /><p id=\"caption-attac"
                                + "hment-9\" class=\"wp-caption-text\">a</p></div><div id=\"attachment_9-2\" style=\"width: 310px\" cla"
                                + "ss=\"wp-caption alignnone\"><img aria-describedby=\"caption-attachment-9-2\" class=\"size-medium wp-"
                                + "image-9\" src=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text"
                                + "\" width=\"300\" height=\"200\" /><p id=\"caption-attachment-9-2\" class=\"wp-caption-text\">b</p></"
                                + "div><div id=\"attachment_9-3\" style=\"width: 310px\" class=\"wp-caption alignnone\"><img aria-descr"
                                + "ibedby=\"caption-attachment-9-3\" class=\"size-medium wp-image-9\" src=\"http://example.org/wp-conte"
                                + "nt/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300\" height=\"200\" /><p id=\"capti"
                                + "on-attachment-9-3\" class=\"wp-caption-text\">c</p></div>");
        assertThat(old("[caption id=\"attachment_9\" caption_id=\"my_cap\" width=\"300\"]" + IMG
                        + " a[/caption][caption caption_id=\"my_cap\" width=\"300\"]" + IMG + " b[/caption]"))
                .isEqualTo(
                        "<div id=\"attachment_9\" style=\"width: 310px\" class=\"wp-caption alignnone\"><img aria-describedby"
                                + "=\"my_cap\" class=\"size-medium wp-image-9\" src=\"http://example.org/wp-content/uploads/2026/11/pho"
                                + "to-300x200.jpg\" alt=\"Alt text\" width=\"300\" height=\"200\" /><p id=\"my_cap\" class=\"wp-caption"
                                + "-text\">a</p></div><div style=\"width: 310px\" class=\"wp-caption alignnone\"><img aria-describedby="
                                + "\"my_cap-2\" class=\"size-medium wp-image-9\" src=\"http://example.org/wp-content/uploads/2026/11/ph"
                                + "oto-300x200.jpg\" alt=\"Alt text\" width=\"300\" height=\"200\" /><p id=\"my_cap-2\" class=\"wp-capt"
                                + "ion-text\">b</p></div>");
        assertThat(old("[caption id=\"att 9!<x>\" width=\"300\"]" + IMG + " a[/caption]"))
                .startsWith("<div id=\"att9x\" ")
                .contains("aria-describedby=\"caption-att9x\"");
        assertThat(old("[caption id=\"pic-1\" width=\"300\"]" + IMG + " a[/caption][caption id=\"pic-1\" width=\"300\"]"
                        + IMG + " b[/caption]"))
                .contains("<div id=\"pic-1\" ", "<div id=\"pic-1-2\" ", "id=\"caption-pic-1-2\"");
        assertThat(old("[caption id=\"a\" width=\"5\" caption=\"c\"]<img src=x>[/caption][caption id=\"a-\" width=\"5\""
                        + " caption=\"c\"]<img src=x>[/caption][caption caption_id=\"caption-a\" width=\"5\" caption=\"c\"]"
                        + "<img src=x>[/caption]"))
                .isEqualTo(
                        "<div id=\"a\" style=\"width: 15px\" class=\"wp-caption alignnone\"><img aria-describedby=\"caption-a"
                                + "\" src=x><p id=\"caption-a\" class=\"wp-caption-text\">c</p></div><div id=\"a-\" style=\"width: 15px"
                                + "\" class=\"wp-caption alignnone\"><img aria-describedby=\"caption-a-\" src=x><p id=\"caption-a-"
                                + "\" class=\"wp-caption-text\">c</p></div><div style=\"width: 15px\" class=\"wp-caption alignnone"
                                + "\"><img aria-describedby=\"caption-a\" src=x><p id=\"caption-a\" class=\"wp-caption-text\">c</p></di"
                                + "v>");
        assertThat(old("[caption id=\"a%20b%zz-c\" width=\"5\" caption=\"c\"]<img src=x>[/caption]"))
                .startsWith("<div id=\"abzz-c\" ");
        assertThat(old("[caption id=\"a_b\" width=\"5\" caption=\"c\"]<img src=x>[/caption]"))
                .contains("id=\"a_b\"", "aria-describedby=\"caption-a-b\"");
    }

    @Test
    void anIdThatSanitisesToNothingOrZeroWritesNoCaptionId() {
        assertThat(old("[caption id=\"!!!\" width=\"5\" caption=\"c\"]<img src=x>[/caption]"))
                .isEqualTo(
                        "<div id=\"\" style=\"width: 15px\" class=\"wp-caption alignnone\"><img src=x><p class=\"wp-caption-t"
                                + "ext\">c</p></div>");
        assertThat(old("[caption id=\"0!\" width=\"5\" caption=\"c\"]<img src=x>[/caption][caption caption_id=\"0!\""
                        + " width=\"5\" caption=\"c\"]<img src=x>[/caption]"))
                .isEqualTo(
                        "<div id=\"0\" style=\"width: 15px\" class=\"wp-caption alignnone\"><img src=x><p class=\"wp-caption-"
                                + "text\">c</p></div><div style=\"width: 15px\" class=\"wp-caption alignnone\"><img aria-describedby="
                                + "\"0-2\" src=x><p id=\"0-2\" class=\"wp-caption-text\">c</p></div>");
        assertThat(html5("[caption id=\"!!!\" width=\"5\" caption=\"c\"]<img src=x>[/caption]"))
                .isEqualTo(
                        "<figure id=\"\" style=\"width: 5px\" class=\"wp-caption alignnone\"><img src=x><figcaption class="
                                + "\"wp-caption-text\">c</figcaption></figure>");
    }

    @Test
    void textBeforeTheImageIsDropped() {
        // CC-G16, CC-G17
        assertThat(old("[caption width=\"300\"]Before <img src=\"x.jpg\"> after[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 310px\" class=\"wp-caption alignnone\"><img src=\"x.jpg\"><p class=\"wp-caption-"
                                + "text\">after</p></div>");
        assertThat(old("[caption width=\"300\"]<a\\nhref=\"u\"><img src=\"x.jpg\"></a> c[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 310px\" class=\"wp-caption alignnone\"><img src=\"x.jpg\"></a><p class=\"wp-capt"
                                + "ion-text\">c</p></div>");
        assertThat(old("[caption width=\"5\"]x <a href=\"1\">y <a href=\"2\"> <img src=\"i\"> </a> rest[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 15px\" class=\"wp-caption alignnone\"><a href=\"2\"> <img src=\"i\"> </a><p clas"
                                + "s=\"wp-caption-text\">rest</p></div>");
        assertThat(old("[caption width=\"5\"]<a > <img src=\"i\">c[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 15px\" class=\"wp-caption alignnone\"><img src=\"i\"><p class=\"wp-caption-text"
                                + "\">c</p></div>");
    }

    @Test
    void theImageMatchIgnoresCaseAndNeedsOneSpace() {
        // CC-G24
        assertThat(old("[caption width=\"300\"]<IMG src=\"x.jpg\"> Upper[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 310px\" class=\"wp-caption alignnone\"><IMG src=\"x.jpg\"><p class=\"wp-caption-"
                                + "text\">Upper</p></div>");
        assertThat(old("[caption width=\"5\"]<A HREF=\"u\">\n\t <IMG SRC=\"x\"> \n </A> cap[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 15px\" class=\"wp-caption alignnone\"><A HREF=\"u\">\n\t <IMG SRC=\"x\"> \n </A>"
                                + "<p class=\"wp-caption-text\">cap</p></div>");
        assertThat(old("[caption width=\"5\"]<img >c[/caption]")).isEqualTo("<img >c");
        assertThat(old("[caption width=\"5\"]<img\tsrc=\"x\">c[/caption]")).isEqualTo("<img\tsrc=\"x\">c");
        assertThat(old("[caption width=\"5\"]<img  >c[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 15px\" class=\"wp-caption alignnone\"><img  ><p class=\"wp-caption-text\">c</p><"
                                + "/div>");
    }

    @Test
    void everyImageGetsTheAttributeAfterTheNestedShortcodesRan() {
        // CC-G22: the second image is caption text
        assertThat(old("[caption id=\"z\" width=\"300\"]<img src=\"x.jpg\"><img src=\"y.jpg\"> c[/caption]"))
                .isEqualTo(
                        "<div id=\"z\" style=\"width: 310px\" class=\"wp-caption alignnone\"><img aria-describedby=\"caption-"
                                + "z\" src=\"x.jpg\"><p id=\"caption-z\" class=\"wp-caption-text\"><img src=\"y.jpg\"> c</p></div>");
        assertThat(old("[caption id=\"z\" width=\"5\" caption=\"c\"][n]<img src=x>[/n]<img src=y>[/caption]"))
                .isEqualTo(
                        "<div id=\"z\" style=\"width: 15px\" class=\"wp-caption alignnone\"><n><img aria-describedby=\"captio"
                                + "n-z\" src=x></n><img aria-describedby=\"caption-z\" src=y><p id=\"caption-z\" class=\"wp-caption-tex"
                                + "t\">c</p></div>");
        assertThat(html5("[caption id=\"z\" width=\"5\" caption=\"c\"][n]<img src=x>[/n]<img src=y>[/caption]"))
                .isEqualTo(
                        "<figure id=\"z\" aria-describedby=\"caption-z\" style=\"width: 5px\" class=\"wp-caption alignnone"
                                + "\"><n><img src=x></n><img src=y><figcaption id=\"caption-z\" class=\"wp-caption-text\">c</figcaption"
                                + "></figure>");
    }

    @Test
    void theAliasAndMultiLineCaptions() {
        // CC-G23, CC-G25
        assertThat(old("[wp_caption width=\"300\"]" + IMG + " Alias[/wp_caption]"))
                .isEqualTo(
                        "<div style=\"width: 310px\" class=\"wp-caption alignnone\"><img class=\"size-medium wp-image-9\" src"
                                + "=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300"
                                + "\" height=\"200\" /><p class=\"wp-caption-text\">Alias</p></div>");
        assertThat(old("[caption width=\"300\"]" + IMG + "\n Line one\nline two [/caption]"))
                .isEqualTo(
                        "<div style=\"width: 310px\" class=\"wp-caption alignnone\"><img class=\"size-medium wp-image-9\" src"
                                + "=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt text\" width=\"300"
                                + "\" height=\"200\" /><p class=\"wp-caption-text\">Line one\nline two</p></div>");
        assertThat(old("[caption width=\"5\"]<img src=\"x\">\u000b\u000bcap\u000b[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 15px\" class=\"wp-caption alignnone\"><img src=\"x\"><p class=\"wp-caption-text"
                                + "\">cap</p></div>");
    }

    /** PHP's (int) of a decimal or exponent width goes through a double (infinity is 0). */
    @Test
    void widthsAreReadThroughADouble() {
        assertThat(old("[caption width=\"0.99999999999999999\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .isEqualTo(
                        "<div style=\"width: 11px\" class=\"wp-caption alignnone\"><img src=\"x\"><p class=\"wp-caption-text"
                                + "\">c</p></div>");
        assertThat(old("[caption width=\"2.9999999999999999\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .startsWith("<div style=\"width: 13px\" ");
        assertThat(old("[caption width=\"1e400\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .isEqualTo("<img src=\"x\">");
        assertThat(old("[caption width=\"9007199254740993.5\" caption=\"c\"]<img src=\"x\">[/caption]"))
                .startsWith("<div style=\"width: 9007199254741004px\" ");
        assertThat(ShortcodeValues.intval("-1e19")).isEqualTo(Long.MIN_VALUE);
        assertThat(ShortcodeValues.intval("1e30")).isEqualTo(Long.MAX_VALUE);
        assertThat(ShortcodeValues.intval("5e9223372036854775808")).isZero();
        assertThat(ShortcodeValues.intval("9223372036854775808")).isEqualTo(Long.MAX_VALUE);
    }
}
