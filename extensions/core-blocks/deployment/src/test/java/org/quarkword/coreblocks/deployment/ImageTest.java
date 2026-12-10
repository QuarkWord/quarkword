package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The image block without the lightbox, each render a request of its own in a classic theme. The values are WordPress
 * 7.1.3's for the same markup with {@code do_blocks}, each in a fresh process, except where a test says QuarkWord
 * differs.
 */
class ImageTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(ImageTest.class, CoreRenders.class);

    static final String SRC = "http://example.org/wp-content/uploads/2026/01/a7.jpg";

    /** The saved image of attachment 7, as the editor writes it. */
    static final String IMG = "<img src=\"" + SRC + "\" alt=\"\" class=\"wp-image-7\"/>";

    static final String PLAIN = "<figure class=\"wp-block-image size-large\">" + IMG + "</figure>";

    static final String EMPTY_CAPTION = "<figcaption class=\"wp-element-caption\"></figcaption>";

    static final String BINDING = "\"metadata\":{\"bindings\":{\"id\":{\"source\":\"core/post-meta\"}}}";

    @Inject
    BlockRendering rendering;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    private String html(String markup) {
        return render(markup).html();
    }

    /** An image block with the attribute members {@code members} (JSON without braces) around {@code inner}. */
    static String image(String members, String inner) {
        return "<!-- wp:image {" + members + "} -->" + inner + "<!-- /wp:image -->";
    }

    /** The editor's image block of attachment 7 with {@code more} attribute members, {@code extra} after the img. */
    static String saved(String more, String extra) {
        return image(
                "\"id\":7,\"sizeSlug\":\"large\",\"linkDestination\":\"none\"" + (more.isEmpty() ? "" : "," + more),
                "<figure class=\"wp-block-image size-large\">" + IMG + extra + "</figure>");
    }

    /** An image block with {@code members} around a figure holding {@code img} and {@code extra}. */
    static String figure(String members, String img, String extra) {
        return image(members, "<figure class=\"wp-block-image\">" + img + extra + "</figure>");
    }

    @Test
    void noImgOrNoSrcRendersNothing() {
        Rendered plain = render(saved("", ""));
        assertThat(plain.html()).isEqualTo(PLAIN);
        assertThat(plain.styles()).containsExactly("wp-block-image");
        assertThat(plain.scriptModules()).isEmpty();

        Map<String, String> nothing = new LinkedHashMap<>();
        nothing.put("no img", image("\"id\":7", "<figure class=\"wp-block-image\"></figure>"));
        nothing.put("no src", image("\"id\":7", "<figure class=\"wp-block-image\"><img alt=\"x\"/></figure>"));
        nothing.put(
                "empty src", image("\"id\":7", "<figure class=\"wp-block-image\"><img src=\"\" alt=\"x\"/></figure>"));
        nothing.put("an escaped img in text", image("", "<figure class=\"wp-block-image\">&lt;img src=x&gt;</figure>"));
        nothing.put("src 0", figure("\"id\":7", "<img src=\"0\" alt=\"x\"/>", ""));
        nothing.put("src 0 as a reference", figure("", "<img src=\"&#48;\">", ""));
        nothing.put("an img in a comment", figure("", "<!-- <img src=x> -->", ""));
        nothing.put("the first img without src", figure("", "<img alt=a><img src=\"x\">", ""));
        nothing.put("an img in a script", figure("", "<script>\"<img src=x>\"</script>", ""));
        nothing.put("an img in a textarea", figure("", "<textarea><img src=x></textarea>", ""));
        nothing.put("void", "<!-- wp:image /-->");
        nothing.forEach((label, markup) -> {
            Rendered rendered = render(markup);
            assertThat(rendered.html()).as(label).isEmpty();
            // an empty render queues nothing
            assertThat(rendered.styles()).as(label).isEmpty();
        });

        // a src without a value, a space and an upper-case tag all count
        assertThat(html(figure("\"id\":7", "<img src alt=\"x\"/>", "")))
                .isEqualTo("<figure class=\"wp-block-image\"><img src alt=\"x\"/></figure>");
        assertThat(html(figure("\"id\":7", "<img src=\" \" alt=\"x\"/>", "")))
                .isEqualTo("<figure class=\"wp-block-image\"><img src=\" \" alt=\"x\"/></figure>");
        assertThat(html(figure("", "<IMG SRC=\"x\">", "")))
                .isEqualTo("<figure class=\"wp-block-image\"><IMG SRC=\"x\"></figure>");
        assertThat(html(figure("", "<imgx src=\"y\"><img src=\"x\">", "")))
                .isEqualTo("<figure class=\"wp-block-image\"><imgx src=\"y\"><img src=\"x\"></figure>");
    }

    @Test
    void emptyFigcaptionIsCut() {
        assertThat(html(saved("", EMPTY_CAPTION))).isEqualTo(PLAIN);
        assertThat(html(saved("", "<figcaption class=\"wp-element-caption\"><!-- c --></figcaption>")))
                .isEqualTo(PLAIN);
        assertThat(html(saved("\"caption\":\"x\"", EMPTY_CAPTION)))
                .isEqualTo("<figure class=\"wp-block-image size-large\">" + IMG + EMPTY_CAPTION + "</figure>");
        assertThat(html(saved("", "<figcaption class=\"wp-element-caption\">Hi</figcaption>")))
                .isEqualTo("<figure class=\"wp-block-image size-large\">" + IMG
                        + "<figcaption class=\"wp-element-caption\">Hi</figcaption></figure>");
    }

    @Test
    void figcaptionHoldingOnlyCommentsIsCut() {
        String img = "<img src=\"x\"/>";
        String cut = "<figure class=\"wp-block-image\">" + img + "</figure>";
        // comments of every kind the tag processor reads as one: the next figcaption after the img goes
        for (String caption : new String[] {
            "<figcaption><!-- a --><!-- b --></figcaption>",
            "<figcaption><!----></figcaption>",
            "<figcaption><![CDATA[x]]></figcaption>",
            "<figcaption><!x></figcaption>",
            "<figcaption><!--></figcaption>",
            "<figcaption><!--a--!></figcaption>",
            "<figcaption><? ?></figcaption>",
            "<figcaption><?xml version=\"1.0\"?></figcaption>",
            "<figcaption><?a:b?></figcaption>",
            "<FIGCAPTION></FIGCAPTION>",
            "<figcaption></figcaption >",
            "<figcaption></figcaption/>",
            "<figcaption/></figcaption>",
            "<figcaption class=\"x\" data-a=\"b\"></figcaption>"
        }) {
            assertThat(html(figure("", img, caption))).as(caption).isEqualTo(cut);
        }
        // text, a tag, a processing instruction, a doctype, a funky comment or a missing closer keeps it
        for (String caption : new String[] {
            "<figcaption> </figcaption>",
            "<figcaption>&nbsp;</figcaption>",
            "<figcaption><br></figcaption>",
            "<figcaption><span></span></figcaption>",
            "<figcaption></span></figcaption>",
            "<figcaption><?x ?></figcaption>",
            "<figcaption><?xmlx?></figcaption>",
            "<figcaption><!DOCTYPE html></figcaption>",
            "<figcaption></ x></figcaption>",
            "<figcaption></></figcaption>",
            "<figcaption><!-- c --> </figcaption>",
            "<figcaption><!-- c --><?x ?></figcaption>",
            "<figcaption><figcaption></figcaption></figcaption>",
            "<figcaption/>x</figcaption>",
            "<figcaption>",
            "<figcaption><!-- c -->",
            "<figcaption><!-- a -- ></figcaption>"
        }) {
            assertThat(html(figure("", img, caption)))
                    .as(caption)
                    .isEqualTo("<figure class=\"wp-block-image\">" + img + caption + "</figure>");
        }
        // only the first figcaption after the img counts, wherever it is
        assertThat(html(figure("", img, "<figcaption>a</figcaption><figcaption></figcaption>")))
                .isEqualTo("<figure class=\"wp-block-image\">" + img
                        + "<figcaption>a</figcaption><figcaption></figcaption></figure>");
        assertThat(html(figure("", img, "<figcaption></figcaption><figcaption></figcaption>")))
                .isEqualTo("<figure class=\"wp-block-image\">" + img + "<figcaption></figcaption></figure>");
        assertThat(html(figure("", img, "<p></p><figcaption></figcaption>tail")))
                .isEqualTo("<figure class=\"wp-block-image\">" + img + "<p></p>tail</figure>");
        assertThat(html(figure("", img, "<figcaption></figcaption></figure><figcaption></figcaption>")))
                .isEqualTo("<figure class=\"wp-block-image\">" + img + "</figure><figcaption></figcaption></figure>");
        assertThat(html(figure("", "<figcaption></figcaption>" + img, "")))
                .isEqualTo("<figure class=\"wp-block-image\"><figcaption></figcaption>" + img + "</figure>");
        assertThat(html(figure("", "<a href=\"y\">" + img + "</a>", "<figcaption></figcaption>")))
                .isEqualTo("<figure class=\"wp-block-image\"><a href=\"y\">" + img + "</a></figure>");
    }

    @Test
    void captionAttributeEmptyAsPhpReadsIt() {
        String img = "<img src=\"x\"/>";
        String cut = "<figure class=\"wp-block-image\">" + img + "</figure>";
        String kept = "<figure class=\"wp-block-image\">" + img + "<figcaption></figcaption></figure>";
        for (String empty : new String[] {"\"\"", "\"0\"", "0", "0.0", "false", "null", "[]", "{}"}) {
            assertThat(html(figure("\"caption\":" + empty, img, "<figcaption></figcaption>")))
                    .as(empty)
                    .isEqualTo(cut);
        }
        for (String set : new String[] {"\" \"", "\"a\"", "\"0.0\"", "true", "[0]"}) {
            assertThat(html(figure("\"caption\":" + set, img, "<figcaption></figcaption>")))
                    .as(set)
                    .isEqualTo(kept);
        }
    }

    @Test
    void bindingRewritesTheImageClass() {
        assertThat(html(saved(
                        "\"id\":8,\"metadata\":{\"bindings\":{\"id\":{\"source\":\"core/post-meta\","
                                + "\"args\":{\"key\":\"x\"}}}}",
                        "")))
                .isEqualTo("<figure class=\"wp-block-image size-large\"><img src=\"" + SRC
                        + "\" alt=\"\" class=\"wp-image-8\"/></figure>");
    }

    @Test
    void bindingsAsPhpReadsThem() {
        String seven = "<img src=\"x\" class=\"wp-image-7\"/>";
        Map<String, String> classes = new LinkedHashMap<>();
        // every wp-image-<digits> is rewritten, wherever it is in the class; one without digits stays
        classes.put(
                "\"id\":8," + BINDING + "|<img src=\"x\" class=\"foo wp-image-7 bar wp-image-12 wp-image-\"/>",
                "foo wp-image-8 bar wp-image-8 wp-image-");
        classes.put("\"id\":8," + BINDING + "|<img src=\"x\" class=\"wp-image-7x\"/>", "wp-image-8x");
        // a class that holds the text wp-image-<id> anywhere is left alone
        classes.put("\"id\":8," + BINDING + "|<img src=\"x\" class=\"wp-image-80\"/>", "wp-image-80");
        classes.put(
                "\"id\":8," + BINDING + "|<img src=\"x\" class=\"wp-image-7 wp-image-8\"/>", "wp-image-7 wp-image-8");
        // upper case and other digits do not match, but the class is written back decoded
        classes.put("\"id\":8," + BINDING + "|<img src=\"x\" class=\"WP-IMAGE-7 a&#x41;\"/>", "WP-IMAGE-7 aA");
        classes.put("\"id\":8," + BINDING + "|<img src=\"x\" class=\"a&#x41; wp-image-7\"/>", "aA wp-image-8");
        classes.put("\"id\":8," + BINDING + "|<img src=\"x\" class=\"wp-image-٣\"/>", "wp-image-٣");
        // the id in PHP's string form: a float, an exponent, a numeric text as saved, zero and below
        classes.put("\"id\":\"8\"," + BINDING + "|" + seven, "wp-image-8");
        classes.put("\"id\":8.5," + BINDING + "|" + seven, "wp-image-8.5");
        classes.put("\"id\":1e3," + BINDING + "|" + seven, "wp-image-1000");
        classes.put("\"id\":1.0," + BINDING + "|" + seven, "wp-image-1");
        classes.put("\"id\":-0.0," + BINDING + "|" + seven, "wp-image--0");
        classes.put("\"id\":0," + BINDING + "|" + seven, "wp-image-0");
        classes.put("\"id\":-3," + BINDING + "|" + seven, "wp-image--3");
        classes.put("\"id\":\" 8\"," + BINDING + "|" + seven, "wp-image- 8");
        classes.put("\"id\":\"8 \"," + BINDING + "|" + seven, "wp-image-8 ");
        classes.put("\"id\":\"1e3\"," + BINDING + "|" + seven, "wp-image-1e3");
        classes.put("\"id\":9223372036854775807," + BINDING + "|" + seven, "wp-image-9223372036854775807");
        classes.put("\"id\":9223372036854775808," + BINDING + "|" + seven, "wp-image-9.2233720368548E+18");
        // any set binding counts, false and "x" among them; null, a text binding list or a text metadata does not
        classes.put("\"id\":8,\"metadata\":{\"bindings\":{\"id\":\"x\"}}|" + seven, "wp-image-8");
        classes.put("\"id\":8,\"metadata\":{\"bindings\":{\"id\":false}}|" + seven, "wp-image-8");
        classes.put("\"id\":8,\"metadata\":{\"bindings\":{\"id\":null}}|" + seven, "wp-image-7");
        classes.put("\"id\":8,\"metadata\":{\"bindings\":\"x\"}|" + seven, "wp-image-7");
        classes.put("\"id\":8,\"metadata\":\"x\"|" + seven, "wp-image-7");
        classes.put("\"metadata\":{\"bindings\":{\"id\":{}}}|" + seven, "wp-image-7");
        // an id the number schema rejects is no id
        for (String rejected :
                new String[] {"true", "false", "null", "[]", "[8]", "\"abc\"", "\"0x1A\"", "{\"0\":1}"}) {
            classes.put("\"id\":" + rejected + "," + BINDING + "|" + seven, "wp-image-7");
        }
        classes.forEach((input, expected) -> {
            int bar = input.indexOf('|');
            String out = html(figure(input.substring(0, bar), input.substring(bar + 1), ""));
            assertThat(out)
                    .as(input)
                    .isEqualTo("<figure class=\"wp-block-image\"><img src=\"x\" class=\"" + expected + "\"/></figure>");
        });
        // a missing class, or one without a value, is left alone
        assertThat(html(figure("\"id\":8," + BINDING, "<img src=\"x\"/>", "")))
                .isEqualTo("<figure class=\"wp-block-image\"><img src=\"x\"/></figure>");
        assertThat(html(figure("\"id\":8," + BINDING, "<img src=\"x\" class/>", "")))
                .isEqualTo("<figure class=\"wp-block-image\"><img src=\"x\" class/></figure>");
        // only the first class attribute is read and written
        assertThat(html(figure(
                        "\"id\":8," + BINDING, "<img src=\"x\" class=\"wp-image-7\" class=\"wp-image-9\"/>", "")))
                .isEqualTo(
                        "<figure class=\"wp-block-image\"><img src=\"x\" class=\"wp-image-8\" class=\"wp-image-9\"/></figure>");
    }

    @Test
    void dataIdAsPhpWritesIt() {
        String seven = "<img src=\"x\" class=\"wp-image-7\"/>";
        Map<String, String> ids = new LinkedHashMap<>();
        ids.put("\"data-id\":5", "<img data-id=\"5\" src=\"x\" class=\"wp-image-7\"/>");
        // a hostile value is escaped, a reference included (the attribute is written as given)
        ids.put("\"data-id\":\"x\\\"y\"", "<img data-id=\"x&quot;y\" src=\"x\" class=\"wp-image-7\"/>");
        ids.put("\"data-id\":\"a&amp;b\"", "<img data-id=\"a&amp;amp;b\" src=\"x\" class=\"wp-image-7\"/>");
        ids.put("\"data-id\":true", "<img data-id src=\"x\" class=\"wp-image-7\"/>");
        ids.put("\"data-id\":false", seven);
        ids.put("\"data-id\":null", seven);
        ids.put("\"data-id\":\"\"", "<img data-id=\"\" src=\"x\" class=\"wp-image-7\"/>");
        ids.put("\"data-id\":1.5", "<img data-id=\"1.5\" src=\"x\" class=\"wp-image-7\"/>");
        // with a binding, the bound id, whatever data-id holds and whether the class needed a rewrite or not
        ids.put("\"id\":8," + BINDING + ",\"data-id\":\"5\"", "<img data-id=\"8\" src=\"x\" class=\"wp-image-8\"/>");
        ids.put(
                "\"id\":\" 8\"," + BINDING + ",\"data-id\":\"d\"",
                "<img data-id=\" 8\" src=\"x\" class=\"wp-image- 8\"/>");
        ids.put("\"id\":1.0," + BINDING + ",\"data-id\":\"d\"", "<img data-id=\"1\" src=\"x\" class=\"wp-image-1\"/>");
        ids.put("\"id\":true," + BINDING + ",\"data-id\":\"d\"", "<img data-id=\"d\" src=\"x\" class=\"wp-image-7\"/>");
        ids.forEach((members, img) -> assertThat(html(figure(members, seven, "")))
                .as(members)
                .isEqualTo("<figure class=\"wp-block-image\">" + img + "</figure>"));
        assertThat(html(figure(
                        "\"id\":8," + BINDING + ",\"data-id\":\"5\"", "<img src=\"x\" class=\"wp-image-8\"/>", "")))
                .isEqualTo(
                        "<figure class=\"wp-block-image\"><img data-id=\"8\" src=\"x\" class=\"wp-image-8\"/></figure>");
        // a saved data-id attribute is replaced where it is
        assertThat(html(figure(
                        "\"id\":8," + BINDING + ",\"data-id\":\"5\"",
                        "<img src=\"x\" data-id=\"3\" class=\"wp-image-7\"/>",
                        "")))
                .isEqualTo(
                        "<figure class=\"wp-block-image\"><img src=\"x\" data-id=\"8\" class=\"wp-image-8\"/></figure>");
    }

    /** QuarkWord differs here (README D18): WordPress stops with a type error. */
    @Test
    void dataIdListOrObjectCountsAsAbsent() {
        String seven = "<img src=\"x\" class=\"wp-image-7\"/>";
        for (String value : new String[] {"[1]", "{\"a\":1}", "[]"}) {
            assertThat(html(figure("\"data-id\":" + value, seven, "")))
                    .as(value)
                    .isEqualTo("<figure class=\"wp-block-image\">" + seven + "</figure>");
        }
        // with a binding the bound id is written, as in WordPress, which does not read the saved value then
        assertThat(html(figure("\"id\":8," + BINDING + ",\"data-id\":[1]", seven, "")))
                .isEqualTo(
                        "<figure class=\"wp-block-image\"><img data-id=\"8\" src=\"x\" class=\"wp-image-8\"/></figure>");
    }

    /**
     * QuarkWord differs here (README D9): the empty caption is cut on the real {@code figcaption}. WordPress cuts at
     * offsets measured before it added {@code data-id}, so it renders {@code …alt="" class="w/figcaption></figure>}
     * for a gallery image of id 7 and {@code …alt="" ption"></figcaption></figure>} for a saved data-id 123456789; a
     * class rewritten to {@code wp-image-12345} gives {@code …class="wp-image-1234ion></figure>}.
     */
    @Test
    void galleryChildFigcaptionIsCutCleanly() {
        // the gallery image's data-id as the gallery copies its id in
        assertThat(html(saved("\"data-id\":\"7\"", EMPTY_CAPTION)))
                .isEqualTo("<figure class=\"wp-block-image size-large\"><img data-id=\"7\" src=\"" + SRC
                        + "\" alt=\"\" class=\"wp-image-7\"/></figure>");
        assertThat(html(saved("\"data-id\":\"123456789\"", EMPTY_CAPTION)))
                .isEqualTo("<figure class=\"wp-block-image size-large\"><img data-id=\"123456789\" src=\"" + SRC
                        + "\" alt=\"\" class=\"wp-image-7\"/></figure>");
        // a class rewritten to another length before the caption
        assertThat(html(image(
                        "\"id\":12345,\"sizeSlug\":\"large\",\"linkDestination\":\"none\"," + BINDING,
                        "<figure class=\"wp-block-image size-large\">" + IMG + EMPTY_CAPTION + "</figure>")))
                .isEqualTo("<figure class=\"wp-block-image size-large\"><img src=\"" + SRC
                        + "\" alt=\"\" class=\"wp-image-12345\"/></figure>");
    }

    @Test
    void hugeIdIsNotAFailure() {
        assertThat(html(image(
                        "\"id\":9223372036854775807,\"sizeSlug\":\"large\",\"linkDestination\":\"none\"",
                        "<figure class=\"wp-block-image size-large\">" + IMG + EMPTY_CAPTION + "</figure>")))
                .isEqualTo(PLAIN);
        assertThat(html(image(
                        "\"0\":\"x\",\"1\":{\"2\":3},\"id\":7",
                        "<figure class=\"wp-block-image size-large\">" + IMG + "</figure>")))
                .isEqualTo(PLAIN);
        assertThat(html(image(
                        "\"id\":9223372036854775808,\"1\":[1],\"lightbox\":{\"0\":true}",
                        "<figure class=\"wp-block-image size-large\">" + IMG + "</figure>")))
                .isEqualTo(PLAIN);
    }

    /** WordPress records no interactivity namespace for an image without the lightbox: its stores stay {@code {}}. */
    @Test
    void anImageWithoutTheLightboxWritesNoInteractivity() {
        for (String markup : new String[] {
            saved("", ""),
            saved("\"linkDestination\":\"media\"", ""),
            saved("\"lightbox\":{\"enabled\":false}", EMPTY_CAPTION)
        }) {
            Rendered rendered = render(markup);
            assertThat(rendered.interactivityState()).as(markup).isEmpty();
            assertThat(rendered.interactivityConfig()).as(markup).isEmpty();
            assertThat(rendered.scriptModules()).as(markup).isEmpty();
            assertThat(rendered.footer()).as(markup).isEmpty();
        }
    }
}
