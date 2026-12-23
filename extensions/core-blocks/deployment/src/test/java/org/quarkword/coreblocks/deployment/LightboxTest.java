package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ClassicGlobalSettings;
import org.quarkword.core.RenderedAssets;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.testing.wprenderparity.RenderNormalizer;

/**
 * The image lightbox and its overlay, each render a request of its own, without attachments (the application has no
 * attachment 7: an image naming one shows WordPress's missing-attachment state). The theme settings are the parts of
 * the markup comparison's themes the lightbox reads, as WordPress 7.1.3 reports them: a classic theme (core's
 * block-level default only), {@code lb} (the block-level lightbox turned on, a background of {@code #123456} and the
 * text colour {@code red" onload="x}) and {@code lbtop} (only the top-level lightbox turned on). The values are
 * WordPress's for the same markup with {@code do_blocks} on that theme, each in a fresh process, with the uniqid values
 * numbered; where QuarkWord differs a test says so.
 */
class LightboxTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            LightboxTest.class,
            ThemeSettings.class,
            CoreRenders.class,
            ImageTest.class,
            Bounded.class,
            HostileAttributesTest.class,
            ButtonTest.class,
            IconTest.class);

    static final ObjectMapper JSON = new ObjectMapper();

    static final String SRC = ImageTest.SRC;

    static final String MODULE = "@wordpress/block-library/image/view";

    /** The directives the lightbox puts on the image, in the order they print. */
    static final String DIRECTIVES = "data-wp-class--hide=\"state.isContentHidden\""
            + " data-wp-class--show=\"state.isContentVisible\" data-wp-init=\"callbacks.setButtonStyles\""
            + " data-wp-on--click=\"actions.showLightbox\" data-wp-on--load=\"callbacks.setButtonStyles\""
            + " data-wp-on--pointerdown=\"actions.preloadImage\""
            + " data-wp-on--pointerenter=\"actions.preloadImageWithDelay\""
            + " data-wp-on--pointerleave=\"actions.cancelPreload\""
            + " data-wp-on-window--resize=\"callbacks.setButtonStyles\"";

    /** The trigger button WordPress writes after the image, tabs and line breaks as it writes them. */
    static final String TRIGGER = "<button\n"
            + "\t\t\tclass=\"lightbox-trigger\"\n"
            + "\t\t\ttype=\"button\"\n"
            + "\t\t\taria-haspopup=\"dialog\"\n"
            + "\t\t\tdata-wp-bind--aria-label=\"state.thisImage.triggerButtonAriaLabel\"\n"
            + "\t\t\tdata-wp-init=\"callbacks.initTriggerButton\"\n"
            + "\t\t\tdata-wp-on--click=\"actions.showLightbox\"\n"
            + "\t\t\tdata-wp-style--right=\"state.thisImage.buttonRight\"\n"
            + "\t\t\tdata-wp-style--top=\"state.thisImage.buttonTop\"\n"
            + "\t\t>\n"
            + "\t\t\t<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" fill=\"none\""
            + " viewBox=\"0 0 12 12\">\n"
            + "\t\t\t\t<path fill=\"#fff\" d=\"M2 0a2 2 0 0 0-2 2v2h1.5V2a.5.5 0 0 1 .5-.5h2V0H2Zm2 10.5H2a.5.5 0 0"
            + " 1-.5-.5V8H0v2a2 2 0 0 0 2 2h2v-1.5ZM8 12v-1.5h2a.5.5 0 0 0 .5-.5V8H12v2a2 2 0 0 1-2 2H8Zm2-12a2 2 0"
            + " 0 1 2 2v2h-1.5V2a.5.5 0 0 0-.5-.5H8V0h2Z\" />\n"
            + "\t\t\t</svg>\n"
            + "\t\t</button>";

    static final String CONFIG = "{\"core/image\":{\"defaultAriaLabel\":\"Enlarged image\",\"closeButtonText\":"
            + "\"Close\",\"prevButtonText\":\"Previous\",\"nextButtonText\":\"Next\"}}";

    /**
     * An attachment id no test of the module stores (the tests may share one database), so an image naming it shows
     * WordPress's missing-attachment state.
     */
    static final long ABSENT = 1_999_999_999L;

    /** The lightbox turned on by the saved attribute, as the members of an attribute object. */
    static final String ON = "\"lightbox\":{\"enabled\":true}";

    @Inject
    BlockRendering rendering;

    @Inject
    ThemeSettings theme;

    @Inject
    RenderedAssets pageAssets;

    @AfterEach
    void classic() {
        theme.use("classic");
    }

    /** A render with its uniqid values numbered: the html, the state, the config, the modules and the footer. */
    record Lit(String html, String state, String config, List<String> modules, List<String> footer) {}

    static Lit normalised(Rendered rendered) {
        RenderNormalizer.Session session =
                new RenderNormalizer.Session(Map.of(), Map.of(), Instant.now().getEpochSecond());
        String html = session.html(rendered.html());
        String state = session.json(stores(rendered.interactivityState())).toString();
        String config = session.json(stores(rendered.interactivityConfig())).toString();
        List<String> footer = new ArrayList<>();
        rendered.footer().forEach(part -> footer.add(session.html(part)));
        return new Lit(html, state, config, rendered.scriptModules(), footer);
    }

    private static ObjectNode stores(Map<String, ObjectNode> stores) {
        ObjectNode out = JSON.createObjectNode();
        stores.forEach(out::set);
        return out;
    }

    private Lit render(String markup) {
        return normalised(CoreRenders.doBlocks(rendering, markup, Optional.empty()));
    }

    /** The saved figure of the lightbox's figure attributes for image {@code n} of the render. */
    static String figureAttributes(int n) {
        return "data-wp-context=\"{&quot;imageId&quot;:&quot;{uniqid:" + n + "}&quot;}\""
                + " data-wp-interactive=\"core/image\" data-wp-key=\"{uniqid:" + n + "}\"";
    }

    /**
     * One image's state with WordPress's values for an image whose {@code id} names no attachment, changed by
     * {@code changes} (a JSON object), under the key {@code {uniqid:n}}.
     */
    static ObjectNode entry(String changes) {
        ObjectNode entry = (ObjectNode) json("{\"uploadedSrc\":false,\"lightboxSrcset\":false,"
                + "\"figureClassNames\":\"wp-block-image\",\"figureStyles\":null,\"imgClassNames\":null,"
                + "\"imgStyles\":null,\"targetWidth\":\"none\",\"targetHeight\":\"none\",\"scaleAttr\":false,"
                + "\"alt\":null,\"galleryId\":null,\"customAriaLabel\":null,\"navigationButtonType\":\"icon\","
                + "\"triggerButtonAriaLabel\":\"Enlarge\"}");
        json(changes).properties().forEach(e -> entry.set(e.getKey(), e.getValue()));
        return entry;
    }

    /** The {@code core/image} state of the entries, the n-th under {@code {uniqid:n}}. */
    static String state(ObjectNode... entries) {
        ObjectNode metadata = JSON.createObjectNode();
        for (int i = 0; i < entries.length; i++) {
            metadata.set("{uniqid:" + (i + 1) + "}", entries[i]);
        }
        ObjectNode state = JSON.createObjectNode();
        state.putObject("core/image").set("metadata", metadata);
        return state.toString();
    }

    static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    /** {@link ImageTest#saved} naming {@link #ABSENT} in place of attachment 7. */
    static String saved(String more, String extra) {
        return ImageTest.saved(more, extra).replace("{\"id\":7,", "{\"id\":" + ABSENT + ",");
    }

    /** An image block of the lightbox with the attribute members {@code members} around {@code inner}. */
    static String image(String members, String inner) {
        return ImageTest.image(members, inner);
    }

    /** The plain figure around {@code img}, with the lightbox turned on by the attribute. */
    static String on(String img) {
        return image(ON, "<figure class=\"wp-block-image\">" + img + "</figure>");
    }

    /** The plain figure's lightbox output around {@code img}'s rest after the directives, for image {@code n}. */
    static String lit(int n, String imgRest) {
        return "<figure " + figureAttributes(n) + " class=\"wp-block-image wp-lightbox-container\"><img " + DIRECTIVES
                + imgRest + TRIGGER + "</figure>";
    }

    @Test
    void onByAttributeInAClassicTheme() {
        Lit lit = render(saved(ON + ",\"scale\":\"cover\"", ""));
        assertThat(lit.html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image size-large"
                        + " wp-lightbox-container\"><img " + DIRECTIVES + " src=\"" + SRC
                        + "\" alt=\"\" class=\"wp-image-7\"/>" + TRIGGER + "</figure>");
        assertThat(lit.state())
                .isEqualTo(state(entry("{\"figureClassNames\":\"wp-block-image size-large\","
                        + "\"imgClassNames\":\"wp-image-7\",\"scaleAttr\":\"cover\",\"alt\":\"\"}")));
        assertThat(lit.config()).isEqualTo(CONFIG);
        assertThat(lit.modules()).containsExactly(MODULE);
        assertThat(lit.footer()).containsExactly(overlay("#000", "#fff"));
    }

    @Test
    void onByBlockSettingOnlyNotTopLevel() {
        String caption = "<figcaption class=\"wp-element-caption\">Cap</figcaption>";
        String saved = image(
                "\"id\":" + ABSENT + ",\"sizeSlug\":\"large\",\"linkDestination\":\"none\"",
                "<figure class=\"wp-block-image size-large is-style-rounded\" style=\"margin:0\"><img src=\"" + SRC
                        + "\" alt=\"An &quot;alt&quot;\" class=\"wp-image-7\" style=\"object-fit:cover\"/>" + caption
                        + "</figure>");
        theme.use("lb");
        Lit lb = render(saved);
        assertThat(lb.html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image size-large is-style-rounded"
                        + " wp-lightbox-container\" style=\"margin:0\"><img " + DIRECTIVES + " src=\"" + SRC
                        + "\" alt=\"An &quot;alt&quot;\" class=\"wp-image-7\" style=\"object-fit:cover\"/>" + TRIGGER
                        + caption + "</figure>");
        assertThat(lb.state())
                .isEqualTo(state(entry("{\"figureClassNames\":\"wp-block-image size-large is-style-rounded\","
                        + "\"figureStyles\":\"margin:0\",\"imgClassNames\":\"wp-image-7\","
                        + "\"imgStyles\":\"object-fit:cover\",\"alt\":\"An \\\"alt\\\"\","
                        + "\"customAriaLabel\":\"Enlarged image: An \\\"alt\\\"\"}")));
        assertThat(lb.modules()).containsExactly(MODULE);

        // the top-level setting is not read: core's block-level default answers first
        theme.use("lbtop");
        Lit top = render(saved("", ""));
        assertThat(top.html()).isEqualTo(ImageTest.PLAIN);
        assertThat(top.modules()).isEmpty();
        assertThat(top.state()).isEqualTo("{}");
        assertThat(top.footer()).isEmpty();
        // the attribute still turns it on there, and the overlay has the default colours: lbtop sets none
        Lit attribute = render(on("<img src=\"x\" alt=\"b\"/>"));
        assertThat(attribute.html()).isEqualTo(lit(1, " src=\"x\" alt=\"b\"/>"));
        assertThat(attribute.footer()).containsExactly(overlay("#000", "#fff"));
    }

    @Test
    void offCases() {
        theme.use("lb");
        String linked = image(
                "\"id\":" + ABSENT + ",\"sizeSlug\":\"large\",\"linkDestination\":\"media\"",
                "<figure class=\"wp-block-image size-large\"><a href=\"x\">" + ImageTest.IMG + "</a></figure>");
        List<String> off = List.of(
                linked,
                saved("\"lightbox\":{\"enabled\":false}", ""),
                saved("\"lightbox\":{\"allowEditing\":true}", ""),
                saved("\"lightbox\":{\"enabled\":\"true\"}", ""),
                saved("\"lightbox\":{\"enabled\":1}", ""),
                saved("\"lightbox\":[]", ""));
        for (String markup : off) {
            Lit lit = render(markup);
            assertThat(lit.html())
                    .as(markup)
                    .isEqualTo(markup.substring(markup.indexOf("-->") + 3, markup.lastIndexOf("<!--")));
            assertThat(lit.modules()).as(markup).isEmpty();
            assertThat(lit.state()).as(markup).isEqualTo("{}");
            assertThat(lit.config()).as(markup).isEqualTo("{}");
            assertThat(lit.footer()).as(markup).isEmpty();
        }
    }

    @Test
    void noFigureOrNoImg() {
        // without a figure, or without an img after it, the output stays as it is and only the module is queued;
        // no state, no config and no overlay
        for (String markup : List.of(
                image("\"linkDestination\":\"none\"," + ON, "<img src=\"http://example.org/x.jpg\" alt=\"\"/>"),
                image(ON, "<img src=\"x\" alt=\"a\"/><figure class=\"wp-block-image\"><span></span></figure>"))) {
            Lit lit = render(markup);
            assertThat(lit.html())
                    .as(markup)
                    .isEqualTo(markup.substring(markup.indexOf("-->") + 3, markup.lastIndexOf("<!--")));
            assertThat(lit.modules()).as(markup).containsExactly(MODULE);
            assertThat(lit.state()).as(markup).isEqualTo("{}");
            assertThat(lit.config()).as(markup).isEqualTo("{}");
            assertThat(lit.footer()).as(markup).isEmpty();
        }
        // an image without src renders nothing and queues nothing, whatever the lightbox says
        Lit nothing = render(image("\"id\":8," + ON, "<figure class=\"wp-block-image\"><img alt=\"x\"/></figure>"));
        assertThat(nothing.html()).isEmpty();
        assertThat(nothing.modules()).isEmpty();
        assertThat(nothing.footer()).isEmpty();
    }

    @Test
    void anImageThatRendersNothingAfterALightboxImageStaysEmpty() {
        // WordPress keeps only the last image's decision, so its lightbox pass also sees the second image's empty
        // output and returns it as it is; QuarkWord decides per image and never passes it
        Lit lit = render(on("<img src=\"http://example.org/a7.jpg\" alt=\"\" class=\"wp-image-7\"/>")
                        .replace("{" + ON, "{\"id\":" + ABSENT + ",\"linkDestination\":\"none\"," + ON)
                + image("\"id\":8", "<figure class=\"wp-block-image\"><img alt=\"x\"/></figure>"));
        assertThat(lit.html()).isEqualTo(lit(1, " src=\"http://example.org/a7.jpg\" alt=\"\" class=\"wp-image-7\"/>"));
        assertThat(lit.state()).isEqualTo(state(entry("{\"imgClassNames\":\"wp-image-7\",\"alt\":\"\"}")));
        assertThat(lit.footer()).hasSize(1);

        // a lightbox image, an image without img, and an image without the lightbox in a classic theme
        Lit three = render(saved(ON, "")
                + "<!-- wp:image --><figure class=\"wp-block-image\"></figure><!-- /wp:image -->"
                + image(
                        "\"id\":8,\"sizeSlug\":\"large\",\"linkDestination\":\"none\"",
                        "<figure class=\"wp-block-image size-large\"><img src=\"http://example.org/a8.jpg\" alt=\"\""
                                + " class=\"wp-image-8\"/></figure>"));
        assertThat(three.html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image size-large"
                        + " wp-lightbox-container\"><img " + DIRECTIVES + " src=\"" + SRC
                        + "\" alt=\"\" class=\"wp-image-7\"/>" + TRIGGER + "</figure><figure class=\"wp-block-image"
                        + " size-large\"><img src=\"http://example.org/a8.jpg\" alt=\"\" class=\"wp-image-8\"/>"
                        + "</figure>");
        assertThat(three.modules()).containsExactly(MODULE);
    }

    @Test
    void overlayOncePerRequest() {
        Lit two = render(on("<img src=\"http://example.org/a7.jpg\" alt=\"\"/>")
                        .replace("{" + ON, "{\"id\":" + ABSENT + "," + ON)
                + on("<img src=\"http://example.org/b.jpg\" alt=\"b\"/>"));
        assertThat(two.html())
                .isEqualTo(lit(1, " src=\"http://example.org/a7.jpg\" alt=\"\"/>")
                        + lit(2, " src=\"http://example.org/b.jpg\" alt=\"b\"/>"));
        assertThat(two.state())
                .isEqualTo(state(
                        entry("{\"alt\":\"\"}"),
                        entry("{\"uploadedSrc\":\"http://example.org/b.jpg\",\"alt\":\"b\","
                                + "\"customAriaLabel\":\"Enlarged image: b\"}")));
        assertThat(two.modules()).containsExactly(MODULE);
        assertThat(two.footer()).containsExactly(overlay("#000", "#fff"));
        // the footer markup starts as WordPress prints it
        assertThat(two.footer().get(0)).startsWith("\t\t<div\n\t\t\tclass=\"wp-lightbox-overlay zoom\"\n");

        // a theme.json's colours, escaped as attribute values: the hostile text colour stays inside its attribute
        theme.use("lb");
        Lit lb = render(on("<img src=\"x\"/>"));
        assertThat(lb.footer()).containsExactly(overlay("red&quot; onload=&quot;x", "#123456"));
        assertThat(HostileAttributesTest.tags(lb.footer().get(0)))
                .allSatisfy(tag -> assertThat(tag).doesNotContain("onload"));
    }

    @Test
    void hostileImgIsRebuiltWellFormed() {
        // QuarkWord differs here: WordPress replaces every "<img…>" text of the figure by the first one's text
        // with the trigger after it (a regular expression, so its "$1" and "\0" are back references and an alt
        // holding ">" ends the match early); QuarkWord keeps each img as saved and puts the trigger after the
        // first img of the figure only
        theme.use("lb");
        String caption =
                "<figcaption class=\"wp-element-caption\">x<img src=\"http://example.org/emoji.png\" alt=\"\"/>"
                        + "</figcaption>";
        Lit hostile = render(image(
                "\"id\":" + ABSENT + ",\"linkDestination\":\"none\"",
                "<figure class=\"wp-block-image\"><img src=\"http://example.org/a$1\\0.jpg\" alt=\"a>b\""
                        + " class=\"wp-image-7\"/>" + caption + "</figure>"));
        assertThat(hostile.html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\"><img "
                        + DIRECTIVES + " src=\"http://example.org/a$1\\0.jpg\" alt=\"a>b\" class=\"wp-image-7\"/>"
                        + TRIGGER + caption + "</figure>");
        assertThat(hostile.state())
                .isEqualTo(state(entry("{\"imgClassNames\":\"wp-image-7\",\"alt\":\"a>b\","
                        + "\"customAriaLabel\":\"Enlarged image: a>b\"}")));

        theme.use("classic");
        // the same img again in the caption keeps no directives and gets no trigger
        assertThat(render(on("<img src=\"x\"><figcaption><img src=\"x\"></figcaption>"))
                        .html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\"><img "
                        + DIRECTIVES + " src=\"x\">" + TRIGGER + "<figcaption><img src=\"x\"></figcaption></figure>");
        // an "<img" text in a comment is no img
        assertThat(render(on("<!-- <img y> --><img src=\"x\">")).html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\">"
                        + "<!-- <img y> --><img " + DIRECTIVES + " src=\"x\">" + TRIGGER + "</figure>");
        // an img before the figure is left as it is; the one in the figure gets the trigger
        assertThat(render(image(
                                ON,
                                "<img src=\"x\" alt=\"a\"/><figure class=\"wp-block-image\"><img src=\"y\""
                                        + " alt=\"b\"/></figure>"))
                        .html())
                .isEqualTo("<img src=\"x\" alt=\"a\"/><figure " + figureAttributes(1)
                        + " class=\"wp-block-image wp-lightbox-container\"><img " + DIRECTIVES + " src=\"y\""
                        + " alt=\"b\"/>" + TRIGGER + "</figure>");
        // an upper-case img with a lower-case one in its caption: the trigger follows the figure's first img
        assertThat(render(on("<IMG SRC=\"x\" ALT=\"a\"><figcaption><img src=\"e.png\"></figcaption>"))
                        .html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\"><IMG "
                        + DIRECTIVES + " SRC=\"x\" ALT=\"a\">" + TRIGGER
                        + "<figcaption><img src=\"e.png\"></figcaption></figure>");
    }

    @Test
    void upperCaseImgAloneGetsNoTrigger() {
        // WordPress finds no lower-case "<img" text to put the trigger after (and warns): the img keeps its
        // directives, the state and the overlay are written, and no trigger is added
        Lit lit = render(on("<IMG SRC=\"x\" ALT=\"a\">"));
        assertThat(lit.html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\"><IMG "
                        + DIRECTIVES + " SRC=\"x\" ALT=\"a\"></figure>");
        assertThat(lit.state())
                .isEqualTo(state(
                        entry("{\"uploadedSrc\":\"x\",\"alt\":\"a\",\"customAriaLabel\":\"Enlarged image: a\"}")));
        assertThat(lit.footer()).hasSize(1);
        // an upper-case figure is a figure
        assertThat(render(image(ON, "<FIGURE class=\"wp-block-image\"><img src=\"x\"></FIGURE>"))
                        .html())
                .isEqualTo("<FIGURE " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\"><img "
                        + DIRECTIVES + " src=\"x\">" + TRIGGER + "</FIGURE>");
    }

    @Test
    void stateReadsTheImgAndTheFigureAsSaved() {
        // a missing alt is null, one without a value is true (and its label prints it as 1); "0" has no label
        assertThat(render(on("<img src=\"x\"/>")).state()).isEqualTo(state(entry("{\"uploadedSrc\":\"x\"}")));
        assertThat(render(on("<img src=\"x\" alt class style/>")).state())
                .isEqualTo(state(entry("{\"uploadedSrc\":\"x\",\"imgClassNames\":true,\"imgStyles\":true,"
                        + "\"alt\":true,\"customAriaLabel\":\"Enlarged image: 1\"}")));
        assertThat(render(on("<img src=\"x\" alt=\"0\"/>")).state())
                .isEqualTo(state(entry("{\"uploadedSrc\":\"x\",\"alt\":\"0\"}")));
        assertThat(render(on("<img src=\"x\" alt=\" \"/>")).state())
                .isEqualTo(state(
                        entry("{\"uploadedSrc\":\"x\",\"alt\":\" \",\"customAriaLabel\":\"Enlarged image:  \"}")));
        // values are read decoded
        Lit amp = render(image(
                ON,
                "<figure class=\"wp-block-image\" style=\"a&amp;b\"><img src=\"x&amp;y\""
                        + " alt=\"&lt;&quot;&amp;&#39;\"/></figure>"));
        assertThat(amp.html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\""
                        + " style=\"a&amp;b\"><img " + DIRECTIVES + " src=\"x&amp;y\" alt=\"&lt;&quot;&amp;&#39;\"/>"
                        + TRIGGER + "</figure>");
        assertThat(amp.state())
                .isEqualTo(state(entry("{\"uploadedSrc\":\"x&y\",\"figureStyles\":\"a&b\",\"alt\":\"<\\\"&'\","
                        + "\"customAriaLabel\":\"Enlarged image: <\\\"&'\"}")));
        // a figure without a class gets one, before the directives
        Lit bare = render(image(ON, "<figure><img src=\"x\" alt=\"a\"/></figure>"));
        assertThat(bare.html())
                .isEqualTo("<figure class=\"wp-lightbox-container\" " + figureAttributes(1) + "><img " + DIRECTIVES
                        + " src=\"x\" alt=\"a\"/>" + TRIGGER + "</figure>");
        assertThat(bare.state())
                .isEqualTo(state(entry("{\"uploadedSrc\":\"x\",\"figureClassNames\":null,\"alt\":\"a\","
                        + "\"customAriaLabel\":\"Enlarged image: a\"}")));
        // a class and a style without a value, or empty
        Lit valueless = render(image(ON, "<figure class style><img src=\"x\" alt=\"a\"/></figure>"));
        assertThat(valueless.html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-lightbox-container\" style><img "
                        + DIRECTIVES + " src=\"x\" alt=\"a\"/>" + TRIGGER + "</figure>");
        assertThat(valueless.state())
                .isEqualTo(state(entry("{\"uploadedSrc\":\"x\",\"figureClassNames\":true,\"figureStyles\":true,"
                        + "\"alt\":\"a\",\"customAriaLabel\":\"Enlarged image: a\"}")));
        assertThat(render(image(
                                ON,
                                "<figure class=\"\" style=\"\"><img src=\"x\" alt=\"a\" class=\"\" style=\"\"/>"
                                        + "</figure>"))
                        .state())
                .isEqualTo(state(entry("{\"uploadedSrc\":\"x\",\"figureClassNames\":\"\",\"figureStyles\":\"\","
                        + "\"imgClassNames\":\"\",\"imgStyles\":\"\",\"alt\":\"a\","
                        + "\"customAriaLabel\":\"Enlarged image: a\"}")));
        // an img inside a link and a figure inside another element
        assertThat(render(image(
                                ON,
                                "<div class=\"x\"><figure class=\"wp-block-image\"><a href=\"#\"><img src=\"x\""
                                        + " alt=\"a\"/></a></figure></div>"))
                        .html())
                .isEqualTo("<div class=\"x\"><figure " + figureAttributes(1)
                        + " class=\"wp-block-image wp-lightbox-container\"><a href=\"#\"><img " + DIRECTIVES
                        + " src=\"x\" alt=\"a\"/>" + TRIGGER + "</a></figure></div>");
        // the directives go after the tag name, whatever follows it
        assertThat(render(on("<img/src=\"x\">")).html())
                .isEqualTo("<figure " + figureAttributes(1) + " class=\"wp-block-image wp-lightbox-container\"><img "
                        + DIRECTIVES + "/src=\"x\">" + TRIGGER + "</figure>");
    }

    @Test
    void savedScaleAndIdAreReadAsSaved() {
        String img = "<img src=\"http://example.org/x.jpg\" alt=\"a\"/>";
        String a = "\"alt\":\"a\",\"customAriaLabel\":\"Enlarged image: a\"";
        String src = "\"uploadedSrc\":\"http://example.org/x.jpg\"";
        // the saved scale, whatever it holds; null counts as missing
        for (String[] scale : new String[][] {
            {"\"\"", "\"\""},
            {"null", "false"},
            {"0", "0"},
            {"false", "false"},
            {"[\"x\"]", "[\"x\"]"},
            {"{\"a\":1}", "{\"a\":1}"},
            {"5", "5"},
            {"true", "true"},
            {"\"0\"", "\"0\""}
        }) {
            assertThat(render(image(
                                    ON + ",\"scale\":" + scale[0],
                                    "<figure class=\"wp-block-image\">" + img + "</figure>"))
                            .state())
                    .as(scale[0])
                    .isEqualTo(state(entry("{" + src + ",\"scaleAttr\":" + scale[1] + "," + a + "}")));
        }
        // a set id names no attachment of this application, whatever it holds: no source and no sizes; a null id
        // counts as missing, and the img's src is the source
        for (String id : new String[] {
            "0", "\"" + ABSENT + "\"", "\"\"", "false", "\"abc\"", "-3", ABSENT + ".5", Long.toString(ABSENT)
        }) {
            assertThat(render(image(ON + ",\"id\":" + id, "<figure class=\"wp-block-image\">" + img + "</figure>"))
                            .state())
                    .as(id)
                    .isEqualTo(state(entry("{" + a + "}")));
        }
        assertThat(render(image(ON + ",\"id\":null", "<figure class=\"wp-block-image\">" + img + "</figure>"))
                        .state())
                .isEqualTo(state(entry("{" + src + "," + a + "}")));
        // a link destination the schema drops is the default, none
        for (String link : new String[] {"5", "null"}) {
            assertThat(render(image(
                                    "\"linkDestination\":" + link + "," + ON,
                                    "<figure class=\"wp-block-image\">" + img + "</figure>"))
                            .modules())
                    .as(link)
                    .containsExactly(MODULE);
        }
    }

    @Test
    void namespacesPrintInTheOrderTheyAreFirstWritten() {
        // WordPress records a namespace where it is first read; no image reads core/image before its lightbox
        // writes it, so its place is that first write: after a store written before it, before one written after
        String accordion = "{\"isOpen\":{}}";
        String lightbox = on("<img src=\"http://example.org/b.jpg\" alt=\"b\"/>");
        String plain = image(
                "", "<figure class=\"wp-block-image\"><img src=\"http://example.org/a.jpg\" alt=\"\"/>" + "</figure>");
        String noFigure = image(ON, "<img src=\"http://example.org/x.jpg\" alt=\"\"/>");
        assertThat(order(plain, accordion, lightbox)).containsExactly("core/accordion", "core/image");
        assertThat(order(noFigure, accordion, lightbox)).containsExactly("core/accordion", "core/image");
        assertThat(order("", accordion, lightbox)).containsExactly("core/accordion", "core/image");
        assertThat(order(lightbox, accordion, "")).containsExactly("core/image", "core/accordion");
    }

    /** The state namespaces after rendering {@code before}, writing {@code core/accordion}, then {@code after}. */
    private List<String> order(String before, String accordion, String after) {
        Rendered rendered = CoreRenders.inRequest(scope -> {
            String html = doBlocks(before);
            scope.interactivity().state("core/accordion", (ObjectNode) json(accordion));
            return html + doBlocks(after);
        });
        return List.copyOf(rendered.interactivityState().keySet());
    }

    private String doBlocks(String markup) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, OptionalLong.empty()));
        }
        return out.toString();
    }

    @Test
    void hostileContentStaysBounded() {
        String alt = "a".repeat(1 << 20);
        String big = on("<img src=\"x\" alt=\"" + alt + "\"/>");
        String html =
                Bounded.bounded("a megabyte alt", big.length(), () -> CoreRenders.doBlocksOnThisThread(rendering, big));
        assertThat(html).endsWith("alt=\"" + alt + "\"/>" + TRIGGER + "</figure>");

        String images = "<img src=x>".repeat(100_000);
        String many = on("<img src=\"y\"><figcaption>" + images + "</figcaption>");
        String manyHtml = Bounded.bounded(
                "a hundred thousand images after the lightbox's",
                many.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, many));
        assertThat(manyHtml).contains("src=\"y\">" + TRIGGER + "<figcaption>" + images + "</figcaption>");
        assertThat(manyHtml.indexOf("<button")).isEqualTo(manyHtml.lastIndexOf("<button"));

        // a hundred thousand "<img" texts with no ">" after them, after an upper-case img: no trigger
        String open = image(ON, "<figure class=\"wp-block-image\"><IMG SRC=\"y\"><!--" + "<img ".repeat(100_000));
        String openHtml = Bounded.bounded(
                "a hundred thousand unclosed img texts",
                open.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, open));
        assertThat(openHtml).doesNotContain("<button");

        String deep = on("<div>".repeat(500) + "<img src=\"z\">" + "</div>".repeat(500));
        String deepHtml = Bounded.bounded(
                "an img five hundred elements deep",
                deep.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, deep));
        assertThat(deepHtml).contains("<img " + DIRECTIVES + " src=\"z\">" + TRIGGER + "</div>");
    }

    /**
     * A page of a hundred thousand lightbox images, in a thousand tabs blocks each holding a gallery of fifty and an
     * accordion item of fifty: each image adds its entry to the request's state in constant time, and each gallery
     * reads only its own images. The bound is that its work grows with its size: it allocates less than fifteen times
     * what a page of a tenth of its blocks allocates (ten times for linear work, a hundred times for work that grows with
     * the square of the images). The ratio does not depend on the machine's speed or load, and the smaller page runs
     * first, cold, which only lowers it. A lightbox image's render allocates about 100 KB, more than {@link Bounded}'s
     * allowance per character of input, so the ratio replaces that bound; a two-minute ceiling on each render is only
     * a backstop (a render that grew with the square of the images would take about an hour).
     */
    @Test
    void aHundredThousandLightboxImagesStayLinear() {
        int perGroup = 50;
        long tenth = allocated("ten thousand lightbox images", lightboxPage(100, perGroup))
                .bytes();
        Allocated whole = allocated("a hundred thousand lightbox images", lightboxPage(1_000, perGroup));
        assertThat(whole.bytes()).as("bytes for ten times the images").isLessThan(15 * tenth);

        Rendered rendered = whole.rendered();
        int blocks = 1_000;
        int total = blocks * 2 * perGroup;
        JsonNode metadata = rendered.interactivityState().get("core/image").get("metadata");
        assertThat(metadata.size()).isEqualTo(total);
        assertThat(rendered.interactivityState().get("core/tabs").size()).isEqualTo(blocks);
        assertThat(rendered.interactivityState().get("core/accordion").toString())
                .isEqualTo("{\"isOpen\":{}}");
        // every gallery counts its own fifty images
        int labelled = 0;
        for (JsonNode entry : metadata) {
            if (entry.has("order")) {
                labelled++;
                assertThat(entry.get("customAriaLabel").textValue()).endsWith(" of " + perGroup);
            }
        }
        assertThat(labelled).isEqualTo(blocks * perGroup);
        assertThat(rendered.html().split("wp-lightbox-container", -1)).hasSize(total + 1);
        assertThat(rendered.footer()).hasSize(1);
    }

    record Allocated(Rendered rendered, long bytes) {}

    /** {@code markup} rendered on this thread within a two-minute backstop, with the bytes the render allocated. */
    private Allocated allocated(String label, String markup) {
        return assertTimeoutPreemptively(
                Duration.ofSeconds(120),
                () -> {
                    var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
                    long before = threads.getCurrentThreadAllocatedBytes();
                    Rendered rendered = CoreRenders.doBlocksRenderedOnThisThread(rendering, markup);
                    return new Allocated(rendered, threads.getCurrentThreadAllocatedBytes() - before);
                },
                label);
    }

    /** {@code blocks} tabs blocks, each holding a gallery of {@code perGroup} lightbox images and an accordion of as many. */
    private static String lightboxPage(int blocks, int perGroup) {
        String images = on("<img src=\"x\" alt=\"\"/>").repeat(perGroup);
        String gallery = "<!-- wp:gallery {\"linkTo\":\"none\"} --><figure class=\"wp-block-gallery has-nested-images"
                + " columns-default is-cropped\">" + images + "</figure><!-- /wp:gallery -->";
        String accordion = "<!-- wp:accordion --><div role=\"group\" class=\"wp-block-accordion\">"
                + "<!-- wp:accordion-item --><div class=\"wp-block-accordion-item\"><!-- wp:accordion-heading"
                + " {\"title\":\"Q\"} --><h3 class=\"wp-block-accordion-heading\"><button type=\"button\""
                + " class=\"wp-block-accordion-heading__toggle\"><span"
                + " class=\"wp-block-accordion-heading__toggle-title\">Q</span></button></h3>"
                + "<!-- /wp:accordion-heading --><!-- wp:accordion-panel --><div role=\"region\""
                + " class=\"wp-block-accordion-panel\">" + images + "</div><!-- /wp:accordion-panel --></div>"
                + "<!-- /wp:accordion-item --></div><!-- /wp:accordion -->";
        String tabs = "<!-- wp:tabs --><div class=\"wp-block-tabs\"><!-- wp:tab-list --><div role=\"tablist\""
                + " class=\"wp-block-tab-list\"><button type=\"button\" role=\"tab\">G</button><button"
                + " type=\"button\" role=\"tab\">A</button></div><!-- /wp:tab-list --><!-- wp:tab-panels --><div"
                + " class=\"wp-block-tab-panels\"><!-- wp:tab-panel {\"label\":\"G\"} --><section role=\"tabpanel\""
                + " class=\"wp-block-tab-panel\">" + gallery + "</section><!-- /wp:tab-panel --><!-- wp:tab-panel"
                + " {\"label\":\"A\"} --><section role=\"tabpanel\" class=\"wp-block-tab-panel\">" + accordion
                + "</section><!-- /wp:tab-panel --></div><!-- /wp:tab-panels --></div><!-- /wp:tabs -->";
        return tabs.repeat(blocks);
    }

    /**
     * On a classic theme's page the duotone filters print before the lightbox overlay, whatever the blocks' order, as
     * WordPress 7.1.3 prints them: its duotone callback is hooked to {@code wp_footer} at priority 10 when it loads,
     * the overlay's at the same priority when the first lightbox image renders.
     */
    @Test
    void theDuotoneFiltersPrintBeforeTheOverlay() {
        String duotone = image(
                "\"style\":{\"color\":{\"duotone\":[\"#000000\",\"#ffffff\"]}}",
                "<figure class=\"wp-block-image\"><img src=\"" + SRC + "\" alt=\"\"/></figure>");
        String lit = on("<img src=\"" + SRC + "\" alt=\"\"/>");
        for (String markup : List.of(duotone + lit, lit + duotone)) {
            String footer = CoreRenders.inRequest(scope -> {
                        for (Block block : WpBlocks.parse(markup)) {
                            rendering.render(block, OptionalLong.empty());
                        }
                        return pageAssets.footerMarkup();
                    })
                    .html();
            int overlay = footer.indexOf("class=\"wp-lightbox-overlay");
            int filters = footer.indexOf("wp-duotone-");
            assertThat(overlay).as(markup).isNotNegative();
            assertThat(filters).as(markup).isNotNegative().isLessThan(overlay);
        }
    }

    /**
     * The overlay WordPress prints in the footer, with the close buttons' fill {@code close} and the scrim's
     * background {@code background}, tabs and line breaks as it prints them.
     */
    static String overlay(String close, String background) {
        return "\t\t<div\n"
                + "\t\t\tclass=\"wp-lightbox-overlay zoom\"\n"
                + "\t\t\taria-label=\"Enlarged images\"\n"
                + "\t\t\tdata-wp-interactive=\"core/image\"\n"
                + "\t\t\tdata-wp-router-region='{ \"id\": \"core/image-overlay\", \"attachTo\": \"body\" }'\n"
                + "\t\t\tdata-wp-key=\"wp-lightbox-overlay\"\n"
                + "\t\t\tdata-wp-context='{}'\n"
                + "\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n"
                + "\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n"
                + "\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n"
                + "\t\t\tdata-wp-class--active=\"state.overlayEnabled\"\n"
                + "\t\t\tdata-wp-class--show-closing-animation=\"state.overlayOpened\"\n"
                + "\t\t\tdata-wp-watch---focus=\"callbacks.setOverlayFocus\"\n"
                + "\t\t\tdata-wp-watch---inert=\"callbacks.setInertElements\"\n"
                + "\t\t\tdata-wp-on--keydown=\"actions.handleKeydown\"\n"
                + "\t\t\tdata-wp-on--touchstart=\"actions.handleTouchStart\"\n"
                + "\t\t\tdata-wp-on--touchmove=\"actions.handleTouchMove\"\n"
                + "\t\t\tdata-wp-on--touchend=\"actions.handleTouchEnd\"\n"
                + "\t\t\tdata-wp-on--click=\"actions.hideLightbox\"\n"
                + "\t\t\tdata-wp-on-window--resize=\"callbacks.setOverlayStyles\"\n"
                + "\t\t\tdata-wp-on-window--scroll=\"actions.handleScroll\"\n"
                + "\t\t\tdata-wp-bind--style=\"state.overlayStyles\"\n"
                + "\t\t\ttabindex=\"-1\"\n"
                + "\t\t\t>\n"
                + "\t\t\t\t<button type=\"button\" style=\""
                + "fill:"
                + close
                + "\" class=\"wp-lightbox-close-button\" data-wp-bind--aria-label=\"state.closeButtonAriaLabel\">\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-close-icon\" data-wp-bind--hidden=\"!state.hasNavigationIcon\"><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"20\" height=\"20\" aria-hidden=\"true\" focusable=\"false\"><path d=\"m13.06 12 6.47-6.47-1.06-1.06L12 10.94 5.53 4.47 4.47 5.53 10.94 12l-6.47 6.47 1.06 1.06L12 13.06l6.47 6.47 1.06-1.06L13.06 12Z\"></path></svg></span>\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-close-text\" data-wp-bind--hidden=\"!state.hasNavigationText\">Close</span>\n"
                + "\t\t\t\t</button>\n"
                + "\t\t\t\t<button type=\"button\" style=\""
                + "fill:"
                + close
                + "\" class=\"wp-lightbox-navigation-button wp-lightbox-navigation-button-prev\" data-wp-bind--hidden=\"!state.hasNavigation\" data-wp-on--click=\"actions.showPreviousImage\" data-wp-bind--aria-label=\"state.prevButtonAriaLabel\">\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-icon\" data-wp-bind--hidden=\"!state.hasNavigationIcon\"><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"28\" height=\"28\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M14.6 7l-1.2-1L8 12l5.4 6 1.2-1-4.6-5z\"></path></svg></span>\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-text\" data-wp-bind--hidden=\"!state.hasNavigationText\">Previous</span>\n"
                + "\t\t\t\t</button>\n"
                + "\t\t\t\t<div class=\"lightbox-image-container\">\n"
                + "\t\t\t\t\t<figure data-wp-bind--class=\"state.selectedImage.figureClassNames\" data-wp-bind--style=\"state.figureStyles\">\n"
                + "\t\t\t\t\t\t<img data-wp-bind--alt=\"state.selectedImage.alt\" data-wp-bind--class=\"state.selectedImage.imgClassNames\" data-wp-bind--style=\"state.imgStyles\" data-wp-bind--src=\"state.selectedImage.currentSrc\">\n"
                + "\t\t\t\t\t</figure>\n"
                + "\t\t\t\t</div>\n"
                + "\t\t\t\t<div class=\"lightbox-image-container\">\n"
                + "\t\t\t\t\t<figure data-wp-bind--class=\"state.selectedImage.figureClassNames\" data-wp-bind--style=\"state.figureStyles\">\n"
                + "\t\t\t\t\t\t<img\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--alt=\"state.selectedImage.alt\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--class=\"state.selectedImage.imgClassNames\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--style=\"state.imgStyles\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--src=\"state.enlargedSrc\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--srcset=\"state.enlargedSrcset\"\n"
                + "\t\t\t\t\t\t\tsizes=\"100vw\"\n"
                + "\t\t\t\t\t\t>\n"
                + "\t\t\t\t\t</figure>\n"
                + "\t\t\t\t</div>\n"
                + "\t\t\t\t<button type=\"button\" style=\""
                + "fill:"
                + close
                + "\" class=\"wp-lightbox-navigation-button wp-lightbox-navigation-button-next\" data-wp-bind--hidden=\"!state.hasNavigation\" data-wp-on--click=\"actions.showNextImage\" data-wp-bind--aria-label=\"state.nextButtonAriaLabel\">\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-text\" data-wp-bind--hidden=\"!state.hasNavigationText\">Next</span>\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-icon\" data-wp-bind--hidden=\"!state.hasNavigationIcon\"><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"28\" height=\"28\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M10.6 6L9.4 7l4.6 5-4.6 5 1.2 1 5.4-6z\"></path></svg></span>\n"
                + "\t\t\t\t</button>\n"
                + "\t\t\t\t<div data-wp-text=\"state.ariaLabel\" aria-live=\"polite\" aria-atomic=\"true\" class=\"screen-reader-text\"></div>\n"
                + "\t\t\t\t<div class=\"scrim\" style=\""
                + "background-color: "
                + background
                + "\" aria-hidden=\"true\"></div>\n"
                + "\t\t</div>";
    }

    /**
     * The theme settings the lightbox and the gallery read, switched per test: {@code classic} (the module's classic
     * settings), {@code lb} or {@code lbtop}, as WordPress reports them for the markup comparison's themes ({@code lb}'s
     * global gallery gap is {@code 2rem}).
     */
    @ApplicationScoped
    public static class ThemeSettings implements GlobalSettings {

        private final ClassicGlobalSettings classic = new ClassicGlobalSettings();

        private volatile String theme = "classic";

        void use(String theme) {
            this.theme = theme;
        }

        @Override
        public JsonNode settings() {
            ObjectNode settings = (ObjectNode) classic.settings();
            switch (theme) {
                case "lb" ->
                    ((ObjectNode) settings.get("blocks").get("core/image"))
                            .putObject("lightbox")
                            .put("allowEditing", true)
                            .put("enabled", true);
                case "lbtop" -> settings.putObject("lightbox").put("enabled", true);
                default -> {}
            }
            return settings;
        }

        @Override
        public JsonNode styles() {
            ObjectNode styles = (ObjectNode) classic.styles();
            if (theme.equals("lb")) {
                styles.putObject("color").put("background", "#123456").put("text", "red\" onload=\"x");
                ObjectNode blocks =
                        styles.get("blocks") instanceof ObjectNode existing ? existing : styles.putObject("blocks");
                blocks.putObject("core/gallery").putObject("spacing").put("blockGap", "2rem");
            }
            return styles;
        }

        @Override
        public boolean themeHasThemeJson() {
            return !theme.equals("classic");
        }
    }
}
