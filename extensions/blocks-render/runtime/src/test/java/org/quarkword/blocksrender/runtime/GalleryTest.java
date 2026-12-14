package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;

/**
 * The gallery shortcode against WordPress 7.1.3's answers over the
 * attachments of {@code render-fixtures.json}: the recorded values are the driver's {@code do_shortcode} answers of
 * {@code render-parity-cases.json} (ids {@code t10-gal-*}), run as the content chain runs the shortcode, inside
 * {@code the_content}, so the images carry no loading attributes. The feed form (D29) and the
 * right-to-left float (D30) are skipped cases.
 */
class GalleryTest {

    static final ThemeSupports OLD = TestChain.classicSupports();
    static final ThemeSupports HTML5 = TestChain.theme("quarkword");

    static CoreShortcodes codes(RenderMedia media, ThemeSupports supports) {
        return new CoreShortcodes(
                List.of(TestChain.provider(TestChain.TEST_SHORTCODES)),
                new CaptionShortcode(supports),
                new GalleryShortcode(media, supports));
    }

    /** do_shortcode in a fresh request with {@code post} as the current post (0: none). */
    static String render(String content, long post, ThemeSupports supports) {
        return render(content, post, supports, FixtureRenderMedia.standard(), new RequestRenderScope());
    }

    static String render(
            String content, long post, ThemeSupports supports, RenderMedia media, RequestRenderScope scope) {
        CoreShortcodes codes = codes(media, supports);
        Optional<RenderPost> current = post == 0 ? Optional.empty() : Optional.of(TestBlocks.post(post, "post"));
        return ScopeAccess.runIn(
                scope, () -> scope.withPost(current, () -> codes.shortcodes().apply(content)));
    }

    /** The attachment ids of a gallery's items, in order. */
    static List<Long> items(String html) {
        List<Long> ids = new ArrayList<>();
        Matcher m = Pattern.compile(
                        "gallery-icon[^>]*>\\s*(?:<a href='[^']*'>)?<img [^>]*src=\"[^\"]*/g?([a-z0-9-]+?)(?:-[0-9]+x[0-9]+)?\\.[a-z]+\"")
                .matcher(html);
        while (m.find()) {
            ids.add(fileIds(m.group(1)));
        }
        return ids;
    }

    private static long fileIds(String name) {
        return switch (name) {
            case "1" -> 21;
            case "2" -> 22;
            case "3" -> 23;
            default -> -1;
        };
    }

    @Test
    void oldMarkupHasTheStyleBlockAndRowBreaks() {
        // GA3's thumbnail has a srcset, GA1's and GA2's do not)
        assertThat(render("[gallery]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-tex"
                                + "t gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl"
                                + "><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a href='http://exampl"
                                + "e.org/?attachment_id=22'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>\n"
                                + "\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a hre"
                                + "f='http://example.org/?attachment_id=23'><img width=\"150\" height=\"150\" src=\"http://example.org/"
                                + "wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\""
                                + "\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11/g3-150x1"
                                + "50.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://example.org/w"
                                + "p-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>\n\t\t\t</dt"
                                + ">\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t"
                                + "\t</dd></dl><br style=\"clear: both\" />\n\t\t</div>\n");
    }

    @Test
    void html5MarkupHasNoStyleBlockAndNoBreaks() {
        assertThat(render("[gallery]", 20, HTML5))
                .isEqualTo(
                        "<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gallery-size-thumbnail'><figure cl"
                                + "ass='gallery-item'>\n\t\t\t<div class='gallery-icon landscape'>\n\t\t\t\t<a href='http://example.org"
                                + "/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/20"
                                + "26/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby="
                                + "\"gallery-1-21\" /></a>\n\t\t\t</div>\n\t\t\t\t<figcaption class='wp-caption-text gallery-caption' i"
                                + "d='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</figcaption></figure><figure"
                                + " class='gallery-item'>\n\t\t\t<div class='gallery-icon portrait'>\n\t\t\t\t<a href='http://example.o"
                                + "rg/?attachment_id=22'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/"
                                + "2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>\n\t\t"
                                + "\t</div></figure><figure class='gallery-item'>\n\t\t\t<div class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=23'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11"
                                + "/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>"
                                + "\n\t\t\t</div>\n\t\t\t\t<figcaption class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t"
                                + "\t\t\tThird\n\t\t\t\t</figcaption></figure>\n\t\t</div>\n");
    }

    @Test
    void columnsSetTheWidthAndTheBreaks() {
        String two = render("[gallery columns=\"2\"]", 20, OLD);
        assertThat(two)
                .contains(
                        "width: 50%;",
                        "</dl><br style=\"clear: both\" /><dl", "</dl>\n\t\t\t<br style='clear: both' />");
        String zero = render("[gallery columns=\"0\"]", 20, OLD);
        assertThat(zero).contains("width: 100%;", "gallery-columns-0").doesNotContain("<br");
        assertThat(render("[gallery columns=\"7\"]", 20, OLD))
                .contains("width: 14%;", "\n\t\t\t<br style='clear: both' />");
        assertThat(render("[gallery columns=\"-2\"]", 20, OLD))
                .contains("width: 100%;", "gallery-columns--2")
                .doesNotContain("<br");
        assertThat(render("[gallery columns=\"2abc\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 50%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-2 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-tex"
                                + "t gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl"
                                + "><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a href='http://exampl"
                                + "e.org/?attachment_id=22'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>\n"
                                + "\t\t\t</dt></dl><br style=\"clear: both\" /><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon"
                                + " landscape'>\n\t\t\t\t<a href='http://example.org/?attachment_id=23'><img width=\"150\" height="
                                + "\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thum"
                                + "bnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-con"
                                + "tent/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.j"
                                + "pg 300w, http://example.org/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100v"
                                + "w, 150px\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23"
                                + "'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl>\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");
        assertThat(render("[gallery columns=\"101\"]", 20, OLD)).contains("width: 0%;", "gallery-columns-101");
        assertThat(render("[gallery columns=\"1e1\"]", 20, OLD)).contains("width: 10%;", "gallery-columns-10");
    }

    @Test
    void linksGoToTheFileThePageOrNowhere() {
        assertThat(render("[gallery link=\"file\" size=\"medium\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-medium'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a h"
                                + "ref='http://example.org/wp-content/uploads/2026/11/g1.jpg'><img width=\"300\" height=\"225\" src="
                                + "\"http://example.org/wp-content/uploads/2026/11/g1-300x225.jpg\" class=\"attachment-medium size-medi"
                                + "um\" alt=\"\" aria-describedby=\"gallery-1-21\" srcset=\"http://example.org/wp-content/uploads/2026/"
                                + "11/g1-300x225.jpg 300w, http://example.org/wp-content/uploads/2026/11/g1.jpg 640w\" sizes=\"(max-wid"
                                + "th: 300px) 100vw, 300px\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' i"
                                + "d='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl><dl class='gallery-"
                                + "item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a href='http://example.org/wp-content/upl"
                                + "oads/2026/11/g2.jpg'><img width=\"225\" height=\"300\" src=\"http://example.org/wp-content/uploads/2"
                                + "026/11/g2-225x300.jpg\" class=\"attachment-medium size-medium\" alt=\"g2 alt\" srcset=\"http://examp"
                                + "le.org/wp-content/uploads/2026/11/g2-225x300.jpg 225w, http://example.org/wp-content/uploads/2026/11"
                                + "/g2.jpg 480w\" sizes=\"(max-width: 225px) 100vw, 225px\" /></a>\n\t\t\t</dt></dl><dl class='gallery-"
                                + "item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a href='http://example.org/wp-content/up"
                                + "loads/2026/11/g3.jpg'><img width=\"300\" height=\"300\" src=\"http://example.org/wp-content/uploads/"
                                + "2026/11/g3-300x300.jpg\" class=\"attachment-medium size-medium\" alt=\"\" aria-describedby=\"gallery"
                                + "-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://example.o"
                                + "rg/wp-content/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3."
                                + "jpg 500w\" sizes=\"(max-width: 300px) 100vw, 300px\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-capt"
                                + "ion-text gallery-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl><br style=\"clear: bo"
                                + "th\" />\n\t\t</div>\n");
        assertThat(render("[gallery link=\"none\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g1-150x150.j"
                                + "pg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-21\" />\n"
                                + "\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &"
                                + "#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-i"
                                + "con portrait'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/upload"
                                + "s/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" />\n\t\t"
                                + "\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<img width"
                                + "=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class="
                                + "\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://e"
                                + "xample.org/wp-content/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/202"
                                + "6/11/g3-300x300.jpg 300w, http://example.org/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-w"
                                + "idth: 150px) 100vw, 150px\" />\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id="
                                + "'gallery-1-23'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl><br style=\"clear: both\" />\n\t\t</div>\n");
        assertThat(render(
                        "[gallery]",
                        20,
                        OLD,
                        FixtureRenderMedia.standard().withPermalinks("/%postname%/"),
                        new RequestRenderScope()))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/gallery-three/g-one/'><img width=\"150\" height=\"150\" src=\"http://e"
                                + "xample.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-tex"
                                + "t gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl"
                                + "><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a href='http://exampl"
                                + "e.org/gallery-three/g-two/'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/up"
                                + "loads/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>"
                                + "\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a h"
                                + "ref='http://example.org/gallery-three/g-three/'><img width=\"150\" height=\"150\" src=\"http://examp"
                                + "le.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt"
                                + "=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11/g3-15"
                                + "0x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://example.or"
                                + "g/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>\n\t\t"
                                + "\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t"
                                + "\t\t\t</dd></dl><br style=\"clear: both\" />\n\t\t</div>\n");
        assertThat(render("[gallery link=\"FILE\" columns=0]", 20, OLD))
                .contains("href='http://example.org/?attachment_id=21'");
    }

    @Test
    void aLinkWithoutAnImageShowsTheTitle() {
        assertThat(render("[gallery size=none columns=0 link=file]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 100%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-0 gal"
                                + "lery-size-none'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a hre"
                                + "f='http://example.org/wp-content/uploads/2026/11/g1.jpg'>G one</a>\n\t\t\t</dt>\n\t\t\t\t<dd class='"
                                + "wp-caption-text gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n"
                                + "\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a hr"
                                + "ef='http://example.org/wp-content/uploads/2026/11/g2.jpg'>G two</a>\n\t\t\t</dt></dl><dl class='gall"
                                + "ery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a href='http://example.org/wp-conten"
                                + "t/uploads/2026/11/g3.jpg'>G three</a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-capti"
                                + "on' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl>\n\t\t</div>\n");
        assertThat(render("[gallery link=none size=\"\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<img width"
                                + "=\"640\" height=\"480\" src=\"http://example.org/wp-content/uploads/2026/11/g1.jpg\" class=\"attachm"
                                + "ent- size-\" alt=\"\" aria-describedby=\"gallery-1-21\" srcset=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/g1.jpg 640w, http://example.org/wp-content/uploads/2026/11/g1-300x225.jpg 300w\" sizes="
                                + "\"(max-width: 640px) 100vw, 640px\" />\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-capt"
                                + "ion' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl><dl class='ga"
                                + "llery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<img width=\"480\" height=\"640"
                                + "\" src=\"http://example.org/wp-content/uploads/2026/11/g2.jpg\" class=\"attachment- size-\" alt="
                                + "\"g2 alt\" srcset=\"http://example.org/wp-content/uploads/2026/11/g2.jpg 480w, http://example.org/wp"
                                + "-content/uploads/2026/11/g2-225x300.jpg 225w\" sizes=\"(max-width: 480px) 100vw, 480px\" />\n\t\t"
                                + "\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<img width"
                                + "=\"500\" height=\"500\" src=\"http://example.org/wp-content/uploads/2026/11/g3.jpg\" class=\"attachm"
                                + "ent- size-\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/g3.jpg 500w, http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg 150w, http://ex"
                                + "ample.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w\" sizes=\"(max-width: 500px) 100vw, 500px"
                                + "\" />\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t\t\t"
                                + "\tThird\n\t\t\t\t</dd></dl><br style=\"clear: both\" />\n\t\t</div>\n");
    }

    @Test
    void idsIncludeAndExcludeChooseTheImages() {
        assertThat(items(render("[gallery ids=\"23,21\"]", 20, OLD))).containsExactly(23L, 21L);
        assertThat(render("[gallery ids=\"23,21\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=23'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11"
                                + "/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>"
                                + "\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t\t\t\tThird"
                                + "\n\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-tex"
                                + "t gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl"
                                + ">\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");
        assertThat(items(render("[gallery include=\"23,21\"]", 20, OLD))).containsExactly(21L, 23L);
        assertThat(items(render("[gallery exclude=\"22\"]", 20, OLD))).containsExactly(21L, 23L);
        assertThat(items(render("[gallery order=\"DESC\" orderby=\"ID\"]", 20, OLD)))
                .containsExactly(23L, 22L, 21L);
        assertThat(items(render("[gallery ids=\"13,21\"]", 20, OLD))).containsExactly(21L);
        assertThat(items(render("[gallery include=\"-21, 23 abc\" columns=0 link=none]", 7, OLD)))
                .containsExactly(21L, 23L);
        assertThat(items(render("[gallery ids=\"23,21,23\" columns=0 link=none]", 7, OLD)))
                .containsExactly(23L, 21L);
        // "0" is PHP-empty, so the children of the post are shown; "00" names only id 0, which no post has
        assertThat(items(render("[gallery ids=\"0\" columns=0 link=none]", 20, OLD)))
                .containsExactly(21L, 22L, 23L);
        assertThat(render("[gallery ids=\"00\"]", 20, OLD)).isEmpty();
        assertThat(render("[gallery include=\"00\"]", 7, OLD)).isEmpty();
        // a list that names no id at all reads every image of the site, one page of posts_per_page
        assertThat(render("[gallery ids=\" \" columns=0 link=none]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 100%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-0 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/photo-150x15"
                                + "0.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"Alt text\" aria-describedby=\"gallery-1-"
                                + "9\" />\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-9'>\n\t\t\t"
                                + "\tA <em>sunny</em> &#8220;caption&#8221;\n\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t\t<dt cla"
                                + "ss='gallery-icon portrait'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-c"
                                + "ontent/uploads/2026/11/tall-150x150.png\" class=\"attachment-thumbnail size-thumbnail\" alt=\""
                                + "\" />\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t"
                                + "\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/pic-150x15"
                                + "0.webp\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" />\n\t\t\t</dt></dl><dl class='galle"
                                + "ry-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<img width=\"150\" height=\"150\" src="
                                + "\"http://example.org/wp-content/uploads/2026/11/anim-150x150.gif\" class=\"attachment-thumbnail size"
                                + "-thumbnail\" alt=\"\" />\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon l"
                                + "andscape'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/20"
                                + "26/11/edit-e1700000000000-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" />"
                                + "\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<img"
                                + " width=\"100\" height=\"80\" src=\"http://example.org/wp-content/uploads/2026/11/tiny.jpg\" class="
                                + "\"attachment-thumbnail size-thumbnail\" alt=\"\" />\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t"
                                + "\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/old/my image-1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" />\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>"
                                + "\n\t\t\t\t<img width=\"150\" height=\"75\" src=\"http://example.org/wp-content/uploads/2026/11/huge."
                                + "jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" srcset=\"http://example.org/wp-content/"
                                + "uploads/2026/11/huge.jpg 4000w, http://example.org/wp-content/uploads/2026/11/huge-300x150.jpg 300w,"
                                + " http://example.org/wp-content/uploads/2026/11/huge-1024x512.jpg 1024w\" sizes=\"(max-width: 150px) "
                                + "100vw, 150px\" />\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscap"
                                + "e'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g"
                                + "1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-"
                                + "21\" />\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-21'>\n\t\t"
                                + "\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t\t<dt class"
                                + "='gallery-icon portrait'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-con"
                                + "tent/uploads/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt"
                                + "\" />\n\t\t\t</dt></dl>\n\t\t</div>\n");
    }

    @Test
    void anotherPostsGalleryNeedsAVisibleParent() {
        assertThat(render("[gallery id=\"4\" size=\"medium\"]", 7, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-4 gallery-columns-3 gall"
                                + "ery-size-medium'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a hre"
                                + "f='http://example.org/?attachment_id=10'><img width=\"200\" height=\"300\" src=\"http://example.org/"
                                + "wp-content/uploads/2026/11/tall-200x300.png\" class=\"attachment-medium size-medium\" alt=\"\" srcse"
                                + "t=\"http://example.org/wp-content/uploads/2026/11/tall-200x300.png 200w, http://example.org/wp-conte"
                                + "nt/uploads/2026/11/tall-683x1024.png 683w, http://example.org/wp-content/uploads/2026/11/tall-768x11"
                                + "52.png 768w, http://example.org/wp-content/uploads/2026/11/tall.png 800w\" sizes=\"(max-width: 200px"
                                + ") 100vw, 200px\" /></a>\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon la"
                                + "ndscape'>\n\t\t\t\t<a href='http://example.org/?attachment_id=9'><img width=\"300\" height=\"200"
                                + "\" src=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" class=\"attachment-medium"
                                + " size-medium\" alt=\"Alt text\" aria-describedby=\"gallery-1-9\" srcset=\"http://example.org/wp-cont"
                                + "ent/uploads/2026/11/photo-300x200.jpg 300w, http://example.org/wp-content/uploads/2026/11/photo-1024"
                                + "x683.jpg 1024w, http://example.org/wp-content/uploads/2026/11/photo-768x512.jpg 768w, http://example"
                                + ".org/wp-content/uploads/2026/11/photo-1536x1024.jpg 1536w, http://example.org/wp-content/uploads/202"
                                + "6/11/photo-2048x1365.jpg 2048w\" sizes=\"(max-width: 300px) 100vw, 300px\" /></a>\n\t\t\t</dt>\n\t"
                                + "\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-9'>\n\t\t\t\tA <em>sunny</em> &#8220"
                                + ";caption&#8221;\n\t\t\t\t</dd></dl>\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");
        assertThat(render("[gallery]", 8, OLD)).isEmpty();
        assertThat(render("[gallery id=\"24\"]", 7, OLD)).isEmpty();
        assertThat(render("[gallery id=\"26\"]", 7, OLD)).isEmpty();
        assertThat(render("[gallery id=\"9999\"]", 7, OLD)).isEmpty();
        assertThat(render("[gallery id=\"-20\"]", 7, OLD)).isEmpty();
        assertThat(render("[gallery]", 0, OLD)).isEmpty();
        assertThat(items(render("[gallery id=\"20abc\" columns=0 link=none]", 7, OLD)))
                .containsExactly(21L, 22L, 23L);
        assertThat(items(render("[gallery id=\"2e1\" columns=0 link=none]", 7, OLD)))
                .containsExactly(21L, 22L, 23L);
    }

    @Test
    void tagsMustBeAllowedPostElements() {
        assertThat(render("[gallery itemtag=\"div\" icontag=\"span\" captiontag=\"p\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-thumbnail'><div class='gallery-item'>\n\t\t\t<span class='gallery-icon landscape'>\n\t\t"
                                + "\t\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://ex"
                                + "ample.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</span>\n\t\t\t\t<p class='wp-caption-te"
                                + "xt gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</p></di"
                                + "v><div class='gallery-item'>\n\t\t\t<span class='gallery-icon portrait'>\n\t\t\t\t<a href='http://ex"
                                + "ample.org/?attachment_id=22'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/u"
                                + "ploads/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>"
                                + "\n\t\t\t</span></div><div class='gallery-item'>\n\t\t\t<span class='gallery-icon landscape'>\n\t\t"
                                + "\t\t<a href='http://example.org/?attachment_id=23'><img width=\"150\" height=\"150\" src=\"http://ex"
                                + "ample.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11"
                                + "/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>"
                                + "\n\t\t\t</span>\n\t\t\t\t<p class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t\t\t\tThir"
                                + "d\n\t\t\t\t</p></div><br style=\"clear: both\" />\n\t\t</div>\n");
        assertThat(render("[gallery itemtag=\"foo\" icontag=\"script\" captiontag=\"bar\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-tex"
                                + "t gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl"
                                + "><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a href='http://exampl"
                                + "e.org/?attachment_id=22'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>\n"
                                + "\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a hre"
                                + "f='http://example.org/?attachment_id=23'><img width=\"150\" height=\"150\" src=\"http://example.org/"
                                + "wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\""
                                + "\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11/g3-150x1"
                                + "50.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://example.org/w"
                                + "p-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>\n\t\t\t</dt"
                                + ">\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t"
                                + "\t</dd></dl><br style=\"clear: both\" />\n\t\t</div>\n");
        assertThat(render("[gallery itemtag=\"DIV\" icontag=\"Sp-an\" captiontag=\"H2\"]", 20, OLD))
                .contains("<div class='gallery-item'>", "<dt class='gallery-icon ", "<h2 class='wp-caption-text");
        assertThat(render("[gallery itemtag=\"\" icontag=\"\" captiontag=\"\"]", 20, HTML5))
                .isEqualTo(
                        "<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gallery-size-thumbnail'><dl class="
                                + "'gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a href='http://example.org/?att"
                                + "achment_id=21'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11"
                                + "/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-"
                                + "1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-21'>"
                                + "\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t"
                                + "\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a href='http://example.org/?attachment_id=22'><img wi"
                                + "dth=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g2-150x150.jpg\" clas"
                                + "s=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>\n\t\t\t</dt></dl><dl class='gallery-"
                                + "item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a href='http://example.org/?attachment_i"
                                + "d=23'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g3-150x1"
                                + "50.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-23"
                                + "\" srcset=\"http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp"
                                + "-content/uploads/2026/11/g3-300x300.jpg 300w, http://example.org/wp-content/uploads/2026/11/g3.jpg 5"
                                + "00w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-t"
                                + "ext gallery-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl>\n\t\t</div>\n");
    }

    @Test
    void sizesAndInstances() {
        assertThat(render("[gallery size=\"full\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-full'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a hre"
                                + "f='http://example.org/?attachment_id=21'><img width=\"640\" height=\"480\" src=\"http://example.org/"
                                + "wp-content/uploads/2026/11/g1.jpg\" class=\"attachment-full size-full\" alt=\"\" aria-describedby="
                                + "\"gallery-1-21\" srcset=\"http://example.org/wp-content/uploads/2026/11/g1.jpg 640w, http://example."
                                + "org/wp-content/uploads/2026/11/g1-300x225.jpg 300w\" sizes=\"(max-width: 640px) 100vw, 640px\" /></a"
                                + ">\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirs"
                                + "t &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t\t<dt class='galler"
                                + "y-icon portrait'>\n\t\t\t\t<a href='http://example.org/?attachment_id=22'><img width=\"480\" height="
                                + "\"640\" src=\"http://example.org/wp-content/uploads/2026/11/g2.jpg\" class=\"attachment-full size-fu"
                                + "ll\" alt=\"g2 alt\" srcset=\"http://example.org/wp-content/uploads/2026/11/g2.jpg 480w, http://examp"
                                + "le.org/wp-content/uploads/2026/11/g2-225x300.jpg 225w\" sizes=\"(max-width: 480px) 100vw, 480px"
                                + "\" /></a>\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n"
                                + "\t\t\t\t<a href='http://example.org/?attachment_id=23'><img width=\"500\" height=\"500\" src=\"http:"
                                + "//example.org/wp-content/uploads/2026/11/g3.jpg\" class=\"attachment-full size-full\" alt=\"\" aria-"
                                + "describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-content/uploads/2026/11/g3.jpg 500w, htt"
                                + "p://example.org/wp-content/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp-content/upload"
                                + "s/2026/11/g3-300x300.jpg 300w\" sizes=\"(max-width: 500px) 100vw, 500px\" /></a>\n\t\t\t</dt>\n\t"
                                + "\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t\t</dd></"
                                + "dl><br style=\"clear: both\" />\n\t\t</div>\n");
        assertThat(render("[gallery columns=\"1\"][gallery columns=\"1\" ids=\"21\"]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 100%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-1 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-tex"
                                + "t gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl"
                                + "><br style=\"clear: both\" /><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n"
                                + "\t\t\t\t<a href='http://example.org/?attachment_id=22'><img width=\"150\" height=\"150\" src=\"http:"
                                + "//example.org/wp-content/uploads/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnai"
                                + "l\" alt=\"g2 alt\" /></a>\n\t\t\t</dt></dl><br style=\"clear: both\" /><dl class='gallery-item'>\n"
                                + "\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<a href='http://example.org/?attachment_id=23'><i"
                                + "mg width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg"
                                + "\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset="
                                + "\"http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp-content/u"
                                + "ploads/2026/11/g3-300x300.jpg 300w, http://example.org/wp-content/uploads/2026/11/g3.jpg 500w\" size"
                                + "s=\"(max-width: 150px) 100vw, 150px\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text galler"
                                + "y-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl><br style=\"clear: both\" />\n\t"
                                + "\t</div>\n\n\t\t<style>\n\t\t\t#gallery-2 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-2 .galle"
                                + "ry-item {\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t"
                                + "\twidth: 100%;\n\t\t\t}\n\t\t\t#gallery-2 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t"
                                + "\t#gallery-2 .gallery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() "
                                + "in wp-includes/media.php */\n\t\t</style>\n\t\t<div id='gallery-2' class='gallery galleryid-20 galle"
                                + "ry-columns-1 gallery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landsc"
                                + "ape'>\n\t\t\t\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src="
                                + "\"http://example.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-t"
                                + "humbnail\" alt=\"\" aria-describedby=\"gallery-2-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-cap"
                                + "tion-text gallery-caption' id='gallery-2-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t"
                                + "\t</dd></dl><br style=\"clear: both\" />\n\t\t</div>\n");
        assertThat(render("[gallery size=\"a b%41c\" link=none columns=0]", 20, OLD))
                .contains("gallery-size-abc'");
    }

    @Test
    void theInstanceCountsEveryCallOfTheRequest() {
        // one request, four galleries, the third empty
        RequestRenderScope scope = new RequestRenderScope();
        RenderMedia media = FixtureRenderMedia.standard();
        assertThat(render("[gallery columns=\"2\"]", 20, OLD, media, scope))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 50%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-2 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=21'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-1-21\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-tex"
                                + "t gallery-caption' id='gallery-1-21'>\n\t\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl"
                                + "><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<a href='http://exampl"
                                + "e.org/?attachment_id=22'><img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploa"
                                + "ds/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt\" /></a>\n"
                                + "\t\t\t</dt></dl><br style=\"clear: both\" /><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon"
                                + " landscape'>\n\t\t\t\t<a href='http://example.org/?attachment_id=23'><img width=\"150\" height="
                                + "\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thum"
                                + "bnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-23\" srcset=\"http://example.org/wp-con"
                                + "tent/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.j"
                                + "pg 300w, http://example.org/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100v"
                                + "w, 150px\" /></a>\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-23"
                                + "'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl>\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");
        assertThat(render("[gallery ids=\"23\"]", 20, OLD, media, scope))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-2 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-2 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-2 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-2 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-2' class='gallery galleryid-20 gallery-columns-3 gal"
                                + "lery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t"
                                + "\t<a href='http://example.org/?attachment_id=23'><img width=\"150\" height=\"150\" src=\"http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g3-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail"
                                + "\" alt=\"\" aria-describedby=\"gallery-2-23\" srcset=\"http://example.org/wp-content/uploads/2026/11"
                                + "/g3-150x150.jpg 150w, http://example.org/wp-content/uploads/2026/11/g3-300x300.jpg 300w, http://exam"
                                + "ple.org/wp-content/uploads/2026/11/g3.jpg 500w\" sizes=\"(max-width: 150px) 100vw, 150px\" /></a>"
                                + "\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-2-23'>\n\t\t\t\tThird"
                                + "\n\t\t\t\t</dd></dl>\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");
        assertThat(render("[gallery id=\"8\"]", 20, OLD, media, scope)).isEmpty();
        assertThat(render("[gallery link=\"none\" size=\"medium\"]", 4, OLD, media, scope))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-4 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-4 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 33%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-4 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-4 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-4' class='gallery galleryid-4 gallery-columns-3 gall"
                                + "ery-size-medium'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon portrait'>\n\t\t\t\t<img w"
                                + "idth=\"200\" height=\"300\" src=\"http://example.org/wp-content/uploads/2026/11/tall-200x300.png"
                                + "\" class=\"attachment-medium size-medium\" alt=\"\" srcset=\"http://example.org/wp-content/uploads/2"
                                + "026/11/tall-200x300.png 200w, http://example.org/wp-content/uploads/2026/11/tall-683x1024.png 683w, "
                                + "http://example.org/wp-content/uploads/2026/11/tall-768x1152.png 768w, http://example.org/wp-content/"
                                + "uploads/2026/11/tall.png 800w\" sizes=\"(max-width: 200px) 100vw, 200px\" />\n\t\t\t</dt></dl><dl cl"
                                + "ass='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t\t\t<img width=\"300\" height="
                                + "\"200\" src=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" class=\"attachment-m"
                                + "edium size-medium\" alt=\"Alt text\" aria-describedby=\"gallery-4-9\" srcset=\"http://example.org/wp"
                                + "-content/uploads/2026/11/photo-300x200.jpg 300w, http://example.org/wp-content/uploads/2026/11/photo"
                                + "-1024x683.jpg 1024w, http://example.org/wp-content/uploads/2026/11/photo-768x512.jpg 768w, http://ex"
                                + "ample.org/wp-content/uploads/2026/11/photo-1536x1024.jpg 1536w, http://example.org/wp-content/upload"
                                + "s/2026/11/photo-2048x1365.jpg 2048w\" sizes=\"(max-width: 300px) 100vw, 300px\" />\n\t\t\t</dt>\n"
                                + "\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-4-9'>\n\t\t\t\tA <em>sunny</em> &#82"
                                + "20;caption&#8221;\n\t\t\t\t</dd></dl>\n\t\t\t<br style='clear: both' />\n\t\t</div>\n");
    }

    @Test
    void withoutMediaAGalleryRendersAsNothing() {
        RequestRenderScope scope = new RequestRenderScope();
        assertThat(render("a[gallery]b[gallery ids=\"21\"]", 20, OLD, new NoRenderMedia(), scope))
                .isEqualTo("ab");
        assertThat(scope.nextGalleryInstance()).isEqualTo(3);
    }

    @Test
    void theOrderFollowsWordPresssQuery() {
        // the keys every query reads (php: the attachment query's ORDER BY for each orderby, order=DESC), then the id
        assertThat(GalleryShortcode.order("menu_order ID", "ASC"))
                .containsExactly(
                        new PostOrder(OrderKey.MENU_ORDER, true),
                        new PostOrder(OrderKey.ID, true),
                        new PostOrder(OrderKey.ID, true));
        assertThat(GalleryShortcode.order("foo", "desc"))
                .containsExactly(new PostOrder(OrderKey.DATE, false), new PostOrder(OrderKey.ID, true));
        // php: none orders nothing
        assertThat(GalleryShortcode.order("none", "DESC")).containsExactly(new PostOrder(OrderKey.ID, true));
        // php: FIELD(ID, list) with a list, post_date without one, whatever the direction
        assertThat(GalleryShortcode.order("post__in", "DESC"))
                .containsExactly(
                        new PostOrder(OrderKey.POST_IN, true),
                        new PostOrder(OrderKey.DATE, true),
                        new PostOrder(OrderKey.ID, true));
        assertThat(GalleryShortcode.order("Title id menu_order,ID\tx", "ASC"))
                .containsExactly(new PostOrder(OrderKey.DATE, true), new PostOrder(OrderKey.ID, true));
        // php: comment_count is a key (every attachment counts no comment here)
        assertThat(GalleryShortcode.order("  post_title  comment_count ", "Asc"))
                .containsExactly(
                        new PostOrder(OrderKey.TITLE, true),
                        new PostOrder(OrderKey.COMMENT_COUNT, true),
                        new PostOrder(OrderKey.ID, true));
        // php: rand is RAND(); a seeded RAND(3) is random here too (posts D45)
        assertThat(GalleryShortcode.order("rand", "ASC"))
                .containsExactly(new PostOrder(OrderKey.RAND, true), new PostOrder(OrderKey.ID, true));
        assertThat(GalleryShortcode.order("RAND(3)", "DESC"))
                .containsExactly(new PostOrder(OrderKey.RAND, false), new PostOrder(OrderKey.ID, true));
        // php: FIELD(ID, list) DESC then the title, in the direction
        assertThat(GalleryShortcode.order("post__in title", "DESC"))
                .containsExactly(
                        new PostOrder(OrderKey.POST_IN, false),
                        new PostOrder(OrderKey.TITLE, false),
                        new PostOrder(OrderKey.ID, true));
        assertThat(GalleryShortcode.order("ID", "asc "))
                .containsExactly(new PostOrder(OrderKey.ID, false), new PostOrder(OrderKey.ID, true));
    }

    @Test
    void orderedGalleries() {
        assertThat(items(render("[gallery columns=0 link=none orderby=\"title\" order=\"DESC\"]", 20, OLD)))
                .containsExactly(22L, 23L, 21L);
        assertThat(items(render(
                        "[gallery ids=\"23,21,22\" columns=0 link=none orderby=\"post__in\" order=\"DESC\"]", 7, OLD)))
                .containsExactly(23L, 21L, 22L);
        assertThat(items(render("[gallery ids=\"23,21,22\" columns=0 link=none orderby=\"0\"]", 7, OLD)))
                .containsExactly(23L, 21L, 22L);
        assertThat(items(render("[gallery columns=0 link=none orderby=\"foo\" order=\"DESC\"]", 20, OLD)))
                .containsExactly(23L, 22L, 21L);
    }

    /** PHP's (int) of a decimal or exponent goes through a double: 0.99999999999999999 is 1, infinity is 0. */
    @Test
    void columnsAndIdsAreReadThroughADouble() {
        assertThat(render("[gallery columns=\"0.99999999999999999\" link=none]", 20, OLD))
                .contains("width: 100%;", "gallery-columns-1 ");
        assertThat(render("[gallery columns=\"2.9999999999999999\" link=none]", 20, OLD))
                .contains("width: 33%;", "gallery-columns-3 ");
        assertThat(render("[gallery columns=\"1e400\" link=none]", 20, OLD))
                .contains("width: 100%;", "gallery-columns-0 ");
        assertThat(render("[gallery columns=\"9007199254740993.5\" link=none]", 20, OLD))
                .isEqualTo(
                        "\n\t\t<style>\n\t\t\t#gallery-1 {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#gallery-1 .gallery-item {"
                                + "\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n\t\t\t\twidth: 0%;"
                                + "\n\t\t\t}\n\t\t\t#gallery-1 img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#gallery-1 .ga"
                                + "llery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n\t\t\t/* see gallery_shortcode() in wp-includes/m"
                                + "edia.php */\n\t\t</style>\n\t\t<div id='gallery-1' class='gallery galleryid-20 gallery-columns-90071"
                                + "99254740994 gallery-size-thumbnail'><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landsca"
                                + "pe'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/"
                                + "g1-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1"
                                + "-21\" />\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gallery-caption' id='gallery-1-21'>\n\t"
                                + "\t\t\tFirst &#8220;cap&#8221; &#8212; ok\n\t\t\t\t</dd></dl><dl class='gallery-item'>\n\t\t\t<dt cla"
                                + "ss='gallery-icon portrait'>\n\t\t\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-c"
                                + "ontent/uploads/2026/11/g2-150x150.jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"g2 alt"
                                + "\" />\n\t\t\t</dt></dl><dl class='gallery-item'>\n\t\t\t<dt class='gallery-icon landscape'>\n\t\t"
                                + "\t\t<img width=\"150\" height=\"150\" src=\"http://example.org/wp-content/uploads/2026/11/g3-150x150"
                                + ".jpg\" class=\"attachment-thumbnail size-thumbnail\" alt=\"\" aria-describedby=\"gallery-1-23\" srcs"
                                + "et=\"http://example.org/wp-content/uploads/2026/11/g3-150x150.jpg 150w, http://example.org/wp-conten"
                                + "t/uploads/2026/11/g3-300x300.jpg 300w, http://example.org/wp-content/uploads/2026/11/g3.jpg 500w"
                                + "\" sizes=\"(max-width: 150px) 100vw, 150px\" />\n\t\t\t</dt>\n\t\t\t\t<dd class='wp-caption-text gal"
                                + "lery-caption' id='gallery-1-23'>\n\t\t\t\tThird\n\t\t\t\t</dd></dl>\n\t\t\t<br style='clear: both' /"
                                + ">\n\t\t</div>\n");
        // 20.99999999999999999 is 21, an attachment without children
        assertThat(render("[gallery id=\"20.99999999999999999\" columns=0 link=none]", 7, OLD))
                .isEmpty();
    }

    /** The orderby is url-decoded before it is split; post__in among other keys takes the direction. */
    @Test
    void orderbyIsUrlDecodedAndPostInTakesTheDirection() {
        assertThat(items(render(
                        "[gallery ids=\"23,21,22\" columns=0 link=none orderby=\"post__in+ID\" order=\"DESC\"]",
                        7,
                        OLD)))
                .containsExactly(22L, 21L, 23L);
        assertThat(items(render("[gallery columns=0 link=none orderby=\"%20title\" order=\"DESC\"]", 20, OLD)))
                .containsExactly(22L, 23L, 21L);
        assertThat(items(render(
                        "[gallery ids=\"21,22,23\" columns=0 link=none orderby=\"post__in \" order=\"DESC\"]", 7, OLD)))
                .containsExactly(23L, 22L, 21L);
        assertThat(items(render(
                        "[gallery ids=\"21,22,23\" columns=0 link=none orderby=\"post__in\" order=\"DESC\"]", 7, OLD)))
                .containsExactly(21L, 22L, 23L);
        assertThat(GalleryShortcode.order("menu_order%20ID", "DESC"))
                .containsExactly(
                        new PostOrder(OrderKey.MENU_ORDER, false),
                        new PostOrder(OrderKey.ID, false),
                        new PostOrder(OrderKey.ID, true));
    }

    /** Every recorded caption and gallery case gives WordPress's recorded answer (the skipped ones aside). */
    @Test
    void everyRecordedCaseMatchesWordPress() {
        RenderFunctions functions = new RenderFunctions(new ClassicGlobalSettings());
        Set<String> skipped =
                Set.of("t10-gal-g50", "t10-gal-g52", "t10-gal-g53", "t10-gal-cur-locked", "t10-gal-cur-private");
        int seen = 0;
        for (RecordedRenderCase c : RecordedRenderCase.load()) {
            if (!c.id().startsWith("t10-") || skipped.contains(c.id())) {
                continue;
            }
            JsonNode ours = functions.ours(c).orElseThrow();
            assertThat(ours.asText()).as(c.id()).isEqualTo(c.out().asText());
            seen++;
        }
        assertThat(seen).isGreaterThan(190);
    }

    @Test
    void attachmentPageLinksFollowASecureRequest() {
        // php (render parity t16-page-secure-gallery): on a secure page the gallery's attachment page links are
        // https, as get_attachment_link builds them on home_url()
        RenderContext secure = new RenderContext() {
            @Override
            public SiteId site() {
                return SiteId.of(1);
            }

            @Override
            public boolean secure() {
                return true;
            }
        };
        assertThat(ScopeAccess.runIn(new RequestRenderScope(), () -> {
                    SecureRendering.note(secure);
                    return MediaRenderMedia.pageLink("http://example.org/?attachment_id=9");
                }))
                .isEqualTo("https://example.org/?attachment_id=9");
        assertThat(ScopeAccess.runIn(
                        new RequestRenderScope(),
                        () -> MediaRenderMedia.pageLink("http://example.org/?attachment_id=9")))
                .isEqualTo("http://example.org/?attachment_id=9");
    }
}
