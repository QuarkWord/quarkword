package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.gen.Properties;

class BlockIdRemapTest {

    /** The fixture's ids: 10 was taken on the new site and became 12; the others kept their ids. */
    static final IdMapping FIXTURE = mapping(Map.of(10L, 12L, 20L, 20L, 113L, 113L, 104L, 104L), Map.of());

    static IdMapping mapping(Map<Long, Long> posts, Map<Long, Long> terms) {
        return new IdMapping() {
            @Override
            public OptionalLong post(long oldId) {
                Long id = posts.get(oldId);
                return id == null ? OptionalLong.empty() : OptionalLong.of(id);
            }

            @Override
            public OptionalLong term(long oldId) {
                Long id = terms.get(oldId);
                return id == null ? OptionalLong.empty() : OptionalLong.of(id);
            }
        };
    }

    static final IdMapping IDS = mapping(Map.of(10L, 12L, 11L, 31L, 7L, 70L), Map.of(10L, 900L, 5L, 50L));

    @Test
    void fixturePost100() {
        String in = BaseUrlRewriterTest.post100();
        String expected = in.replace(
                        "<!-- wp:image {\"id\":10,\"sizeSlug\":\"medium\",",
                        "<!-- wp:image {\"id\":12,\"sizeSlug\":\"medium\",")
                .replace("class=\"wp-image-10\"", "class=\"wp-image-12\"")
                .replace("[gallery ids=\"10,20\"]", "[gallery ids=\"12,20\"]");
        assertThat(expected).isNotEqualTo(in);
        String out = BlockIdRemap.remap(in, FIXTURE);
        assertThat(out).isEqualTo(expected);
        assertThat(out).contains("<!-- wp:block {\"ref\":113} /-->");
    }

    @Test
    void eachRuledAttribute() {
        assertRemap("<!-- wp:image {\"id\":10} /-->", "<!-- wp:image {\"id\":12} /-->");
        assertRemap("<!-- wp:cover {\"url\":\"x\",\"id\":10} /-->", "<!-- wp:cover {\"url\":\"x\",\"id\":12} /-->");
        assertRemap("<!-- wp:file {\"id\":10} /-->", "<!-- wp:file {\"id\":12} /-->");
        assertRemap("<!-- wp:video {\"id\":10} /-->", "<!-- wp:video {\"id\":12} /-->");
        assertRemap("<!-- wp:audio {\"id\":10} /-->", "<!-- wp:audio {\"id\":12} /-->");
        assertRemap(
                "<!-- wp:media-text {\"mediaId\":10,\"id\":10} /-->",
                "<!-- wp:media-text {\"mediaId\":12,\"id\":10} /-->");
        assertRemap("<!-- wp:block {\"ref\":11} /-->", "<!-- wp:block {\"ref\":31} /-->");
        assertRemap("<!-- wp:navigation {\"ref\":11} /-->", "<!-- wp:navigation {\"ref\":31} /-->");
        assertRemap(
                "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":3,\"include\":[10,99],\"exclude\":[10]}} /-->",
                "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":3,\"include\":[12,99],\"exclude\":[12]}} /-->");
        assertRemap(
                "<!-- wp:navigation-link {\"id\":10,\"kind\":\"post-type\"} /-->",
                "<!-- wp:navigation-link {\"id\":12,\"kind\":\"post-type\"} /-->");
        assertRemap(
                "<!-- wp:navigation-link {\"id\":10,\"kind\":\"taxonomy\"} /-->",
                "<!-- wp:navigation-link {\"id\":900,\"kind\":\"taxonomy\"} /-->");
        assertRemap(
                "<!-- wp:navigation-submenu {\"kind\":\"taxonomy\",\"id\":5} /-->",
                "<!-- wp:navigation-submenu {\"kind\":\"taxonomy\",\"id\":50} /-->");
        assertRemap(
                "<!-- wp:navigation-link {\"id\":10,\"kind\":\"custom\"} /-->",
                "<!-- wp:navigation-link {\"id\":10,\"kind\":\"custom\"} /-->");
        assertRemap("<!-- wp:navigation-link {\"id\":10} /-->", "<!-- wp:navigation-link {\"id\":10} /-->");
        // a gallery with its ids, inner images with data-id and wp-image classes
        assertRemap(
                "<!-- wp:gallery {\"ids\":[10,11,99],\"linkTo\":\"none\"} -->\n<figure class=\"wp-block-gallery\">"
                        + "<!-- wp:image {\"id\":10} -->\n<figure class=\"wp-block-image\"><img src=\"a.png\" alt=\"\" "
                        + "data-id=\"10\" class=\"wp-image-10\"/></figure>\n<!-- /wp:image --></figure>\n"
                        + "<!-- /wp:gallery -->",
                "<!-- wp:gallery {\"ids\":[12,31,99],\"linkTo\":\"none\"} -->\n<figure class=\"wp-block-gallery\">"
                        + "<!-- wp:image {\"id\":12} -->\n<figure class=\"wp-block-image\"><img src=\"a.png\" alt=\"\" "
                        + "data-id=\"12\" class=\"wp-image-12\"/></figure>\n<!-- /wp:image --></figure>\n"
                        + "<!-- /wp:gallery -->");
        // the explicit core namespace is the same block
        assertRemap("<!-- wp:core/image {\"id\":10} /-->", "<!-- wp:image {\"id\":12} /-->");
    }

    @Test
    void unmappedAndUnruledIdsStay() {
        assertUnchanged("<!-- wp:image {\"id\":99} /-->");
        assertUnchanged("<!-- wp:paragraph {\"id\":10} /-->");
        assertUnchanged("<!-- wp:acme/image {\"id\":10} /-->");
        assertUnchanged("<!-- wp:image {\"id\":\"ten\"} /-->");
        assertUnchanged("<!-- wp:image {\"id\":10.5} /-->");
        assertUnchanged("<!-- wp:image {\"style\":{\"id\":10}} /-->");
        assertUnchanged("<!-- wp:query {\"query\":{\"include\":\"10,11\",\"parents\":[10]}} /-->");
        assertUnchanged("<img class=\"wp-image-99 wp-image-x wp-image-10a\"><div data-id=\"10\"></div>");
        // one id is a number or a digit string, never a list; a list of ids is an array, never one value
        assertUnchanged("<!-- wp:image {\"id\":[10]} /-->");
        assertUnchanged("<!-- wp:gallery {\"ids\":10} /-->");
        assertUnchanged("<!-- wp:query {\"query\":{\"include\":\"10\",\"exclude\":10}} /-->");
    }

    @Test
    void imageClassesAreRemappedOnImagesOnly() {
        assertUnchanged("<p class=\"wp-image-10\">x</p><div class=\"wp-image-10\"></div>");
        assertUnchanged("<figure class=\"wp-block-image wp-image-10\"><a class=\"wp-image-10\">x</a></figure>");
        assertRemap(
                "<figure class=\"wp-image-10\"><img class=\"wp-image-10\"></figure>",
                "<figure class=\"wp-image-10\"><img class=\"wp-image-12\"></figure>");
    }

    @Test
    void dataIdIsRemappedInGalleriesOnly() {
        // outside a gallery: a bare image, a third-party block, an image block on its own
        assertUnchanged("<img data-id=\"10\">");
        assertUnchanged("<!-- wp:acme/slider --><img data-id=\"10\"><!-- /wp:acme/slider -->");
        assertUnchanged("<!-- wp:image --><figure><img data-id=\"10\"/></figure><!-- /wp:image -->");
        // a gallery saved with its images in its own markup
        assertRemap(
                "<!-- wp:gallery {\"ids\":[10,7]} --><ul><li><img src=\"a\" data-id=\"10\"/></li>"
                        + "<li><IMG DATA-ID=\"7\"></li><li><span data-id=\"10\"></span></li></ul><!-- /wp:gallery -->",
                "<!-- wp:gallery {\"ids\":[12,70]} --><ul><li><img src=\"a\" data-id=\"12\"/></li>"
                        + "<li><IMG data-id=\"70\"></li><li><span data-id=\"10\"></span></li></ul><!-- /wp:gallery -->");
        // a gallery of image blocks: its own images, but not what lies in another block inside it
        assertRemap(
                "<!-- wp:gallery --><figure><!-- wp:image --><img data-id=\"10\"><!-- /wp:image -->"
                        + "<!-- wp:group --><img data-id=\"10\"><!-- /wp:group --></figure><!-- /wp:gallery -->",
                "<!-- wp:gallery --><figure><!-- wp:image --><img data-id=\"12\"><!-- /wp:image -->"
                        + "<!-- wp:group --><img data-id=\"10\"><!-- /wp:group --></figure><!-- /wp:gallery -->");
        // only the upper-case spelling in the post: it is still found
        assertRemap(
                "<!-- wp:gallery --><IMG DATA-ID='10'><!-- /wp:gallery -->",
                "<!-- wp:gallery --><IMG data-id=\"12\"><!-- /wp:gallery -->");
        // a gallery still open at the end of the post
        assertRemap(
                "<p>a</p><!-- wp:gallery {\"columns\":2} --><img data-id=\"10\"><!-- wp:image --><img data-id=\"7\">"
                        + "<!-- /wp:image -->",
                "<p>a</p><!-- wp:gallery {\"columns\":2} --><img data-id=\"12\"><!-- wp:image --><img data-id=\"70\">"
                        + "<!-- /wp:image -->");
        // a gallery whose markup changes is written again: its attribute text is kept, its delimiters are canonical
        assertRemap(
                "<!--  wp:gallery   {\"columns\" : 2}  --><img data-id=\"10\"><!--   /wp:gallery   -->",
                "<!-- wp:gallery {\"columns\" : 2} --><img data-id=\"12\"><!-- /wp:gallery -->");
        assertUnchanged("<!--  wp:gallery   {\"columns\" : 2}  --><img data-id=\"99\"><!--   /wp:gallery   -->");
    }

    @Test
    void navigationLinksWithoutAKindAreLeft() {
        assertUnchanged("<!-- wp:navigation-link {\"id\":10,\"type\":\"page\",\"url\":\"/a\"} /-->");
        assertUnchanged("<!-- wp:navigation-link {\"id\":10,\"type\":\"category\"} /-->");
        assertUnchanged("<!-- wp:navigation-submenu {\"id\":10,\"kind\":7} /-->");
    }

    @Test
    void idsWrittenAsStringsStayStrings() {
        assertRemap(
                "<!-- wp:gallery {\"ids\":[\"10\",\"7\",\"x\"]} /-->",
                "<!-- wp:gallery {\"ids\":[\"12\",\"70\",\"x\"]} /-->");
        assertRemap("<!-- wp:image {\"id\":\"10\"} /-->", "<!-- wp:image {\"id\":\"12\"} /-->");
    }

    @Test
    void classesKeepTheirOrderAndSpacing() {
        assertRemap(
                "<img class=\"alignleft  wp-image-10\tsize-full wp-image-7\" src=\"x\">",
                "<img class=\"alignleft  wp-image-12\tsize-full wp-image-70\" src=\"x\">");
        assertRemap("<IMG CLASS=\"wp-image-10\" DATA-ID=\"7\">", "<IMG class=\"wp-image-12\" DATA-ID=\"7\">");
    }

    @Test
    void galleryShortcodes() {
        assertRemap("[gallery ids=\"10,11, 7 ,x\"]", "[gallery ids=\"12,31, 70 ,x\"]");
        assertRemap(
                "[gallery columns=\"2\" ids='10,7' link=\"file\"]",
                "[gallery columns=\"2\" ids='12,70' link=\"file\"]");
        assertRemap("[gallery IDS=10,7]", "[gallery IDS=12,70]");
        assertRemap("[gallery ids=\"10\" /]", "[gallery ids=\"12\" /]");
        assertRemap("<p>[gallery ids=\"1\" ids=\"10\"]</p>", "<p>[gallery ids=\"1\" ids=\"12\"]</p>");
        // ids, include, exclude and id are all post ids; other attributes are not
        assertRemap(
                "[gallery include=\"10,7\" exclude='11' id=10 columns=\"10\" order=\"10\"]",
                "[gallery include=\"12,70\" exclude='31' id=12 columns=\"10\" order=\"10\"]");
        assertRemap("[gallery Include=\"10\"] [gallery ID=\"7\"]", "[gallery Include=\"12\"] [gallery ID=\"70\"]");
        // of an attribute written twice the last one counts
        assertRemap("[gallery id=\"10\" ids=\"10\" id=\"7\"]", "[gallery id=\"10\" ids=\"12\" id=\"70\"]");
        assertUnchanged("[gallery link=\"10\" size=\"10\" itemtag=\"10\"]");
        assertUnchanged("[[gallery ids=\"10\"]]");
        assertUnchanged("[galleryx ids=\"10\"]");
        assertUnchanged("[gallery ids=\"10]");
        assertUnchanged("<a title=\"[gallery ids=&quot;10&quot;]\">x</a>");
        assertUnchanged("<!-- wp:shortcode -->[gallery ids=\"99\"]<!-- /wp:shortcode -->");
        assertRemap(
                "<!-- wp:shortcode -->\n[gallery ids=\"10\"]\n<!-- /wp:shortcode -->",
                "<!-- wp:shortcode -->\n[gallery ids=\"12\"]\n<!-- /wp:shortcode -->");
    }

    @Test
    void recoveredCopyIsLeftAlone() {
        // blocks inside a block left open inside the last open block are raw text to the parser
        assertUnchanged("<!-- wp:group --><!-- wp:quote -->q<!-- wp:image {\"id\":10} /-->");
        // malformed delimiters are text
        assertUnchanged("<!-- wp:image {\"id\":10 /--><!-- wp:image {\"id\":10,} /-->");
        // a block open at the end keeps its opener and content, and gets no closer
        assertRemap(
                "<!-- wp:image {\"id\":10} --><p>x</p><!-- wp:block {\"ref\":11} /-->",
                "<!-- wp:image {\"id\":12} --><p>x</p><!-- wp:block {\"ref\":31} /-->");
    }

    @Test
    void untouchedBlocksKeepTheirBytes() {
        String in = "<!-- wp:group   {\"layout\" : {\"type\":\"flex\"}} -->\n<div>"
                + "<!-- wp:image {\"id\":10,\"alt\":\"é <b>\"} /-->\n</div>\n<!--  /wp:group  -->";
        assertThat(BlockIdRemap.remap(in, IDS))
                .isEqualTo("<!-- wp:group   {\"layout\" : {\"type\":\"flex\"}} -->\n<div>"
                        + "<!-- wp:image {\"id\":12,\"alt\":\"é \\u003cb\\u003e\"} /-->\n</div>\n"
                        + "<!--  /wp:group  -->");
    }

    /** With every id mapped to itself, any markup comes back byte for byte. */
    @Test
    void identityMappingKeepsEveryByte() {
        IdMapping same = new IdMapping() {
            @Override
            public OptionalLong post(long oldId) {
                return OptionalLong.of(oldId);
            }

            @Override
            public OptionalLong term(long oldId) {
                return OptionalLong.of(oldId);
            }
        };
        Gen<String> piece = Gens.elements(
                "<!-- wp:image {\"id\":10} /-->",
                "<!-- wp:gallery {\"ids\":[1,2]} -->",
                "<!-- /wp:gallery -->",
                "<!-- wp:group -->",
                "<!-- /wp:group -->",
                "<!-- /wp:columns -->",
                "<!-- wp:block {\"ref\":3}",
                " /-->",
                "-->",
                "<img class=\"wp-image-4\" data-id=\"4\">",
                "[gallery include=\"1\" id=2]",
                "[gallery ids=\"1,2\"]",
                "[gallery",
                "[[gallery]]",
                "<p>",
                "</p>",
                "&amp;",
                "é",
                " ",
                "\n",
                "x",
                "<",
                "\"",
                "{",
                "}");
        Gen<String> markup = Gens.lists(piece, 0, 40).map(list -> String.join("", list));
        Properties.check(
                "identity id map keeps bytes",
                2000,
                markup,
                html -> assertThat(BlockIdRemap.remap(html, same)).isEqualTo(html));
    }

    private static void assertRemap(String in, String expected) {
        assertThat(BlockIdRemap.remap(in, IDS)).as(in).isEqualTo(expected);
    }

    private static void assertUnchanged(String in) {
        assertThat(BlockIdRemap.remap(in, IDS)).as(in).isEqualTo(in);
    }
}
