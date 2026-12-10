package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.coreblocks.deployment.LightboxTest.Lit;
import org.quarkword.coreblocks.deployment.LightboxTest.ThemeSettings;

/**
 * Galleries saved with their images, each render a request of its own, without attachments: the gallery's data-id
 * filter, its {@code galleryId} context, its unique class and gap rules, its shuffle and its lightbox navigation. The
 * values are WordPress 7.1.3's for the same markup with {@code do_blocks} on the theme named (a classic theme unless a
 * test says {@code lb}: the block-level lightbox turned on and a global gallery gap of {@code 2rem}), each in a fresh
 * process, with the uniqid values numbered. Images whose lightbox is on name ids no test stores, so they show
 * WordPress's missing-attachment state.
 */
class GalleryTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            GalleryTest.class,
            LightboxTest.class,
            ThemeSettings.class,
            CoreRenders.class,
            ImageTest.class,
            Bounded.class,
            HostileAttributesTest.class,
            ButtonTest.class,
            IconTest.class);

    static final String UPLOADS = "http://example.org/wp-content/uploads/2026/01/";

    /** The gap a gallery gets when none is set, or when the set one is refused. */
    static final String FALLBACK = "var( --wp--style--gallery-gap-default, var( --gallery-block--gutter-size,"
            + " var( --wp--style--block-gap, 0.5em ) ) )";

    /** The classes the layout support adds after the gallery's own. */
    static final String LAYOUT = " is-layout-flex wp-block-gallery-is-layout-flex";

    /** The saved gallery's figure, as the editor writes it. */
    static final String OPENER = "<figure class=\"wp-block-gallery has-nested-images columns-default is-cropped\">";

    @Inject
    BlockRendering rendering;

    @Inject
    ThemeSettings theme;

    @AfterEach
    void classic() {
        theme.use("classic");
    }

    /** The editor's image block of attachment {@code id} in a gallery, with more attribute members. */
    static String image(long id, String more) {
        return "<!-- wp:image {\"id\":" + id + ",\"sizeSlug\":\"large\",\"linkDestination\":\"none\""
                + (more.isEmpty() ? "" : "," + more) + "} --><figure class=\"wp-block-image size-large\"><img src=\""
                + UPLOADS + "a" + (id > 100 ? 7 : id) + ".jpg\" alt=\"\" class=\"wp-image-" + (id > 100 ? 7 : id)
                + "\"/></figure><!-- /wp:image -->";
    }

    /** A gallery block with the attribute object {@code attributes} ({@code ""} for none) around {@code inner}. */
    static String gallery(String attributes, String inner) {
        return "<!-- wp:gallery" + (attributes.isEmpty() ? "" : " " + attributes) + " -->" + OPENER + inner
                + "</figure><!-- /wp:gallery -->";
    }

    /** The gap rule of the request's {@code n}-th gallery. */
    static String rule(int n, String value) {
        return ".wp-block-gallery.wp-block-gallery-" + n + "{--wp--style--unstable-gallery-gap:" + value + ";}";
    }

    /** A gallery's rendered figure with the unique class of the {@code n}-th gallery. */
    static String opened(int n) {
        return "<figure class=\"wp-block-gallery has-nested-images columns-default is-cropped wp-block-gallery-" + n
                + LAYOUT + "\">";
    }

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    @Test
    void staticGalleryGetsDataIdsAndAUniqueClass() {
        Rendered two = render(gallery("{\"linkTo\":\"none\"}", image(7, "") + image(8, "")));
        assertThat(two.html())
                .isEqualTo(opened(1) + "<figure class=\"wp-block-image size-large\"><img data-id=\"7\" src=\"" + UPLOADS
                        + "a7.jpg\" alt=\"\" class=\"wp-image-7\"/></figure><figure class=\"wp-block-image size-large\">"
                        + "<img data-id=\"8\" src=\"" + UPLOADS + "a8.jpg\" alt=\"\" class=\"wp-image-8\"/></figure>"
                        + "</figure>");
        assertThat(two.supportCss()).isEqualTo(rule(1, FALLBACK));
        assertThat(two.styles()).containsExactly("wp-block-image", "wp-block-gallery");
        assertThat(two.interactivityState()).isEmpty();

        // a void gallery renders nothing and queues nothing, but takes its id and stores its rule
        Rendered empty = render("<!-- wp:gallery /-->");
        assertThat(empty.html()).isEmpty();
        assertThat(empty.supportCss()).isEqualTo(rule(1, FALLBACK));
        assertThat(empty.styles()).isEmpty();
        Rendered both = render(gallery("", "") + "<!-- wp:gallery /-->");
        assertThat(both.html()).isEqualTo(opened(1) + "</figure>");
        assertThat(both.supportCss()).isEqualTo(rule(1, FALLBACK) + rule(2, FALLBACK));
        assertThat(both.styles()).containsExactly("wp-block-gallery");
    }

    @Test
    void gapValues() {
        Map<String, String> gaps = new LinkedHashMap<>();
        gaps.put("\"var:preset|spacing|40\"", "var(--wp--preset--spacing--40)");
        gaps.put("\"0\"", "0px");
        gaps.put("\"1px;}body{x\"", FALLBACK);
        gaps.put("\"calc(1px + 2px)\"", FALLBACK);
        gaps.put("\"3px\"", "3px");
        gaps.put("{\"top\":\"1px\",\"left\":\"2em\"}", "2em");
        gaps.put("{\"top\":\"1px\"}", FALLBACK);
        gaps.put("5", FALLBACK);
        // and the forms WordPress takes apart the same way
        gaps.put("null", FALLBACK);
        gaps.put("\"\"", FALLBACK);
        gaps.put("[\"1px\",\"2px\"]", FALLBACK);
        gaps.put("{\"left\":\"0\"}", "0px");
        gaps.put("\"a/*b\"", FALLBACK);
        gaps.put("\"a\\\\b\"", FALLBACK);
        gaps.put("\"url(x)\"", FALLBACK);
        gaps.put("\"var:preset|spacing|fooBar\"", "var(--wp--preset--spacing--foo-bar)");
        gaps.put("\"xvar:preset|spacing|40|x\"", "var(--wp--preset--spacing--x)");
        gaps.put("\"var:preset|color|x\"", "var:preset|color|x");
        gaps.put("\" 0 \"", "0");
        gaps.forEach((gap, value) -> assertThat(
                        render(gallery("{\"style\":{\"spacing\":{\"blockGap\":" + gap + "}}}", image(7, "")))
                                .supportCss())
                .as(gap)
                .isEqualTo(rule(1, value)));

        // each viewport breakpoint the block sets gets a rule of its own, in its media query
        assertThat(render(gallery(
                                "{\"style\":{\"spacing\":{\"blockGap\":\"3px\"},\"@mobile\":{\"spacing\":{\"blockGap\":"
                                        + "\"1px\"}},\"@tablet\":{\"spacing\":{\"blockGap\":{\"left\":\"9px\"}}},"
                                        + "\"@desktop\":{\"spacing\":{\"blockGap\":\"5px\"}}}}",
                                ""))
                        .supportCss())
                .isEqualTo(rule(1, "3px") + "@media (width <= 480px){" + rule(1, "1px") + "}"
                        + "@media (480px < width <= 782px){" + rule(1, "9px") + "}");
        assertThat(render(gallery(
                                "{\"style\":{\"@mobile\":{\"spacing\":{\"blockGap\":5}},"
                                        + "\"@tablet\":{\"spacing\":{\"blockGap\":null}}}}",
                                ""))
                        .supportCss())
                .isEqualTo(rule(1, FALLBACK) + "@media (width <= 480px){" + rule(1, FALLBACK) + "}");

        // the theme's global gallery gap, unless the block sets one (a null one included)
        theme.use("lb");
        assertThat(render(gallery("", "")).supportCss()).isEqualTo(rule(1, "2rem"));
        assertThat(render(gallery("{\"style\":{\"spacing\":{}}}", "")).supportCss())
                .isEqualTo(rule(1, "2rem"));
        assertThat(render(gallery("{\"style\":{\"spacing\":{\"blockGap\":null}}}", ""))
                        .supportCss())
                .isEqualTo(rule(1, FALLBACK));
    }

    /** The lightbox figure of a gallery image of id {@code id}, the {@code n}-th uniqid of the render. */
    private static String litImage(int n, long id) {
        return "<figure " + LightboxTest.figureAttributes(n)
                + " class=\"wp-block-image size-large wp-lightbox-container\">"
                + "<img " + LightboxTest.DIRECTIVES + " data-id=\"" + id + "\" src=\"" + UPLOADS
                + "a7.jpg\" alt=\"\" class=\"wp-image-7\"/>" + LightboxTest.TRIGGER + "</figure>";
    }

    /** A gallery image's lightbox state, without an attachment, under the gallery {@code {uniqid:gallery}}. */
    private static String navigated(int gallery, String alt, String label, int n, int total) {
        return "{\"uploadedSrc\":false,\"lightboxSrcset\":false,\"figureClassNames\":\"wp-block-image size-large\","
                + "\"figureStyles\":null,\"imgClassNames\":\"wp-image-7\",\"imgStyles\":null,\"targetWidth\":\"none\","
                + "\"targetHeight\":\"none\",\"scaleAttr\":false,\"alt\":" + alt + ",\"galleryId\":\"{uniqid:" + gallery
                + "}\",\"customAriaLabel\":\"" + label + "\",\"navigationButtonType\":\"icon\","
                + "\"triggerButtonAriaLabel\":\"Enlarge " + n + " of " + total + "\",\"order\":" + (n - 1) + "}";
    }

    @Test
    void lightboxNavigationLabels() {
        theme.use("lb");
        long first = LightboxTest.ABSENT - 2;
        long second = LightboxTest.ABSENT - 1;
        Lit lit = LightboxTest.normalised(
                render(gallery("{\"linkTo\":\"none\"}", image(first, "") + image(second, "\"alt\":\"\""))));
        assertThat(lit.html())
                .isEqualTo("<figure data-wp-context=\"{&quot;galleryId&quot;:&quot;{uniqid:1}&quot;}\""
                        + " data-wp-interactive=\"core/gallery\" class=\"wp-block-gallery has-nested-images"
                        + " columns-default is-cropped wp-block-gallery-1" + LAYOUT + "\">" + litImage(2, first)
                        + litImage(3, second) + "</figure>");
        assertThat(lit.state())
                .isEqualTo("{\"core/image\":{\"metadata\":{\"{uniqid:2}\":"
                        + navigated(1, "\"\"", "Enlarged image 1 of 2", 1, 2) + ",\"{uniqid:3}\":"
                        + navigated(1, "\"\"", "Enlarged image 2 of 2", 2, 2) + "}}}");
        assertThat(lit.modules()).containsExactly(LightboxTest.MODULE);
        assertThat(lit.footer()).hasSize(1);

        // the saved alt follows the label when PHP reads it as not empty: "0" and a missing alt add nothing, an alt
        // without a value adds "1", a space and references as decoded
        theme.use("classic");
        String[] alts = {"alt=\"0\"", "alt=\" \"", "alt", "", "alt=\"a&amp;b &lt;i&gt;\""};
        StringBuilder images = new StringBuilder();
        for (int i = 0; i < alts.length; i++) {
            images.append("<!-- wp:image {\"id\":")
                    .append(LightboxTest.ABSENT - i)
                    .append(",\"linkDestination\":\"none\",")
                    .append(LightboxTest.ON)
                    .append("} --><figure class=\"wp-block-image\"><img src=\"http://example.org/a.jpg\" ")
                    .append(alts[i])
                    .append(" class=\"wp-image-1\"/></figure><!-- /wp:image -->");
        }
        String state =
                LightboxTest.normalised(render(gallery("", images.toString()))).state();
        assertThat(LightboxTest.json(state).findValuesAsText("customAriaLabel"))
                .containsExactly(
                        "Enlarged image 1 of 5",
                        "Enlarged image 2 of 5:  ",
                        "Enlarged image 3 of 5: 1",
                        "Enlarged image 4 of 5",
                        "Enlarged image 5 of 5: a&b <i>");
    }

    @Test
    void nestedGalleryGetsItsContextGalleryId() {
        theme.use("lb");
        long first = LightboxTest.ABSENT - 2;
        long second = LightboxTest.ABSENT - 1;
        Lit lit = LightboxTest.normalised(render("<!-- wp:group --><div class=\"wp-block-group\">"
                + gallery("{\"linkTo\":\"none\"}", image(first, "") + image(second, ""))
                + "</div><!-- /wp:group -->"));
        assertThat(lit.html())
                .isEqualTo("<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\">"
                        + "<figure data-wp-context=\"{&quot;galleryId&quot;:&quot;{uniqid:1}&quot;}\""
                        + " data-wp-interactive=\"core/gallery\" class=\"wp-block-gallery has-nested-images"
                        + " columns-default is-cropped wp-block-gallery-1" + LAYOUT + "\">" + litImage(2, first)
                        + litImage(3, second) + "</figure></div>");
        assertThat(lit.state())
                .isEqualTo("{\"core/image\":{\"metadata\":{\"{uniqid:2}\":"
                        + navigated(1, "\"\"", "Enlarged image 1 of 2", 1, 2) + ",\"{uniqid:3}\":"
                        + navigated(1, "\"\"", "Enlarged image 2 of 2", 2, 2) + "}}}");

        // a gallery in a gallery: each counts its own images, and the outer one numbers every lightbox figure in it,
        // the inner gallery's included, as WordPress does
        theme.use("classic");
        String on = LightboxTest.ON;
        Lit nested = LightboxTest.normalised(render(gallery(
                "",
                image(LightboxTest.ABSENT - 3, on)
                        + gallery("", image(LightboxTest.ABSENT - 2, on) + image(LightboxTest.ABSENT - 1, on))
                        + image(LightboxTest.ABSENT, on))));
        assertThat(nested.html()).contains("wp-block-gallery-2" + LAYOUT, "wp-block-gallery-1" + LAYOUT);
        assertThat(LightboxTest.json(nested.state()).findValuesAsText("customAriaLabel"))
                .containsExactly(
                        "Enlarged image 1 of 2",
                        "Enlarged image 2 of 2",
                        "Enlarged image 3 of 2",
                        "Enlarged image 4 of 2");
        assertThat(LightboxTest.json(nested.state()).findValuesAsText("galleryId"))
                .containsExactly("{uniqid:1}", "{uniqid:3}", "{uniqid:3}", "{uniqid:1}");
    }

    @Test
    void rawStringIdBackCompat() {
        Rendered saved = render(gallery(
                "",
                image(7, "\"data-id\":\"x\\\"y\"")
                        + "<!-- wp:image {\"id\":\"8\"} --><figure class=\"wp-block-image\"><img src=\"http://example.org/b.jpg\""
                        + " class=\"wp-image-8\"/></figure><!-- /wp:image -->"));
        assertThat(saved.html())
                .isEqualTo(
                        opened(1) + "<figure class=\"wp-block-image size-large\"><img data-id=\"x&quot;y\" src=\""
                                + UPLOADS
                                + "a7.jpg\" alt=\"\" class=\"wp-image-7\"/></figure><figure class=\"wp-block-image\">"
                                + "<img data-id=\"8\" src=\"http://example.org/b.jpg\" class=\"wp-image-8\"/></figure></figure>");

        // every saved id but null gives the data-id, escaped once by the filter and once by the image
        Map<String, String> ids = new LinkedHashMap<>();
        ids.put("8.5", "8.5");
        ids.put("true", "1");
        ids.put("false", "");
        ids.put("0", "0");
        ids.put("\"\"", "");
        ids.put("\"a&b<\\\"x\"", "a&amp;amp;b&amp;lt;&amp;quot;x");
        ids.put("\"a&amp;b\"", "a&amp;amp;b");
        ids.put("8,\"data-id\":null", "8");
        ids.put("8,\"data-id\":\"9\"", "9");
        String img =
                "<figure class=\"wp-block-image\"><img src=\"http://example.org/b.jpg\" class=\"wp-image-8\"/></figure>";
        ids.forEach((id, dataId) -> assertThat(
                        render(gallery("", "<!-- wp:image {\"id\":" + id + "} -->" + img + "<!-- /wp:image -->"))
                                .html())
                .as(id)
                .contains("<img data-id=\"" + dataId + "\" src="));
        assertThat(render(gallery("", "<!-- wp:image {\"id\":null} -->" + img + "<!-- /wp:image -->"))
                        .html())
                .contains("<img src=");
        // a list or an object is converted as PHP converts it, with a warning
        assertThat(render(gallery("", "<!-- wp:image {\"id\":[1]} -->" + img + "<!-- /wp:image -->"))
                        .html())
                .contains("<img data-id=\"Array\" src=");
        // only images directly inside the gallery
        assertThat(render(gallery(
                                "",
                                "<!-- wp:group --><div><!-- wp:image {\"id\":5} -->" + img
                                        + "<!-- /wp:image --></div><!-- /wp:group -->"))
                        .html())
                .doesNotContain("data-id");
        assertThat(render("<!-- wp:image {\"id\":5} -->" + img + "<!-- /wp:image -->")
                        .html())
                .doesNotContain("data-id");
    }

    @Test
    void randomOrderShufflesInPlace() {
        // the figures whose opening tag holds the word wp-block-image move, each through the first </figure> after
        // it; the text between them, and the other figures, stay where they are
        String content =
                "<div>A<figure class=\"wp-block-imagex\">1</figure>B<figure class=\"xwp-block-image\">2</figure>"
                        + "C<figure class=\"wp-block-image-y\">3</figure>D<figure class=\"wp-block-image\">4\n5</figure>"
                        + "E<figure class=\"wp-block-image\"\n>6</figure>F<figure\n class=\"wp-block-image\">7</figure>"
                        + "G<figures class=\"wp-block-image\">8</figure>H<figure class=\"wp-block-image_z\">9</figure>"
                        + "I<FIGURE class=\"wp-block-image\">10</FIGURE>J</div>";
        List<String> moving = List.of(
                "<figure class=\"wp-block-image-y\">3</figure>",
                "<figure class=\"wp-block-image\">4\n5</figure>",
                "<figure class=\"wp-block-image\"\n>6</figure>",
                "<figure\n class=\"wp-block-image\">7</figure>",
                "<figures class=\"wp-block-image\">8</figure>");
        String markup = "<!-- wp:gallery {\"randomOrder\":true} -->" + content + "<!-- /wp:gallery -->";
        Set<String> orders = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            String html = render(markup).html();
            String expectedStart =
                    "<div class=\"wp-block-gallery-1" + LAYOUT + "\">A<figure class=\"wp-block-imagex\">1"
                            + "</figure>B<figure class=\"xwp-block-image\">2</figure>C";
            assertThat(html).startsWith(expectedStart);
            String rest = html.substring(expectedStart.length());
            StringBuilder order = new StringBuilder();
            for (String separator : List.of(
                    "D",
                    "E",
                    "F",
                    "G",
                    "H<figure class=\"wp-block-image_z\">9</figure>I"
                            + "<FIGURE class=\"wp-block-image\">10</FIGURE>J</div>")) {
                String at = rest;
                String figure = moving.stream()
                        .filter(at::startsWith)
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("no image figure at " + at + " in " + html));
                order.append(moving.indexOf(figure));
                assertThat(rest.substring(figure.length())).startsWith(separator);
                rest = rest.substring(figure.length() + separator.length());
            }
            assertThat(rest).isEmpty();
            assertThat(order.chars().distinct().count()).isEqualTo(5);
            orders.add(order.toString());
        }
        assertThat(orders).hasSizeGreaterThan(1);
        // without randomOrder nothing moves
        assertThat(render("<!-- wp:gallery -->" + content + "<!-- /wp:gallery -->")
                        .html())
                .isEqualTo(content.replace("<div>", "<div class=\"wp-block-gallery-1" + LAYOUT + "\">"));
    }
}
