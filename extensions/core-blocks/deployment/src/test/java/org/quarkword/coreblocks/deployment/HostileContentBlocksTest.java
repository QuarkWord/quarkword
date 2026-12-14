package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Saved content written to make the content blocks' renderers and filters slow or hungry: megabytes of content, a
 * hundred thousand elements, and nesting as deep as the render allows. Each render finishes within {@link Bounded}'s
 * time and allocation bound, on the test's own thread.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class HostileContentBlocksTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(HostileContentBlocksTest.class, CoreRenders.class, Bounded.class, Jdbc.class);

    private static final int MEGABYTE = 1 << 20;

    private static final int ELEMENTS = 100_000;

    /** Block levels: below the render's default depth of 512. */
    private static final int LEVELS = 500;

    @Inject
    BlockRendering rendering;

    @Inject
    Posts posts;

    @Inject
    PostMeta meta;

    @Inject
    SystemIdentity system;

    @Inject
    Terms terms;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private String render(String label, String markup) {
        return Bounded.bounded(label, markup.length(), () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
    }

    @Test
    void megabyteHeading() {
        String text = "a".repeat(MEGABYTE);
        String html = render("a megabyte heading", "<!-- wp:heading --><h2>" + text + "</h2><!-- /wp:heading -->");
        assertThat(html).isEqualTo("<h2 class=\"wp-block-heading\">" + text + "</h2>");
    }

    @Test
    void headingAfterAHundredThousandTags() {
        String tags = "<span>".repeat(ELEMENTS);
        String html = render(
                "a heading after a hundred thousand tags",
                "<!-- wp:heading -->" + tags + "<h2>T</h2><!-- /wp:heading -->");
        assertThat(html).isEqualTo(tags + "<h2 class=\"wp-block-heading\">T</h2>");
    }

    @Test
    void aHundredThousandImagesInAClosedDetailsBlock() {
        String images = "<img src=x>".repeat(ELEMENTS);
        String html = render(
                "a hundred thousand images in closed details",
                "<!-- wp:details --><details class=\"wp-block-details\"><summary>S</summary>" + images
                        + "</details><!-- /wp:details -->");
        assertThat(html).endsWith("<img fetchpriority=\"low\" src=x></details>");
        int count = 0;
        for (int at = html.indexOf("fetchpriority=\"low\"");
                at >= 0;
                at = html.indexOf("fetchpriority=\"low\"", at + 1)) {
            count++;
        }
        assertThat(count).isEqualTo(ELEMENTS);
    }

    @Test
    void hostileShowContentValues() {
        String details = "<details class=\"wp-block-details\"><summary>S</summary><img src=x></details>";
        // a saved array of a hundred thousand items is truthy: the content stays as it is
        String array = "[" + "1,".repeat(ELEMENTS) + "1]";
        String kept = render(
                "a huge showContent array",
                "<!-- wp:details {\"showContent\":" + array + "} -->" + details + "<!-- /wp:details -->");
        assertThat(kept).contains("<img src=x>").doesNotContain("fetchpriority");
        // an object nested as deep as the parser takes is truthy too
        String nested = "{\"a\":".repeat(LEVELS) + "1" + "}".repeat(LEVELS);
        String deep = render(
                "a deeply nested showContent",
                "<!-- wp:details {\"showContent\":" + nested + "} -->" + details + "<!-- /wp:details -->");
        assertThat(deep).contains("<img src=x>").doesNotContain("fetchpriority");
    }

    /**
     * Each level renders its own HTML around its inner levels', as WordPress does, so the work grows with the sum of
     * the levels' outputs: that sum is the bound's unit here.
     */
    @Test
    void nestedListsAsDeepAsTheRenderAllows() {
        // each level of lists is a list holding a list item: LEVELS blocks deep in all
        int lists = LEVELS / 2;
        StringBuilder markup = new StringBuilder();
        StringBuilder opening = new StringBuilder();
        for (int i = 0; i < lists; i++) {
            markup.append("<!-- wp:list --><ul><!-- wp:list-item --><li>").append(i);
            opening.append("<ul class=\"wp-block-list\"><li>").append(i);
        }
        for (int i = 0; i < lists; i++) {
            markup.append("</li><!-- /wp:list-item --></ul><!-- /wp:list -->");
        }
        String expected = opening + "</li></ul>".repeat(lists);
        long rendered = 0;
        int at = 0;
        for (int i = 0; i < lists; i++) {
            int item = expected.indexOf("<li>", at);
            // the list's output, then its item's
            rendered += expected.length() - at - 10L * i;
            rendered += expected.length() - item - 10L * i - 5;
            at = expected.indexOf("<ul", item);
            if (at < 0) {
                break;
            }
        }
        String text = markup.toString();
        String html = Bounded.bounded(
                "lists " + LEVELS + " blocks deep", rendered, () -> CoreRenders.doBlocksOnThisThread(rendering, text));
        assertThat(html).isEqualTo(expected);
    }

    @Test
    void aHundredThousandLinesInAShortcodeBlock() {
        String lines = "line\n".repeat(ELEMENTS);
        String html = render(
                "a hundred thousand lines in a shortcode block",
                "<!-- wp:shortcode -->\n" + lines + "<!-- /wp:shortcode -->");
        assertThat(html).startsWith("<p>line<br />\nline<br />\n").endsWith("line</p>\n");
    }

    /**
     * Typed {@code pre} placeholders that would make {@code wpautop}'s output grow with the square of the text: the
     * block's text is rendered as saved once the output would pass the larger of 16 MiB and 64 × the text (README D17;
     * WordPress builds the paragraphs however long it takes and runs out of memory on text this long).
     */
    @Test
    void shortcodeBlockWhoseParagraphsWouldOutgrowTheLimit() {
        StringBuilder chain = new StringBuilder();
        for (int i = 0; i < 20_000; i++) {
            chain.append("<pre>a<pre wp-pre-tag-").append(i + 1).append("></pre>");
        }
        String text = chain.toString();
        String html = render(
                "a shortcode block of pre placeholders", "<!-- wp:shortcode -->" + text + "<!-- /wp:shortcode -->");
        assertThat(html).isEqualTo(text);
    }

    @Test
    void buttonLinkAfterAHundredThousandTags() {
        String tags = "<span>".repeat(ELEMENTS);
        String html = render(
                "a button link after a hundred thousand tags",
                "<!-- wp:button --><div class=\"wp-block-button\">" + tags + "<a>Go</a></div><!-- /wp:button -->");
        assertThat(html).isEqualTo("<div class=\"wp-block-button\">" + tags + "<a>Go</a></div>");
        // a hundred thousand tags and no link: the button is empty
        String empty = render(
                "a hundred thousand tags without a link",
                "<!-- wp:button --><div class=\"wp-block-button\">" + tags + "</div><!-- /wp:button -->");
        assertThat(empty).isEmpty();
    }

    @Test
    void buttonLinkHoldingAHundredThousandComments() {
        String comments = "<!-- c -->".repeat(ELEMENTS);
        String empty = render(
                "a button link holding a hundred thousand comments",
                "<!-- wp:button --><div class=\"wp-block-button\"><a>" + comments + "</a></div><!-- /wp:button -->");
        assertThat(empty).isEmpty();
        String text = "a".repeat(MEGABYTE);
        String full = render(
                "a megabyte button text after the comments",
                "<!-- wp:button {\"style\":{\"dimensions\":{\"width\":\"50%\"}}} --><div class=\"wp-block-button\"><a>"
                        + comments + text + "</a></div><!-- /wp:button -->");
        assertThat(full)
                .startsWith("<div style=\"--wp--block-button--width: 50;\" class=\"wp-block-button has-custom-width"
                        + " wp-block-button__width wp-block-button__width-50\"><a><!-- c -->")
                .endsWith(text + "</a></div>");
    }

    @Test
    void filePreviewAfterAHundredThousandTags() {
        String tags = "<span>".repeat(ELEMENTS);
        String html = render(
                "a file object after a hundred thousand tags",
                "<!-- wp:file {\"displayPreview\":true} --><div class=\"wp-block-file\">" + tags
                        + "<object></object></div><!-- /wp:file -->");
        assertThat(html)
                .isEqualTo("<div data-wp-interactive=\"core/file\" class=\"wp-block-file\">" + tags
                        + "<object aria-label=\"PDF embed\" data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden>"
                        + "</object></div>");
        // a hundred thousand tags and no object: the content as saved
        String saved = "<div class=\"wp-block-file\">" + tags + "</div>";
        assertThat(render(
                        "a hundred thousand tags without an object",
                        "<!-- wp:file {\"displayPreview\":true} -->" + saved + "<!-- /wp:file -->"))
                .isEqualTo(saved);
    }

    @Test
    void megabyteFileLabel() {
        String label = "a&amp;".repeat(MEGABYTE / 8);
        String html = render(
                "a megabyte file label",
                "<!-- wp:file {\"displayPreview\":true} --><div class=\"wp-block-file\"><object aria-label=\"" + label
                        + "\"></object></div><!-- /wp:file -->");
        assertThat(html)
                .isEqualTo("<div data-wp-interactive=\"core/file\" class=\"wp-block-file\"><object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"Embed of " + label
                        + ".\"></object></div>");
    }

    @Test
    void videoTextAfterAHundredThousandTags() {
        // no attachment is read for an id naming none, whatever the content holds
        String tags = "<span>".repeat(ELEMENTS);
        String saved = "<figure class=\"wp-block-video\">" + tags + "<video src=\"x\"></video></figure>";
        assertThat(render(
                        "a video tag after a hundred thousand tags",
                        "<!-- wp:video {\"id\":1999999999} -->" + saved + "<!-- /wp:video -->"))
                .isEqualTo(saved);
    }

    private static final String BOUND = "\"id\":8,\"metadata\":{\"bindings\":{\"id\":{\"source\":\"core/post-meta\"}}}";

    @Test
    void megabyteImage() {
        String alt = "a".repeat(MEGABYTE);
        String saved = "<figure class=\"wp-block-image\"><img src=\"x\" alt=\"" + alt + "\" class=\"wp-image-7\"/>";
        String html = render(
                "a megabyte image alt",
                "<!-- wp:image {" + BOUND + ",\"data-id\":\"7\"} -->" + saved
                        + "<figcaption></figcaption></figure><!-- /wp:image -->");
        assertThat(html)
                .isEqualTo("<figure class=\"wp-block-image\"><img data-id=\"8\" src=\"x\" alt=\"" + alt
                        + "\" class=\"wp-image-8\"/></figure>");
    }

    @Test
    void imageAfterAHundredThousandTagsAndTextWithoutAnImage() {
        String tags = "<span>".repeat(ELEMENTS);
        String saved = "<figure class=\"wp-block-image\">" + tags + "<img src=\"x\"/></figure>";
        assertThat(render("an img after a hundred thousand tags", "<!-- wp:image -->" + saved + "<!-- /wp:image -->"))
                .isEqualTo(saved);
        // a hundred thousand tags and a megabyte of < without an img: nothing
        String noImage = "<im<i<".repeat(ELEMENTS) + "<".repeat(MEGABYTE);
        assertThat(render("text without an img", "<!-- wp:image -->" + noImage + "<!-- /wp:image -->"))
                .isEmpty();
        // nested a hundred thousand elements deep: the tag processor reads it flat
        String nested = "<span>".repeat(ELEMENTS) + "<img src=\"x\"/>" + "</span>".repeat(ELEMENTS);
        assertThat(render(
                        "an img a hundred thousand elements deep", "<!-- wp:image -->" + nested + "<!-- /wp:image -->"))
                .isEqualTo(nested);
    }

    @Test
    void imageCaptionsOfAHundredThousandTokens() {
        String img = "<figure class=\"wp-block-image\"><img src=\"x\"/>";
        // a hundred thousand comments: cut
        String comments = "<figcaption>" + "<!-- c -->".repeat(ELEMENTS) + "</figcaption>";
        assertThat(render(
                        "a caption of a hundred thousand comments",
                        "<!-- wp:image -->" + img + comments + "</figure><!-- /wp:image -->"))
                .isEqualTo(img + "</figure>");
        // a hundred thousand comments, then text: kept
        String kept = "<figcaption>" + "<!-- c -->".repeat(ELEMENTS) + "x</figcaption>";
        assertThat(render(
                        "a caption of a hundred thousand comments and text",
                        "<!-- wp:image -->" + img + kept + "</figure><!-- /wp:image -->"))
                .isEqualTo(img + kept + "</figure>");
        // a hundred thousand images: only the first is read
        String images = "<img src=\"x\" class=\"wp-image-7\">".repeat(ELEMENTS);
        String many = render(
                "a hundred thousand images",
                "<!-- wp:image {" + BOUND + "} --><figure>" + images + "</figure><!-- /wp:image -->");
        assertThat(many).startsWith("<figure><img src=\"x\" class=\"wp-image-8\"><img src=\"x\" class=\"wp-image-7\">");
        assertThat(many).hasSize(images.length() + "<figure></figure>".length());
    }

    @Test
    void imageClassOfAHundredThousandIds() {
        String ids = "wp-image-7 ".repeat(ELEMENTS) + "wp-image-" + "9".repeat(MEGABYTE);
        String html = render(
                "a class of a hundred thousand image ids",
                "<!-- wp:image {" + BOUND + "} --><figure><img src=\"x\" class=\"" + ids
                        + "\"></figure><!-- /wp:image -->");
        assertThat(html)
                .isEqualTo(
                        "<figure><img src=\"x\" class=\"" + "wp-image-8 ".repeat(ELEMENTS) + "wp-image-8\"></figure>");
    }

    @Test
    void galleryShufflingAHundredThousandFigures() {
        String figures = "<figure class=\"wp-block-image\">x</figure>".repeat(ELEMENTS);
        String html = render(
                "a hundred thousand figures shuffled",
                "<!-- wp:gallery {\"randomOrder\":true} --><figure class=\"wp-block-gallery\">" + figures
                        + "</figure><!-- /wp:gallery -->");
        String wrapper =
                "<figure class=\"wp-block-gallery wp-block-gallery-1 is-layout-flex wp-block-gallery-is-layout-flex\"></figure>";
        assertThat(html).hasSize(figures.length() + wrapper.length());
        // openers that share one '>', and figures that never close, are each read once
        String openers = "<figure ".repeat(ELEMENTS) + "class=\"wp-block-image\">" + "<figure x>".repeat(ELEMENTS);
        String kept = render(
                "a hundred thousand figure openers before one '>'",
                "<!-- wp:gallery {\"randomOrder\":true} --><div>" + openers + "</div><!-- /wp:gallery -->");
        assertThat(kept).endsWith(openers + "</div>");
        String words = "<figure class=\"" + "xwp-block-image ".repeat(ELEMENTS) + "\">x</figure>";
        assertThat(render(
                        "an opener of a hundred thousand near-words",
                        "<!-- wp:gallery {\"randomOrder\":true} --><div>" + words.repeat(2)
                                + "</div><!-- /wp:gallery -->"))
                .endsWith(words.repeat(2) + "</div>");
    }

    @Test
    void galleryOfAHundredThousandKeyedFiguresAndMegabyteGaps() {
        // one lightbox image, then a hundred thousand figures whose key names no image: each is read once
        String image = "<!-- wp:image {\"id\":1999999999,\"lightbox\":{\"enabled\":true}} --><figure"
                + " class=\"wp-block-image\"><img src=\"x\" alt=\"\"/></figure><!-- /wp:image -->";
        String keyed = "<figure data-wp-key=\"k\"></figure>".repeat(ELEMENTS);
        String html = render(
                "a gallery of a hundred thousand keyed figures",
                "<!-- wp:gallery --><figure class=\"wp-block-gallery\">" + image + keyed
                        + "</figure><!-- /wp:gallery -->");
        assertThat(html).startsWith("<figure data-wp-context=").endsWith(keyed + "</figure>");
        // a megabyte gap, as text and as a preset
        for (String gap : List.of(
                "a".repeat(MEGABYTE), "var:preset|spacing|" + "a|".repeat(MEGABYTE / 2), "(".repeat(MEGABYTE))) {
            render(
                    "a megabyte gap",
                    "<!-- wp:gallery {\"style\":{\"spacing\":{\"blockGap\":\"" + gap
                            + "\"}}} --><figure class=\"wp-block-gallery\"></figure><!-- /wp:gallery -->");
        }
    }

    @Test
    void galleriesNestedAsDeepAsTheRenderAllows() {
        // each level a gallery: the data, context and navigation passes of each level read its own content once
        int levels = LEVELS / 2;
        String markup = "<!-- wp:gallery --><figure class=\"wp-block-gallery\">".repeat(levels)
                + "<!-- wp:image {\"id\":5} --><figure class=\"wp-block-image\"><img src=\"x\"/></figure><!-- /wp:image -->"
                + "</figure><!-- /wp:gallery -->".repeat(levels);
        // each level returns its whole content, as in WordPress: the bound is the sum of the levels' outputs
        String once = CoreRenders.doBlocksOnThisThread(rendering, markup);
        long rendered = 0;
        int at = once.indexOf("<figure");
        for (int level = 0; level < levels && at >= 0; level++) {
            rendered += once.length() - at - (long) "</figure>".length() * level;
            at = once.indexOf("<figure", at + 1);
        }
        String html = Bounded.bounded(
                "galleries nested " + levels + " deep",
                rendered,
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
        assertThat(html).isEqualTo(once);
        assertThat(html).contains("<img data-id=\"5\" src=\"x\"/>").contains("wp-block-gallery-" + levels + " ");
    }

    /** Half of an application worker's 1 MB stack. */
    private static final long HALF_A_WORKER_STACK = 512 * 1024;

    /**
     * The stack a render at the render depth may take: an application worker's 1 MB (the JVM's default) less 256 KB
     * kept for the frames under the render in production (Vert.x, RESTEasy, a template's re-entries). Blocks nested as
     * deep as the render allows take more than half a worker's stack: about 520 KB for 498 blocks once C1 compiles the
     * render (1 KB a block), about 310 KB while it is interpreted, both before the JVM's guard zones (96 KB on Linux
     * x64). The margin was measured with C1 only ({@code -XX:TieredStopAtLevel=1}, the test runs' setting); C2's
     * frames, which production reaches once warm, were smaller in an earlier measure.
     */
    private static final long DEPTH_STACK = 768 * 1024;

    /**
     * Accordions nested as deep as the render allows (each level an accordion, its item and the item's panel), rendered
     * on the {@link #DEPTH_STACK}. It runs first in its class, which has a JVM of its own: the first render is the
     * first of the JVM, so the deep path runs mostly interpreted, as on the first request after start-up; the second
     * runs compiled, which takes the most stack. Each level reads its own output once for its directives and once for
     * its images, as WordPress does: the bound is the sum of the levels' outputs.
     */
    @Test
    @Order(1)
    void nestedAccordionsAsDeepAsTheRenderAllows() {
        int levels = LEVELS / 3;
        String text = nestedAccordions(levels);
        String html = Bounded.boundedOnStack(
                "accordions " + levels * 3 + " blocks deep, first render",
                (long) text.length() * levels,
                DEPTH_STACK,
                () -> CoreRenders.doBlocksOnThisThread(rendering, text));
        // the innermost item draws the first id, the outermost the last
        String toggle = "\" class=\"wp-block-accordion-heading__toggle\">";
        assertThat(html).contains("id=\"accordion-item-1" + toggle + (levels - 1) + "</button>");
        assertThat(html).contains("id=\"accordion-item-" + levels + toggle + "0</button>");
        int low = 0;
        for (int at = html.indexOf("fetchpriority=\"low\"");
                at >= 0;
                at = html.indexOf("fetchpriority=\"low\"", at + 1)) {
            low++;
        }
        // an image inside n closed items is given its low priority n times, in the one place
        assertThat(low).isEqualTo(levels);
        // and again on a warm JVM
        String again = Bounded.boundedOnStack(
                "accordions " + levels * 3 + " blocks deep",
                (long) text.length() * levels,
                DEPTH_STACK,
                () -> CoreRenders.doBlocksOnThisThread(rendering, text));
        assertThat(again).isEqualTo(html);

        // 600 blocks, past the render depth: the levels beyond it render nothing, the outer ones keep their directives
        int tooDeep = 200;
        String deeper = nestedAccordions(tooDeep);
        String cut = Bounded.boundedOnStack(
                "accordions " + tooDeep * 3 + " blocks deep",
                (long) deeper.length() * tooDeep,
                DEPTH_STACK,
                () -> CoreRenders.doBlocksOnThisThread(rendering, deeper));
        assertThat(cut).doesNotContain(">" + (tooDeep - 1) + "</button>");
        assertThat(cut).contains(toggle + "0</button>").contains(toggle + "1</button>");
    }

    /** {@code levels} accordions, each holding an item whose panel holds an image and the next level. */
    private static String nestedAccordions(int levels) {
        StringBuilder markup = new StringBuilder();
        for (int i = 0; i < levels; i++) {
            markup.append(
                            "<!-- wp:accordion --><div class=\"wp-block-accordion\"><!-- wp:accordion-item --><div"
                                    + " class=\"wp-block-accordion-item\"><h3><button class=\"wp-block-accordion-heading__toggle\">")
                    .append(i)
                    .append("</button></h3><!-- wp:accordion-panel --><div class=\"wp-block-accordion-panel\"><img"
                            + " src=x>");
        }
        for (int i = 0; i < levels; i++) {
            markup.append("</div><!-- /wp:accordion-panel --></div><!-- /wp:accordion-item --></div>"
                    + "<!-- /wp:accordion -->");
        }
        return markup.toString();
    }

    @Test
    void aHundredThousandImagesInAClosedAccordionItem() {
        String images = "<img src=x>".repeat(ELEMENTS);
        String html = render(
                "a hundred thousand images in a closed accordion item",
                "<!-- wp:accordion-item --><div class=\"wp-block-accordion-item\">" + images
                        + "</div><!-- /wp:accordion-item -->");
        assertThat(html).endsWith("<img fetchpriority=\"low\" src=x></div>");
        assertThat(html.length())
                .isEqualTo(images.length()
                        + ELEMENTS * " fetchpriority=\"low\"".length()
                        + "<div class=\"wp-block-accordion-item is-layout-flow wp-block-accordion-item-is-layout-flow\"></div>"
                                .length());
    }

    @Test
    void accordionItemOfAHundredThousandTogglesWithoutAPanel() {
        String toggles = "<b class=\"wp-block-accordion-heading__toggle\">t</b>".repeat(ELEMENTS);
        String saved = "<div class=\"wp-block-accordion-item\">" + toggles + "</div>";
        String html = render(
                "an accordion item of a hundred thousand toggles",
                "<!-- wp:accordion-item {\"openByDefault\":true} -->" + saved + "<!-- /wp:accordion-item -->");
        // no panel: no directive
        assertThat(html)
                .isEqualTo(
                        "<div class=\"wp-block-accordion-item is-layout-flow wp-block-accordion-item-is-layout-flow\">"
                                + toggles + "</div>");
        // a megabyte of text, then the three: they get their directives
        String text = "a".repeat(MEGABYTE);
        String found = render(
                "an accordion item after a megabyte of text",
                "<!-- wp:accordion --><div class=\"wp-block-accordion\">" + text + "<!-- wp:accordion-item --><p"
                        + " class=\"wp-block-accordion-item\">" + text
                        + "<b class=\"wp-block-accordion-heading__toggle\">"
                        + "</b><i class=\"wp-block-accordion-panel\">" + text + "</i></p><!-- /wp:accordion-item -->"
                        + "</div><!-- /wp:accordion -->");
        assertThat(found).contains("id=\"accordion-item-1-panel\"").endsWith(text + "</i></p></div>");
    }

    @Test
    void tabsOfAHundredThousandPanelsAndButtons() {
        // the list is built once, each panel takes its index from its block's counter, each button its id: one pass
        String buttons = "<button>t</button>".repeat(ELEMENTS);
        String panels = ("<!-- wp:tab-panel --><section class=\"wp-block-tab-panel\">p</section>"
                        + "<!-- /wp:tab-panel -->")
                .repeat(ELEMENTS);
        String markup =
                "<!-- wp:tabs --><div class=\"wp-block-tabs\"><!-- wp:tab-list --><div class=\"wp-block-tab-list\">"
                        + buttons
                        + "</div><!-- /wp:tab-list --><!-- wp:tab-panels --><div class=\"wp-block-tab-panels\">"
                        + panels + "</div><!-- /wp:tab-panels --></div><!-- /wp:tabs -->";
        String html = Bounded.bounded(
                "tabs of a hundred thousand panels and buttons",
                // each panel's output is read again by the tabs block's opener pass
                (long) markup.length() * 3,
                // 200,001 blocks, each through the whole render pipeline: about 2.2 s on a developer machine and
                // 10 s on a CI runner (four processors shared by four module builds, C1 only), the common limit
                Duration.ofSeconds(30),
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
        String last = "tabs_1-tab-" + (ELEMENTS - 1);
        assertThat(html)
                .contains("aria-controls=\"" + last + "\"")
                .contains("id=\"tab__" + last + "\"")
                .contains("aria-labelledby=\"tab__" + last + "\"")
                .contains(" id=\"" + last + "\"")
                .doesNotContain("tabs_1-tab-" + ELEMENTS + "\"");
    }

    @Test
    void megabyteAnchorsAndLabel() {
        String anchor = "a".repeat(MEGABYTE);
        String markup = "<!-- wp:tabs {\"anchor\":\"" + anchor + "\"} --><div class=\"wp-block-tabs\"><!-- wp:tab-list"
                + " {\"ariaLabel\":\"" + "<b>x</b>".repeat(MEGABYTE / 8) + "\"} --><div class=\"wp-block-tab-list\">"
                + "<button>t</button></div><!-- /wp:tab-list --><!-- wp:tab-panels --><div"
                + " class=\"wp-block-tab-panels\"><!-- wp:tab-panel {\"anchor\":\"" + anchor + "b\"} --><section"
                + " class=\"wp-block-tab-panel\">p</section><!-- /wp:tab-panel --></div><!-- /wp:tab-panels --></div>"
                + "<!-- /wp:tabs -->";
        String html = render("megabyte tabs anchors and label", markup);
        assertThat(html)
                .contains("aria-label=\"" + "x".repeat(MEGABYTE / 8) + "\"")
                .contains("aria-controls=\"" + anchor + "b\"")
                .contains("id=\"" + anchor + "-tab-0\"");
    }

    @Test
    void tabsNestedAsDeepAsTheRenderAllows() {
        // each level a tabs block, its panels and a panel holding the next level: 498 blocks, below the render depth
        int levels = LEVELS / 3;
        StringBuilder markup = new StringBuilder();
        for (int i = 0; i < levels; i++) {
            markup.append("<!-- wp:tabs --><div class=\"wp-block-tabs\"><!-- wp:tab-panels --><div"
                    + " class=\"wp-block-tab-panels\"><!-- wp:tab-panel --><section class=\"wp-block-tab-panel\">");
        }
        for (int i = 0; i < levels; i++) {
            markup.append("</section><!-- /wp:tab-panel --></div><!-- /wp:tab-panels --></div><!-- /wp:tabs -->");
        }
        String text = markup.toString();
        // each level's opener and panel passes read its own output: the bound is the sum of the levels' outputs
        String html = Bounded.boundedOnStack(
                "tabs " + levels * 3 + " blocks deep",
                (long) text.length() * levels * 2,
                DEPTH_STACK,
                () -> CoreRenders.doBlocksOnThisThread(rendering, text));
        // the outermost block draws the first id, before its inner blocks; each level's panel is its block's first
        assertThat(html).contains("id=\"tabs_1-tab-0\"").contains("id=\"tabs_" + levels + "-tab-0\"");
        assertThat(html).doesNotContain("-tab-1\"");
    }

    /** A published page whose {@code footnotes} meta is {@code notes}, stored as given. */
    private PostSnapshot footnotesPage(String notes) throws Exception {
        PostSnapshot page = system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title("Notes")
                .build()));
        system.call(() -> meta.update(page.id(), "footnotes", TextNode.valueOf(notes)));
        return page;
    }

    private String footnotes(String label, String notes) throws Exception {
        PostSnapshot page = footnotesPage(notes);
        return Bounded.bounded(
                label,
                notes.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, "<!-- wp:footnotes /-->", page.renderPost()));
    }

    @Test
    void footnotesOfAHundredThousandEntries() throws Exception {
        String entry = "{\"id\":\"n\",\"content\":\"<em>c</em>\"}";
        String html = footnotes("a hundred thousand footnotes", "[" + (entry + ",").repeat(ELEMENTS - 1) + entry + "]");
        assertThat(html)
                .startsWith("<ol class=\"wp-block-footnotes\"><li id=\"n\"><em>c</em> <a href=\"#n-link\"")
                .contains("aria-label=\"Jump to footnote reference " + ELEMENTS + "\"")
                .endsWith("</a></li></ol>");
        // a hundred thousand entries that are skipped, then one footnote
        String skipped = footnotes(
                "a hundred thousand skipped entries",
                "[" + "\"x\",{\"id\":\"s\",\"content\":[1]},".repeat(ELEMENTS / 2) + entry + "]");
        assertThat(skipped).contains("reference 1\"").doesNotContain("reference 2\"");
    }

    @Test
    void fiveMegabyteFootnotesMeta() throws Exception {
        String text = "a".repeat(5 * MEGABYTE);
        String html = footnotes(
                "a five-megabyte footnote", "[{\"id\":\"" + text + "\",\"content\":\"<b>" + text + "</b>\"}]");
        assertThat(html)
                .isEqualTo("<ol class=\"wp-block-footnotes\"><li id=\"" + text + "\"><b>" + text + "</b> <a href=\"#"
                        + text + "-link\" aria-label=\"Jump to footnote reference 1\">\u21A9\uFE0E</a></li></ol>");
        // content nested deep and many tags in one footnote, and JSON nested far beyond PHP's depth
        String deep = "<div>".repeat(LEVELS) + "x" + "</div>".repeat(LEVELS);
        assertThat(footnotes("a footnote of deep markup", "[{\"id\":\"d\",\"content\":\"" + deep + "\"}]"))
                .contains("<li id=\"d\">" + deep + " <a");
        String tags = "<span>".repeat(ELEMENTS);
        assertThat(footnotes("a footnote of a hundred thousand tags", "[{\"id\":\"t\",\"content\":\"" + tags + "\"}]"))
                .startsWith("<ol class=\"wp-block-footnotes\"><li id=\"t\"><span>");
        assertThat(footnotes("JSON nested a hundred thousand deep", "[".repeat(ELEMENTS) + "]".repeat(ELEMENTS)))
                .isEmpty();
    }

    private PostSnapshot post(String content, String excerpt) throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Large")
                .content(content)
                .excerpt(excerpt)
                .build()));
    }

    private String excerpt(String label, PostSnapshot post, String markup) {
        long size = post.content().length() + post.excerpt().length() + markup.length();
        return Bounded.boundedOnStack(
                label,
                size,
                HALF_A_WORKER_STACK,
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup, post.renderPost()));
    }

    private static final String EXCERPT_OPEN =
            "<div class=\"wp-block-post-excerpt\"><p class=\"wp-block-post-excerpt__excerpt\">";

    @Test
    void excerptGeneratedFromFiveMegabytesOfAMillionWords() throws Exception {
        String words = "word ".repeat(1_000_000);
        PostSnapshot post = post("<!-- wp:paragraph -->\n<p>" + words + "</p>\n<!-- /wp:paragraph -->", "");
        String html = excerpt("an excerpt generated from a million words", post, "<!-- wp:post-excerpt /-->");
        assertThat(html).isEqualTo(EXCERPT_OPEN + "word ".repeat(54) + "word&hellip; </p></div>");
    }

    @Test
    void excerptGeneratedFromAFiveMegabyteWord() throws Exception {
        String word = "a".repeat(5 * MEGABYTE);
        PostSnapshot post = post(word, "");
        String html = excerpt("an excerpt generated from a five-megabyte word", post, "<!-- wp:post-excerpt /-->");
        assertThat(html).isEqualTo(EXCERPT_OPEN + word + " </p></div>");
    }

    /** A stored excerpt as large as MySQL's excerpt column (WordPress's too) holds: 64 KB. */
    @Test
    void storedExcerptOfSevenThousandMarkedUpWords() throws Exception {
        String words = "<b>w</b> ".repeat(7_000);
        PostSnapshot post = post("<p>Body.</p>", words);
        String html = excerpt(
                "a stored excerpt of seven thousand marked-up words",
                post,
                "<!-- wp:post-excerpt {\"excerptLength\":-1,\"moreText\":\"M\",\"showMoreOnNewLine\":false} /-->");
        assertThat(html)
                .startsWith(
                        EXCERPT_OPEN + "w ".repeat(6_998) + "w&hellip; <a class=\"wp-block-post-excerpt__more-link\"")
                .endsWith("\">M</a></p></div>");
    }

    private static final String TIME_OPEN = "<div class=\"wp-block-post-time-to-read\">";

    @Test
    void timeToReadOfAHundredThousandWords() throws Exception {
        PostSnapshot post =
                post("<!-- wp:paragraph -->\n<p>" + "word ".repeat(ELEMENTS) + "</p>\n<!-- /wp:paragraph -->", "");
        String html = excerpt(
                "the time to read a hundred thousand words",
                post,
                "<!-- wp:post-time-to-read /--><!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->"
                        + "<!-- wp:post-time-to-read {\"displayAsRange\":false} /-->");
        assertThat(html)
                .isEqualTo(TIME_OPEN + "423–635 minutes</div>" + TIME_OPEN + "100,000 words</div>" + TIME_OPEN
                        + "529 minutes</div>");
    }

    @Test
    void timeToReadOfAMegabyteOfTagsCommentsAndEntities() throws Exception {
        String content = "<a".repeat(MEGABYTE / 4) + "<!--".repeat(MEGABYTE / 8) + "&a".repeat(MEGABYTE / 4);
        PostSnapshot post = post(content, "");
        String html = excerpt(
                "the time to read a megabyte of unclosed tags, comments and entities",
                post,
                "<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->");
        // the dashes of the openers split the letters into two words; WordPress's comment pattern gives up on this
        // text and counts 0 (lib-wp-formatting D13), smaller texts of this shape count 2 there too
        assertThat(html).isEqualTo(TIME_OPEN + "2 words</div>");
    }

    @Test
    void timeToReadMegabyteAttributes() throws Exception {
        PostSnapshot post = post("<p>Three short words.</p>", "");
        // a megabyte mode is no mode; a megabyte number is infinite, and a megabyte fraction is zero (the default)
        String mode = "x".repeat(MEGABYTE);
        String huge = "1" + "0".repeat(MEGABYTE);
        String tiny = "0." + "0".repeat(MEGABYTE) + "1";
        String html = excerpt(
                "a time to read block with megabyte attributes",
                post,
                "<!-- wp:post-time-to-read {\"displayMode\":\"" + mode + "\"} /-->"
                        + "<!-- wp:post-time-to-read {\"displayAsRange\":false,\"averageReadingSpeed\":\"" + huge
                        + "\"} /-->"
                        + "<!-- wp:post-time-to-read {\"averageReadingSpeed\":" + huge + "} /-->"
                        + "<!-- wp:post-time-to-read {\"averageReadingSpeed\":\"" + tiny + "\"} /-->");
        assertThat(html)
                .isEqualTo(TIME_OPEN + "</div>" + TIME_OPEN + "1 minute</div>" + TIME_OPEN + "1–2 minutes</div>"
                        + TIME_OPEN + "1–2 minutes</div>");
    }

    private static final String BREADCRUMBS = "<!-- wp:breadcrumbs /-->";

    /** Each stored post or term a trail reads, in the allocation bound's unit: about a kilobyte of row and markup. */
    private static final long ROW = 1_000;

    private PostSnapshot page(String title) throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title(title)
                .content("<p>x</p>")
                .build()));
    }

    /** Sets the stored parent of {@code post} to {@code parent} directly, as no API would write a loop. */
    private void parent(PostSnapshot post, PostSnapshot parent) {
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set parent_id = ? where id = ?",
                        parent.id().value(),
                        post.id().value()))
                .isEqualTo(1);
    }

    private String breadcrumbs(String label, long rows, PostSnapshot post) {
        return Bounded.boundedOnStack(
                label,
                rows * ROW,
                HALF_A_WORKER_STACK,
                () -> CoreRenders.doBlocksOnThisThread(rendering, BREADCRUMBS, post.renderPost()));
    }

    private static int items(String html) {
        int count = 0;
        for (int at = html.indexOf("<li>"); at >= 0; at = html.indexOf("<li>", at + 1)) {
            count++;
        }
        return count;
    }

    @Test
    void breadcrumbsOfAPageFiveHundredDeep() throws Exception {
        List<PostSnapshot> pages = new ArrayList<>();
        for (int i = 0; i < LEVELS; i++) {
            pages.add(page("Level " + i));
        }
        // written directly: each save through the API walks the whole chain above it
        for (int i = 1; i < LEVELS; i++) {
            parent(pages.get(i), pages.get(i - 1));
        }
        String html = breadcrumbs("breadcrumbs of a page 500 deep", LEVELS, pages.get(LEVELS - 1));
        // home, the 499 ancestors farthest first, then the page
        assertThat(items(html)).isEqualTo(LEVELS + 1);
        assertThat(html.indexOf(">Level 0</a>")).isLessThan(html.indexOf(">Level 1</a>"));
        assertThat(html).endsWith("<li><span aria-current=\"page\">Level " + (LEVELS - 1) + "</span></li></ol></nav>");
    }

    @Test
    void breadcrumbsOfAPostInACategoryFiveHundredDeep() throws Exception {
        List<TermSnapshot> categories = new ArrayList<>();
        for (int i = 0; i < LEVELS; i++) {
            String name = "Depth " + i;
            categories.add(system.call(() ->
                    terms.create("category", TermChanges.builder().name(name).build())));
        }
        for (int i = 1; i < LEVELS; i++) {
            assertThat(Jdbc.update(
                            dataSource,
                            "update qw_term set parent_id = ? where id = ?",
                            categories.get(i - 1).id().value(),
                            categories.get(i).id().value()))
                    .isEqualTo(1);
        }
        PostSnapshot post = post("<p>x</p>", "");
        TermSnapshot deepest = categories.get(LEVELS - 1);
        system.call(() -> terms.setPostTerms(post.id(), "category", List.of(TermRef.id(deepest.id())), false));
        String html = breadcrumbs("breadcrumbs of a post in a category 500 deep", LEVELS, post);
        // home, the category's 499 ancestors and the category, then the post
        assertThat(items(html)).isEqualTo(LEVELS + 2);
        assertThat(html.indexOf(">Depth 0</a>")).isLessThan(html.indexOf(">Depth 1</a>"));
        assertThat(html).contains(">Depth " + (LEVELS - 1) + "</a></li><li><span aria-current=\"page\">Large</span>");
    }

    @Test
    void breadcrumbsEndWhereStoredParentsLoop() throws Exception {
        PostSnapshot a = page("Loop A");
        PostSnapshot b = page("Loop B");
        PostSnapshot c = page("Loop C");
        PostSnapshot d = page("Below the loop");
        // C under B under A under C, and D under A
        parent(a, c);
        parent(b, a);
        parent(c, b);
        parent(d, a);
        String looped = breadcrumbs("breadcrumbs of a page in a loop of parents", 4, c);
        // the walk stops when it comes back to the page itself
        assertThat(items(looped)).isEqualTo(4);
        assertThat(looped)
                .contains(">Loop A</a></li><li><a href=")
                .contains(">Loop B</a></li><li><span aria-current=\"page\">Loop C</span>");
        String below = breadcrumbs("breadcrumbs of a page under a loop of parents", 4, d);
        // and at a page it has already listed
        assertThat(items(below)).isEqualTo(5);
        assertThat(below)
                .contains(">Loop B</a></li><li><a href=")
                .contains(">Loop C</a></li><li><a href=")
                .contains(">Loop A</a></li><li><span aria-current=\"page\">Below the loop</span>");

        // two categories each the other's parent
        TermSnapshot x = system.call(() ->
                terms.create("category", TermChanges.builder().name("Cycle X").build()));
        TermSnapshot y = system.call(() ->
                terms.create("category", TermChanges.builder().name("Cycle Y").build()));
        Jdbc.update(dataSource, "update qw_term set parent_id = ? where id = ?", y.id().value(), x.id().value());
        Jdbc.update(dataSource, "update qw_term set parent_id = ? where id = ?", x.id().value(), y.id().value());
        PostSnapshot post = post("<p>x</p>", "");
        system.call(() -> terms.setPostTerms(post.id(), "category", List.of(TermRef.id(x.id())), false));
        String cycled = breadcrumbs("breadcrumbs of a post in a loop of categories", 4, post);
        // the term's ancestors stop at the first one met again: X's parent Y, then Y's parent X
        assertThat(items(cycled)).isEqualTo(5);
        assertThat(cycled)
                .contains(">Cycle X</a></li><li><a href=")
                .contains(">Cycle Y</a></li><li><a href=")
                .endsWith(">Cycle X</a></li><li><span aria-current=\"page\">Large</span></li></ol></nav>");
    }
}
