package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.coreblocks.runtime.Bounded;

/**
 * The media-text featured image's steps over the saved content, each against WordPress 7.1.3's output for the same
 * content (php runs of the block with the global post's featured image, attachment 7 with the alternative text
 * {@code Alt 7}, as the first generated id): the image-fill classes, the generated id on the media figure, the empty
 * image written after WordPress's opener pattern, and the image's attributes on the first such image after the first
 * figure. Hostile inputs stay within {@link Bounded}'s bound.
 */
class MediaTextMarkupTest {

    private static final String URL = "http://example.org/wp-content/uploads/2026/01/a7.jpg";

    /** Saved content, the media position and image fill, and WordPress's output. */
    record Pin(String content, boolean right, boolean fill, String wordPress) {}

    /**
     * An opener text WordPress writes the empty image after, inside another element's text or attribute: WordPress's
     * output, and QuarkWord's, which leaves the text as saved.
     */
    record Placed(String content, boolean right, boolean fill, String wordPress, String quarkWord) {}

    private static MediaTextRenderer.Featured featured(boolean right, boolean fill) {
        return new MediaTextRenderer.Featured(
                "wp-block-media-text__media-1", URL, "Alt 7", 7, "full", fill, "50% 50%", right);
    }

    private static List<Pin> pins() {
        List<Pin> cases = new ArrayList<>();
        // the media on the left: its figure loses the id it was given, leaving two spaces
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // the image fills its column, centred without a focal point
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" style=\"object-position:50% 50%;\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // every div with the block class loses is-image-fill, a section and another class do not
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-image-fill is-image-fill\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><div class=\"wp-block-media-text is-image-fill x\"></div><section class=\"wp-block-media-text is-image-fill\"></section><div class=\"is-image-fill\"></div></div></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-image-fill-element\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" style=\"object-position:50% 50%;\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><div class=\"wp-block-media-text x is-image-fill-element\"></div><section class=\"wp-block-media-text is-image-fill\"></section><div class=\"is-image-fill\"></div></div></div>"));
        // the media on the right: the content column's anchored figure comes first and loses its id
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><figure id=\"keep-me\" class=\"wp-block-image\"><img src=\"http://example.org/i.jpg\" alt=\"\"/></figure></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><figure  class=\"wp-block-image\"><img src=\"http://example.org/i.jpg\" alt=\"\"/></figure></div><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        // the media on the right without another figure
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p>C</p></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p>C</p></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        // a media figure with another attribute: no image is written, and the generated id stays
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"background-image:url(x)\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" style=\"background-image:url(x)\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // a nested media-text in the content column, as the outer block sees it after its own render
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div></div></div>"));
        // white space after the tag name as saved, the id written before it
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure\tclass=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure \tclass=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure   class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure\nclass=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure \nclass=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure\fclass=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure \fclass=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure\rclass=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure \rclass=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // white space before the closing >, and a slash, which ends no match
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" ></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\" ><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"\n\t ></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"\n\t ><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"\u000B></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"\u000B><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" /></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" /></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"/></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"/></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // other quotes, upper case, another class, no quotes, the id after the class: no match
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class='wp-block-media-text__media'></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" class='wp-block-media-text__media'></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><FIGURE class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><FIGURE id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure CLASS=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" CLASS=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media foo\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media foo\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=wp-block-media-text__media></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" class=wp-block-media-text__media></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" id=\"old\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" id=\"wp-block-media-text__media-1\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // an id the figure had is replaced in place
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"old\" class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure\tid='old' class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure\t class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // every opener text with the id gets the image: here a figure of the content column first
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></figure></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"></figure></div>"));
        // an opener with another id gets nothing
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><figure id=\"zzz\" class=\"wp-block-media-text__media\"></figure></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><figure id=\"zzz\" class=\"wp-block-media-text__media\"></figure></div></div>"));
        // an opener text inside an HTML comment gets the image there too
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><!-- <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"> --></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><!-- <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"> --></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        cases.add(
                new Pin(
                        "<!-- <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"> --><div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><div class=\"wp-block-media-text__content\"><figure id=\"k\"></figure></div></div>",
                        true,
                        false,
                        "<!-- <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"> --><div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" style=\"s\"></figure><div class=\"wp-block-media-text__content\"><figure id=\"k\"></figure></div></div>"));
        // an opener text closing a bogus comment: the image after it is a tag of its own
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><!x <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><p>z</p></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><!x <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"><p>z</p></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><!x <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><p>z</p></div><figure class=\"wp-block-media-text__media\" style=\"s\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><!x <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"><p>z</p></div><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" style=\"s\"></figure></div>"));
        // an opener text ending a tag whose unquoted attribute value it starts in
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p title=<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">t</p></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p title=<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\">t</p></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        // no image placeholder: a later img with the class gets the image, after the first figure lost its id
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><div class=\"wp-block-media-text__content\"><img class=\"wp-block-media-text__featured_image\"></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\" style=\"s\"></figure><div class=\"wp-block-media-text__content\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><div class=\"wp-block-media-text__content\"><figure id=\"k\"><img class=\"a wp-block-media-text__featured_image b\" src=\"o\"></figure></div></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure  class=\"wp-block-media-text__media\" style=\"s\"></figure><div class=\"wp-block-media-text__content\"><figure id=\"k\"><img alt=\"Alt 7\" style=\"object-position:50% 50%;\" class=\"wp-image-7 size-full\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\"></figure></div></div>"));
        // only an img tag with the class counts; its other attributes stay in place
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><span class=\"wp-block-media-text__featured_image\">x</span></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" style=\"s\"></figure><span class=\"wp-block-media-text__featured_image\">x</span></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><img style=\"a\" alt=\"b\" class=\"wp-block-media-text__featured_image\" src=\"c\"></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure  class=\"wp-block-media-text__media\" style=\"s\"></figure><img style=\"object-position:50% 50%;\" alt=\"Alt 7\" class=\"wp-image-7 size-full\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\"></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><IMG CLASS=\"wp-block-media-text__featured_image\" ID=z></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure  class=\"wp-block-media-text__media\" style=\"s\"></figure><IMG alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" style=\"object-position:50% 50%;\" class=\"wp-image-7 size-full\" ID=z></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><img class=\"x\" class=\"wp-block-media-text__featured_image\"></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" style=\"s\"></figure><img class=\"x\" class=\"wp-block-media-text__featured_image\"></div>"));
        // an img before the first figure, a closer before it
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><img class=\"wp-block-media-text__featured_image\"><figure class=\"wp-block-media-text__media\"></figure></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><img class=\"wp-block-media-text__featured_image\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" style=\"object-position:50% 50%;\" class=\"wp-image-7 size-full\"></figure></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"></figure><figure class=\"wp-block-media-text__media\"></figure></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"></figure><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" style=\"object-position:50% 50%;\" class=\"wp-image-7 size-full\"></figure></div>"));
        // no media figure: nothing changes
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><figure id=\"k\"></figure></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><figure id=\"k\"></figure></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // a media figure only inside a script, the media on the right with a div of the class, the last figure of two,
        // a self-closing flag
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><script><figure class=\"wp-block-media-text__media\"></figure></script><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><script><figure class=\"wp-block-media-text__media\"></figure></script><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__media\"></div></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__media\"></div></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media a\"></figure><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media a\"></figure><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        cases.add(
                new Pin(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"/></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"/></figure><div class=\"wp-block-media-text__content\"><p>C</p></div></div>"));
        // empty content
        cases.add(new Pin("", false, false, ""));
        return cases;
    }

    private static List<Placed> placed() {
        List<Placed> cases = new ArrayList<>();
        // inside a script
        cases.add(
                new Placed(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><script>\"<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">\"</script></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><script>\"<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\">\"</script></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>",
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><script>\"<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">\"</script></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        // inside a textarea
        cases.add(
                new Placed(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><textarea><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></textarea></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><textarea><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"></textarea></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>",
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><textarea><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></textarea></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        // inside a title
        cases.add(
                new Placed(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><title><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></title></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><title><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"></title></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>",
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><title><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></title></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        // inside a single-quoted attribute value
        cases.add(
                new Placed(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p title='<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">'>t</p></div><figure class=\"wp-block-media-text__media\"></figure></div>",
                        true,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p title='<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\">'>t</p></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>",
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><div class=\"wp-block-media-text__content\"><p title='<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">'>t</p></div><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure></div>"));
        // inside a script after the media figure
        cases.add(
                new Placed(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><script><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></script></div></div>",
                        false,
                        false,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><script><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"></script></div></div>",
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure  class=\"wp-block-media-text__media\"><img alt=\"Alt 7\" src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" class=\"wp-image-7 size-full\"></figure><div class=\"wp-block-media-text__content\"><script><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></script></div></div>"));
        // inside an HTML comment that is never closed
        cases.add(
                new Placed(
                        "<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure class=\"wp-block-media-text__media\" style=\"s\"></figure><!-- <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></div>",
                        false,
                        true,
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" style=\"s\"></figure><!-- <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"><img class=\"wp-block-media-text__featured_image\"></div>",
                        "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill-element\"><figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\" style=\"s\"></figure><!-- <figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\"></div>"));
        return cases;
    }

    @Test
    void stepsWriteWhatWordPressWrites() {
        for (Pin pin : pins()) {
            MediaTextRenderer.Featured featured = featured(pin.right(), pin.fill());
            assertThat(MediaTextRenderer.apply(pin.content(), featured))
                    .as(pin.content())
                    .isEqualTo(pin.wordPress());
            assertThat(MediaTextRenderer.apply(pin.content(), featured, false))
                    .as(pin.content())
                    .isEqualTo(pin.wordPress());
        }
    }

    @Test
    void imageIsNeverWrittenInsideAnotherElementsTextOrAttribute() {
        for (Placed c : placed()) {
            MediaTextRenderer.Featured featured = featured(c.right(), c.fill());
            // the pattern itself finds what WordPress's finds
            assertThat(MediaTextRenderer.apply(c.content(), featured, false))
                    .as(c.content())
                    .isEqualTo(c.wordPress());
            assertThat(MediaTextRenderer.apply(c.content(), featured))
                    .as(c.content())
                    .isEqualTo(c.quarkWord());
            assertThat(c.wordPress().replace(MediaTextRenderer.PLACEHOLDER, ""))
                    .as(c.content())
                    .isEqualTo(c.quarkWord().replace(MediaTextRenderer.PLACEHOLDER, ""));
        }
    }

    @Test
    void attributesAsTheBlockWritesThem() {
        String saved =
                "<div class=\"wp-block-media-text\"><figure class=\"wp-block-media-text__media\"></figure></div>";
        // a hostile size name and alternative text stay inside their attribute values
        MediaTextRenderer.Featured hostile = new MediaTextRenderer.Featured(
                "wp-block-media-text__media-3", URL, "a\"b&c", 12, "x\" onerror=\"y", true, "10% 26%", false);
        assertThat(MediaTextRenderer.apply(saved, hostile))
                .isEqualTo("<div class=\"wp-block-media-text is-image-fill-element\"><figure "
                        + " class=\"wp-block-media-text__media\"><img alt=\"a&quot;b&amp;c\" src=\"" + URL
                        + "\" style=\"object-position:10% 26%;\""
                        + " class=\"wp-image-12 size-x&quot; onerror=&quot;y\"></figure></div>");
        // an empty size name and alternative text are written empty
        MediaTextRenderer.Featured empty =
                new MediaTextRenderer.Featured("wp-block-media-text__media-1", URL, "", 7, "", false, "50% 50%", false);
        assertThat(MediaTextRenderer.apply(saved, empty))
                .isEqualTo("<div class=\"wp-block-media-text\"><figure  class=\"wp-block-media-text__media\"><img"
                        + " alt=\"\" src=\"" + URL + "\" class=\"wp-image-7 size-\"></figure></div>");
    }

    @Test
    void hostileContentStaysBounded() {
        int count = 100_000;
        String opener = "<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">";
        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("megabyte text", "<p>" + "a".repeat(1 << 20) + "</p>");
        inputs.put("figure starts", "<figure ".repeat(count));
        inputs.put("media figures", "<figure class=\"wp-block-media-text__media\"></figure>".repeat(count));
        inputs.put("opener texts", opener.repeat(count));
        inputs.put("opener texts in scripts", ("<script>" + opener + "</script>").repeat(count / 10));
        inputs.put("opener texts in comments", ("<!-- " + opener + " -->").repeat(count / 10));
        inputs.put("white space runs", ("<figure" + " ".repeat(1000)).repeat(1000));
        inputs.put("filled divs", "<div class=\"wp-block-media-text is-image-fill\">".repeat(count));
        inputs.put("featured images", "<img class=\"wp-block-media-text__featured_image\">".repeat(count));
        inputs.put("deep nesting", "<div class=\"wp-block-media-text\">".repeat(500) + "</div>".repeat(500));
        inputs.forEach((label, content) -> {
            for (boolean right : List.of(false, true)) {
                Bounded.bounded(label, content.length(), () -> MediaTextRenderer.apply(content, featured(right, true)));
            }
        });
    }
}
