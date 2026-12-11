package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * Saved attributes written to break out of the markup a core block renders: an author without {@code unfiltered_html}
 * saves values that would close an attribute, open an element or add a CSS declaration. The page never gains an
 * element, an attribute or a declaration beyond those the block documents: each render has the saved markup's tags
 * with their attribute names (plus the attributes the block adds), and the {@code style} the block writes holds exactly
 * the expected declarations. Each render, and each oversized value, stays within {@link Bounded}'s bound.
 */
class HostileAttributesTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            HostileAttributesTest.class, CoreRenders.class, Bounded.class, ButtonTest.class, IconTest.class);

    private static final int MEGABYTE = 1 << 20;

    private static final int ELEMENTS = 100_000;

    /** The saved button the width cases share. */
    private static final String BUTTON =
            "<div class=\"wp-block-button\" style=\"margin:0\">" + ButtonTest.LINK + "</div>";

    @Inject
    BlockRendering rendering;

    /**
     * One saved block: its markup, the tags expected after the render (each as {@link #tags} writes it: the saved
     * markup's tags with the attributes the block documents added) and the properties of the first tag's style after
     * the render, in order.
     */
    record Case(String label, String markup, List<String> expectedTags, List<String> firstStyle) {}

    private static Case buttonWidth(String json, List<String> style) {
        boolean added = !style.equals(List.of("margin"));
        return new Case(
                "button width " + json,
                "<!-- wp:button " + ButtonTest.width(json) + " -->" + BUTTON + "<!-- /wp:button -->",
                added ? withFirst(tags(BUTTON), "style") : tags(BUTTON),
                style);
    }

    /** A file block with a preview whose object holds the saved {@code aria-label} attribute text. */
    private static Case fileLabel(String label) {
        String saved = "<div class=\"wp-block-file\"><object data=\"http://example.org/doc.pdf\"" + label
                + "></object><a href=\"http://example.org/doc.pdf\">doc</a></div>";
        List<String> expected = withFirst(tags(saved), "data-wp-interactive");
        String object = expected.get(1);
        for (String attribute : List.of("aria-label", "data-wp-bind--hidden", "hidden")) {
            object = withAttribute(object, attribute);
        }
        expected.set(1, object);
        return new Case(
                "file label" + label,
                "<!-- wp:file {\"displayPreview\":true} -->" + saved + "<!-- /wp:file -->",
                expected,
                List.of());
    }

    private static List<Case> cases() {
        List<String> none = List.of("margin");
        List<String> width = List.of("width", "margin");
        List<Case> cases = new ArrayList<>();
        // a declaration added after the width, or a rule broken out of: the whole width is left out
        cases.add(buttonWidth("\"1px;background:url(//x)\"", none));
        cases.add(buttonWidth("\"1px}a{b:c\"", none));
        cases.add(buttonWidth("\"1px;}x{color:red\"", none));
        cases.add(buttonWidth("\"1px);color:red\"", none));
        cases.add(buttonWidth("\"\\\"a\\n;color:red\"", none));
        // backslash sequences: CSS escapes, an escaped semicolon, a trailing backslash
        cases.add(buttonWidth("\"1px\\\\;color:red\"", none));
        cases.add(buttonWidth("\"\\\\3b color:red\"", none));
        cases.add(buttonWidth("\"1px\\\\\"", none));
        cases.add(buttonWidth("\"\\\\\\\"><script>\"", none));
        // a value that closes the attribute is escaped as an attribute value, as WordPress writes it: one declaration
        // whose string runs to the end, so the saved one after it is part of it
        cases.add(buttonWidth("\"\\\"><script>\"", List.of("width")));
        // a ';' anywhere, even inside a string, leaves the width out: safecss ends a declaration at each one
        cases.add(buttonWidth("\"'a;b\"", none));
        cases.add(buttonWidth("\"'><script>alert(1)</script>\"", none));
        // a percentage is written as the number PHP reads, and a preset slug in kebab case
        cases.add(buttonWidth("\"\\\"><x;y:z%\"", List.of("--wp--block-button--width", "margin")));
        cases.add(buttonWidth("\"var:preset|dimension|\\\"><x;y:z\"", width));
        cases.add(buttonWidth("\"var:preset|dimension|)};x{\"", width));
        // a file label that would close the attribute or open an element is written escaped, inside "Embed of …."
        cases.add(fileLabel(" aria-label=\"&quot;&gt;&lt;script&gt;\""));
        cases.add(fileLabel(" aria-label='\"><script>alert(1)</script>'"));
        cases.add(fileLabel(" aria-label=\"&#34; onerror=&#34;x\""));
        cases.add(fileLabel(" aria-label=\"x\" aria-label=\"\"><img src=x onerror=y>\""));
        cases.add(fileLabel(" aria-label=\"\u0000\u2028&amp;lt;b&gt;\""));
        return cases;
    }

    private String render(String label, String markup) {
        return Bounded.bounded(label, markup.length(), () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
    }

    /**
     * The button width and file label cases of {@link #cases}: no saved value adds a tag, an attribute or a declaration.
     * The cover, media-text, image, lightbox, gallery, accordion, tabs and icon attributes have tests of their own below.
     */
    @Test
    void savedAttributesNeverAddMarkupOrDeclarations() {
        for (Case c : cases()) {
            String html = render(c.label(), c.markup());
            assertThat(tags(html))
                    .as("tags and attribute names of %s: %s", c.label(), html)
                    .isEqualTo(c.expectedTags());
            HtmlTagProcessor first = new HtmlTagProcessor(html);
            assertThat(first.nextTag()).isTrue();
            String style = first.getAttribute("style");
            assertThat(properties(style == null ? "" : style))
                    .as("declarations of %s: %s", c.label(), html)
                    .isEqualTo(c.firstStyle());
        }
    }

    /**
     * One saved icon: the attribute members after its name, the tags expected after the render (as {@link #tags}
     * writes them) and the properties of the {@code svg} tag's style, in order.
     */
    record IconCase(String attributes, List<String> expectedTags, List<String> svgStyle) {}

    private static IconCase icon(String attributes, String wrapper, String svg, List<String> svgStyle) {
        return new IconCase(attributes, List.of("DIV " + wrapper, "SVG " + svg, "PATH d"), svgStyle);
    }

    private static List<IconCase> iconCases() {
        String hidden = "aria-hidden,focusable,viewbox,xmlns";
        String styled = "aria-hidden,focusable,style,viewbox,xmlns";
        String styledClass = "aria-hidden,class,focusable,style,viewbox,xmlns";
        List<IconCase> cases = new ArrayList<>();
        // a width that breaks out of its rule: the style engine's sanitiser keeps the width alone
        cases.add(icon("\"style\":{\"dimensions\":{\"width\":\"1px;}x{\"}}", "class", styled, List.of("width")));
        cases.add(icon(
                "\"style\":{\"spacing\":{\"padding\":\"1px;}</style><script>\"}}",
                "class",
                styled,
                List.of("padding")));
        // a value that closes the attribute is escaped as an attribute value
        cases.add(icon(
                "\"style\":{\"border\":{\"width\":\"1px\\\"><script>\"}}", "class", styled, List.of("border-width")));
        // a second declaration inside a style value is written as WordPress's style engine writes it, as for the
        // same value of any block's colour, border, spacing or dimensions support
        cases.add(icon(
                "\"style\":{\"dimensions\":{\"width\":\"1px;color:red\"}}",
                "class",
                styled,
                List.of("width", "color")));
        // a hostile preset slug becomes a kebab-case name in the class and the custom property
        cases.add(icon("\"textColor\":\"a b\\\"x\"", "class", styledClass, List.of("color")));
        cases.add(icon("\"textColor\":\"x\\\" onload=\\\"y\"", "class", styledClass, List.of("color")));
        cases.add(icon(
                "\"backgroundColor\":\"\\\"><script>\",\"borderColor\":\"}x{\"",
                "class",
                styledClass,
                List.of("background-color")));
        // a label, a class name and an anchor that would close the attribute are escaped
        cases.add(icon(
                "\"ariaLabel\":\"\\\"><script>alert(1)</script>\"",
                "class",
                "aria-label,role,viewbox,xmlns",
                List.of()));
        cases.add(icon("\"className\":\"x\\\" onclick=\\\"y\"", "class", hidden, List.of()));
        cases.add(icon("\"anchor\":\"\\\"><img src=x onerror=y>\"", "class,id", hidden, List.of()));
        // a rotation the number schema rejects adds nothing
        cases.add(icon("\"rotation\":\"90deg;color:red\"", "class", hidden, List.of()));
        return cases;
    }

    @Test
    void savedCoverAttributesNeverAddMarkup() {
        String saved = "<div class=\"wp-block-cover\"><span aria-hidden=\"true\" class=\"wp-block-cover__background"
                + " has-background-dim\" style=\"background-color:red\"></span><figure class=\"wp-block-embed\">u</figure>"
                + "<div class=\"wp-block-cover__inner-container\"><p>T</p></div></div>";
        // overlay colours and gradients are saved markup the render leaves alone; without a post, a provider or a
        // number, the background, the focal point and the size add nothing
        for (String attributes : List.of(
                "\"customOverlayColor\":\"red;}x{\",\"overlayColor\":\"\\\"><script>\"",
                "\"customGradient\":\"linear-gradient(red,blue);}</style><script>\",\"gradient\":\"x\\\" y\"",
                "\"backgroundType\":\"embed-video\",\"url\":\"\\\"><script>alert(1)</script>\"",
                "\"backgroundType\":\"embed-video\",\"url\":\"javascript:alert(1)\"",
                "\"useFeaturedImage\":true,\"hasParallax\":true,\"focalPoint\":{\"x\":\"1px;}x{\",\"y\":\"\\\"><x\"}",
                "\"useFeaturedImage\":true,\"sizeSlug\":\"x\\\" onerror=\\\"y\"")) {
            String markup = "<!-- wp:cover {" + attributes + "} -->" + saved + "<!-- /wp:cover -->";
            String html = render(attributes, markup);
            assertThat(tags(html)).as(attributes).isEqualTo(tags(saved));
            assertThat(html).as(attributes).doesNotContain("<script").doesNotContain("x{");
        }
    }

    @Test
    void savedMediaTextAttributesNeverAddMarkup() {
        String saved = "<div class=\"wp-block-media-text is-stacked-on-mobile is-image-fill\"><figure"
                + " class=\"wp-block-media-text__media\"></figure><div class=\"wp-block-media-text__content\"><p>C</p>"
                + "</div></div>";
        // without a post the featured image adds nothing, whatever the size, focal point or position saved; the same
        // values on the featured image path, with a post and its thumbnail, are covered by MediaTextDbTest
        // (hostileSizeSlugStaysInTheClass, hostileContentAndAttributesStayBounded)
        for (String attributes : List.of(
                "\"useFeaturedImage\":true,\"mediaSizeSlug\":\"x\\\" onerror=\\\"y\"",
                "\"useFeaturedImage\":true,\"imageFill\":true,\"focalPoint\":{\"x\":\"1px;}x{\",\"y\":\"\\\"><x\"}",
                "\"useFeaturedImage\":true,\"mediaPosition\":\"\\\"><script>\"",
                "\"mediaSizeSlug\":\"x\\\" onerror=\\\"y\",\"mediaLink\":\"javascript:alert(1)\"")) {
            String markup = "<!-- wp:media-text {" + attributes + "} -->" + saved + "<!-- /wp:media-text -->";
            String html = render(attributes, markup);
            assertThat(tags(html)).as(attributes).isEqualTo(tags(saved));
            assertThat(html).as(attributes).isEqualTo(saved);
        }
    }

    @Test
    void savedImageAttributesNeverAddMarkup() {
        String binding = "\"id\":8,\"metadata\":{\"bindings\":{\"id\":{}}}";
        String saved = "<figure class=\"wp-block-image\"><img src=\"x\" class=\"wp-image-7\"/></figure>";
        List<String> withDataId = List.of("FIGURE class", "IMG class,data-id,src");
        // a data-id that would close the attribute or open an element is escaped, as WordPress writes it
        for (String dataId : List.of(
                "\"\\\"><script>alert(1)</script>\"",
                "\"x\\\" onerror=\\\"y\"",
                "\"' onerror='y\"",
                "\"&quot;><img src=x onerror=y>\"",
                "\"\\u0000\\u2028\"")) {
            String markup = "<!-- wp:image {\"data-id\":" + dataId + "} -->" + saved + "<!-- /wp:image -->";
            assertThat(tags(render(dataId, markup))).as(dataId).isEqualTo(withDataId);
        }
        // a class written back after a binding stays one attribute value, its references decoded and escaped again
        String hostileClass = "<figure class=\"wp-block-image\"><img src=\"x\""
                + " class=\"x&quot; onerror=&quot;y wp-image-7 &lt;script&gt;\"/></figure>";
        String rebound = render(
                "a hostile class after a binding",
                "<!-- wp:image {" + binding + "} -->" + hostileClass + "<!-- /wp:image -->");
        assertThat(tags(rebound)).containsExactly("FIGURE class", "IMG class,src");
        assertThat(rebound)
                .contains("class=\"x&quot; onerror=&quot;y wp-image-8 &lt;script&gt;\"")
                .doesNotContain("<script");
        // a caption of comments that would hide markup is cut whole, never part of it
        String commented = render(
                "a caption of comments",
                "<!-- wp:image --><figure><img src=\"x\"/><figcaption><!-- --><script>x</script> --></figcaption>"
                        + "</figure><!-- /wp:image -->");
        assertThat(tags(commented)).containsExactly("FIGURE ", "IMG src", "FIGCAPTION ", "SCRIPT ");
    }

    @Test
    void savedLightboxAttributesNeverAddMarkup() {
        String directives = "data-wp-class--hide,data-wp-class--show,data-wp-init,data-wp-on--click,data-wp-on--load,"
                + "data-wp-on--pointerdown,data-wp-on--pointerenter,data-wp-on--pointerleave,"
                + "data-wp-on-window--resize";
        List<String> trigger = List.of(
                "BUTTON aria-haspopup,class,data-wp-bind--aria-label,data-wp-init,data-wp-on--click,"
                        + "data-wp-style--right,data-wp-style--top,type",
                "SVG fill,height,viewbox,width,xmlns",
                "PATH d,fill");
        // saved values that would close an attribute or open an element: the figure and the img keep their own
        // attributes plus the lightbox's, the trigger is WordPress's, and the state holds the values as text
        for (String members : List.of(
                "\"scale\":\"\\\"><script>alert(1)</script>\"",
                "\"id\":\"\\\"><img src=x onerror=y>\"",
                "\"scale\":{\"\\\"><b>\":\"</figure><script>\"}",
                "\"id\":\"1\\\" onerror=\\\"y\",\"scale\":[\"' onload='x\"]")) {
            String markup = "<!-- wp:image {\"lightbox\":{\"enabled\":true}," + members + "} -->"
                    + "<figure class=\"x&quot; onclick=&quot;y\" style=\"&quot;><script>\"><img src=\"x\""
                    + " alt=\"&quot;><script>alert(1)</script>\" class=\"&lt;b&gt;\" style=\"a&quot;b\"/></figure>"
                    + "<!-- /wp:image -->";
            List<String> expected = new ArrayList<>();
            expected.add("FIGURE class,data-wp-context,data-wp-interactive,data-wp-key,style");
            expected.add("IMG alt,class," + directives + ",src,style");
            expected.addAll(trigger);
            String html = render(members, markup);
            assertThat(tags(html)).as("%s: %s", members, html).isEqualTo(expected);
            // the saved values reach the state only, never an attribute of their own
            assertThat(html).doesNotContain("onerror").doesNotContain("onload").doesNotContain("<b>");
        }
    }

    @Test
    void savedGalleryAttributesNeverAddMarkupOrDeclarations() {
        String img = "<figure class=\"wp-block-image\"><img src=\"x\"/></figure>";
        // an image id that would close the data-id or open an element stays inside the attribute, escaped twice as
        // WordPress escapes it
        for (String id : List.of(
                "\"\\\"><script>alert(1)</script>\"", "\"x\\\" onerror=\\\"y\"", "\"' onload='y\"", "[\"<b>\"]")) {
            String html = render(
                    "gallery image id " + id,
                    "<!-- wp:gallery --><figure class=\"wp-block-gallery\"><!-- wp:image {\"id\":" + id + "} -->" + img
                            + "<!-- /wp:image --></figure><!-- /wp:gallery -->");
            assertThat(tags(html)).as(id).containsExactly("FIGURE class", "FIGURE class", "IMG data-id,src");
            assertThat(html).doesNotContain("<script").doesNotContain("<b>").doesNotContain("onerror=\"");
        }
        // a gap that would end the rule, the style element or the stylesheet gives the default gap
        for (String gap :
                List.of("\"1px;}</style><script>x</script>\"", "\"1px}body{color:red\"", "\"url(//x)\"", "\"a/*\"")) {
            String markup = "<!-- wp:gallery {\"style\":{\"spacing\":{\"blockGap\":" + gap
                    + "}}} --><figure class=\"wp-block-gallery\"></figure><!-- /wp:gallery -->";
            String css = Bounded.bounded(
                    "gallery gap " + gap,
                    markup.length(),
                    () -> CoreRenders.doBlocks(rendering, markup, Optional.empty())
                            .supportCss());
            assertThat(css)
                    .as(gap)
                    .isEqualTo(".wp-block-gallery.wp-block-gallery-1{--wp--style--unstable-gallery-gap:var("
                            + " --wp--style--gallery-gap-default, var( --gallery-block--gutter-size, var("
                            + " --wp--style--block-gap, 0.5em ) ) );}");
        }
    }

    @Test
    void savedAccordionAttributesNeverAddMarkup() {
        String item = "<!-- wp:accordion-item%s --><div class=\"wp-block-accordion-item\"><h3><button"
                + " class=\"wp-block-accordion-heading__toggle\">Q</button></h3><div class=\"wp-block-accordion-panel\">"
                + "<img src=x></div></div><!-- /wp:accordion-item -->";
        String saved = "<div class=\"wp-block-accordion\"><div class=\"wp-block-accordion-item\"><h3><button"
                + " class=\"wp-block-accordion-heading__toggle\">Q</button></h3><div class=\"wp-block-accordion-panel\">"
                + "<img src=x></div></div></div>";
        List<String> expected = new ArrayList<>(tags(saved));
        expected.set(0, "DIV class,data-wp-context,data-wp-interactive");
        expected.set(1, "DIV class,data-wp-class--is-open,data-wp-context,data-wp-init,data-wp-on-window--hashchange");
        expected.set(3, "BUTTON aria-controls,class,data-wp-bind--aria-expanded,data-wp-on--click,id");
        expected.set(4, "DIV aria-labelledby,class,data-wp-bind--hidden,data-wp-on--beforematch,id");
        // no value below is a boolean, so the item counts as closed and its image gets a low priority
        expected.set(5, "IMG fetchpriority,src");
        // the two flags are written as true or false, whatever was saved, and the generated id is the only other value:
        // a value the boolean schema rejects counts as false
        for (String value : List.of(
                "\"\\\"><script>alert(1)</script>\"",
                "\"true\\\" onclick=\\\"y\"",
                "{\"a\":\"</div><script>\"}",
                "[\"\\u003cscript\\u003e\"]",
                "\"}, \\\"x\\\": 1, {\"")) {
            String markup = "<!-- wp:accordion {\"autoclose\":" + value + "} --><div class=\"wp-block-accordion\">"
                    + item.formatted(" {\"openByDefault\":" + value + "}") + "</div><!-- /wp:accordion -->";
            String html = render(value, markup);
            assertThat(tags(html)).as("tags of %s: %s", value, html).isEqualTo(expected);
            HtmlTagProcessor processor = new HtmlTagProcessor(html);
            assertThat(processor.nextTag()).isTrue();
            assertThat(processor.getAttribute("data-wp-context"))
                    .as(value)
                    .isEqualTo("{ \"autoclose\": false, \"accordionItems\": [] }");
            assertThat(processor.nextTag()).isTrue();
            assertThat(processor.getAttribute("data-wp-context"))
                    .as(value)
                    .isEqualTo("{ \"id\": \"accordion-item-1\", \"openByDefault\": false }");
        }
    }

    @Test
    void savedTabsAttributesNeverAddMarkup() {
        String opener = "DIV class,data-wp-context,data-wp-init,data-wp-interactive,data-wp-on--keydown";
        String button = "BUTTON aria-controls,data-wp-bind--aria-selected,data-wp-bind--tabindex,data-wp-context,"
                + "data-wp-on--click,data-wp-on--keydown,id,role,type";
        String panel = "SECTION aria-labelledby,class,data-wp-bind--hidden,id,role,tabindex";
        List<String> expected = List.of(opener, "DIV aria-label,class,role", button, "DIV class", panel, "P ");
        // the anchors, the active index and the tab list's label are written only as attribute values and JSON
        for (String value : List.of(
                "\"\\\"><script>alert(1)</script>\"",
                "\"x\\\" onclick=\\\"y\"",
                "\"'><img src=x onerror=y>\"",
                "\"</div><script>\"",
                "\"a&quot;b&#34;c\"")) {
            String markup = "<!-- wp:tabs {\"anchor\":" + value + ",\"activeTabIndex\":" + value + "} --><div"
                    + " class=\"wp-block-tabs\"><!-- wp:tab-list {\"ariaLabel\":" + value + "} --><div role=\"tablist\""
                    + " class=\"wp-block-tab-list\"><button type=\"button\" role=\"tab\">T</button></div>"
                    + "<!-- /wp:tab-list --><!-- wp:tab-panels --><div class=\"wp-block-tab-panels\"><!-- wp:tab-panel"
                    + " --><section role=\"tabpanel\" tabindex=\"0\""
                    + " class=\"wp-block-tab-panel\"><p>P</p></section><!-- /wp:tab-panel --></div>"
                    + "<!-- /wp:tab-panels --></div><!-- /wp:tabs -->";
            String html = render(value, markup);
            List<String> tags = tags(html);
            // the layout classes are the only other change
            assertThat(tags).as("tags of %s: %s", value, html).isEqualTo(expected);
            HtmlTagProcessor processor = new HtmlTagProcessor(html);
            processor.nextTag();
            String context = processor.getAttribute("data-wp-context");
            assertThat(context).as(value).startsWith("{\"tabsId\":").endsWith(",\"activeTabIndex\":0}");
            processor.nextTag();
            processor.nextTag("button");
            String controls = processor.getAttribute("aria-controls");
            processor.nextTag("section");
            // the button controls the panel whose id it names, whatever the tabs anchor holds
            assertThat(processor.getAttribute("id")).as(value).isEqualTo(controls);
            assertThat(processor.getAttribute("aria-labelledby")).as(value).isEqualTo("tab__" + controls);
        }
    }

    @Test
    void noSavedTabsValueThrows() {
        // every JSON type and the numbers PHP cannot encode, in each attribute the tabs blocks read
        for (String value : List.of(
                "1e400",
                "-1e400",
                "-0.0",
                "123456789012345678901234567890",
                "true",
                "false",
                "null",
                "[]",
                "{}",
                "[1e400]",
                "{\"a\":[{\"b\":1e400}]}",
                "\"\"",
                "\"0\"",
                "\"\\u0000\"")) {
            String markup = "<!-- wp:tabs {\"anchor\":" + value + ",\"activeTabIndex\":" + value + "} --><div"
                    + " class=\"wp-block-tabs\"><!-- wp:tab-list {\"ariaLabel\":" + value + "} --><div"
                    + " class=\"wp-block-tab-list\"><button>T</button></div><!-- /wp:tab-list --><!-- wp:tab-panels"
                    + " --><div class=\"wp-block-tab-panels\"><!-- wp:tab-panel {\"anchor\":" + value + "} --><section"
                    + " class=\"wp-block-tab-panel\">p</section><!-- /wp:tab-panel --></div><!-- /wp:tab-panels -->"
                    + "</div><!-- /wp:tabs --><!-- wp:tab-panel {\"anchor\":" + value + "} --><section"
                    + " class=\"wp-block-tab-panel\">q</section><!-- /wp:tab-panel -->";
            // render returns (a throw fails the test) and the stray panel always renders
            assertThat(render(value, markup)).as(value).contains(">q</section>");
        }
    }

    @Test
    void savedIconAttributesNeverAddMarkupOrDeclarations() {
        for (IconCase c : iconCases()) {
            String markup = IconTest.icon(c.attributes());
            String html = render(c.attributes(), markup);
            assertThat(tags(html))
                    .as("tags and attribute names of %s: %s", c.attributes(), html)
                    .isEqualTo(c.expectedTags());
            HtmlTagProcessor svg = new HtmlTagProcessor(html);
            assertThat(svg.nextTag("svg")).isTrue();
            String style = svg.getAttribute("style");
            assertThat(properties(style == null ? "" : style))
                    .as("declarations of %s: %s", c.attributes(), html)
                    .isEqualTo(c.svgStyle());
        }
    }

    @Test
    void iconLabelsAreEscapedAsWordPressEscapesThem() {
        // a single quote is written as a reference, so it cannot close the attribute
        assertThat(render("an icon label with single quotes", IconTest.icon("\"ariaLabel\":\"x' onload='y\"")))
                .isEqualTo(IconTest.arrowLeft("aria-label=\"x&apos; onload=&apos;y\" role=\"img\""));
        // a NUL, a line separator and a byte order mark are written as they are
        assertThat(render(
                        "an icon label with invisible characters",
                        IconTest.icon("\"ariaLabel\":\"a\\u0000b\\u2028c\uFEFF\"")))
                .isEqualTo(IconTest.arrowLeft("aria-label=\"a\u0000b\u2028c\uFEFF\" role=\"img\""));
    }

    @Test
    void oversizedIconValues() {
        // a megabyte label is written escaped once
        String label = "a\\\"".repeat(MEGABYTE / 4);
        String html = render("a megabyte icon label", IconTest.icon("\"ariaLabel\":\"" + label + "\""));
        assertThat(html)
                .isEqualTo(IconTest.arrowLeft("aria-label=\"" + "a&quot;".repeat(MEGABYTE / 4) + "\" role=\"img\""));
        // a megabyte preset slug, in kebab case
        String slug = "aB".repeat(MEGABYTE / 2);
        String colour = render("a megabyte preset slug", IconTest.icon("\"textColor\":\"" + slug + "\""));
        assertThat(colour)
                .startsWith("<div class=\"wp-block-icon\"><svg style=\"color:var(--wp--preset--color--a-ba-b");
        assertThat(tags(colour))
                .containsExactly("DIV class", "SVG aria-hidden,class,focusable,style,viewbox,xmlns", "PATH d");
        // a hundred thousand declarations in one width: as the style engine writes them, within the bound
        String many = "1px" + ";color:red".repeat(ELEMENTS);
        String widths = render(
                "a hundred thousand declarations in an icon width",
                IconTest.icon("\"style\":{\"dimensions\":{\"width\":\"" + many + "\"}}"));
        assertThat(tags(widths))
                .containsExactly("DIV class", "SVG aria-hidden,focusable,style,viewbox,xmlns", "PATH d");
        // a megabyte of digits is an infinite number to PHP, whose integer is 0: no rotation
        assertThat(render("a megabyte rotation", IconTest.icon("\"rotation\":\"" + "9".repeat(MEGABYTE) + "\"")))
                .isEqualTo(IconTest.arrowLeft(IconTest.HIDDEN));
        // a hundred thousand class names stay on the wrapper
        String classes = "c ".repeat(ELEMENTS);
        assertThat(tags(render("a hundred thousand class names", IconTest.icon("\"className\":\"" + classes + "\""))))
                .containsExactly("DIV class", "SVG aria-hidden,focusable,viewbox,xmlns", "PATH d");
    }

    @Test
    void oversizedWidths() {
        String saved = "<div class=\"wp-block-button\">" + ButtonTest.LINK + "</div>";
        // a megabyte value is one declaration: it is written as WordPress writes it
        String letters = "a".repeat(MEGABYTE);
        assertThat(render("a megabyte width", button("\"" + letters + "\"", saved)))
                .isEqualTo("<div style=\"width: " + letters + ";\" class=\"wp-block-button has-custom-width\">"
                        + ButtonTest.LINK + "</div>");
        // a hundred thousand declarations: none is written
        String many = "1px" + ";color:red".repeat(ELEMENTS);
        assertThat(render("a hundred thousand declarations", button("\"" + many + "\"", saved)))
                .isEqualTo(saved);
        // a megabyte number before the %: PHP's number is infinite
        assertThat(render("a megabyte percentage", button("\"" + "9".repeat(MEGABYTE) + "%\"", saved)))
                .isEqualTo("<div style=\"--wp--block-button--width: INF;\" class=\"wp-block-button has-custom-width"
                        + " wp-block-button__width\">" + ButtonTest.LINK + "</div>");
        // a megabyte preset slug, in kebab case
        String slug = "aB".repeat(MEGABYTE / 2);
        String html = render("a megabyte preset slug", button("\"var:preset|dimension|" + slug + "\"", saved));
        assertThat(html)
                .startsWith("<div style=\"width: var(--wp--preset--dimension--a-ba-b")
                .endsWith(")" + ";\" class=\"wp-block-button has-custom-width\">" + ButtonTest.LINK + "</div>");
        // a value nested a hundred thousand parentheses deep stays one declaration, read without recursion
        String nested = "calc(" + "(".repeat(ELEMENTS) + "1px" + ")".repeat(ELEMENTS) + ")";
        String calc = render("a hundred thousand parentheses", button("\"" + nested + "\"", saved));
        assertThat(tags(calc)).isEqualTo(withFirst(tags(saved), "style"));
    }

    private static String button(String widthJson, String saved) {
        return "<!-- wp:button " + ButtonTest.width(widthJson) + " -->" + saved + "<!-- /wp:button -->";
    }

    private static List<String> withFirst(List<String> tags, String attribute) {
        List<String> out = new ArrayList<>(tags);
        out.set(0, withAttribute(out.get(0), attribute));
        return out;
    }

    /** Each opening tag of {@code html}, as its name and its attribute names in sorted order. */
    static List<String> tags(String html) {
        List<String> out = new ArrayList<>();
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        while (processor.nextTag()) {
            Set<String> names = new TreeSet<>(processor.getAttributeNamesWithPrefix(""));
            out.add(processor.getTag() + " " + String.join(",", names));
        }
        return out;
    }

    private static String withAttribute(String tag, String attribute) {
        int space = tag.indexOf(' ');
        Set<String> names = new TreeSet<>();
        String list = tag.substring(space + 1);
        if (!list.isEmpty()) {
            names.addAll(List.of(list.split(",")));
        }
        names.add(attribute);
        return tag.substring(0, space) + " " + String.join(",", names);
    }

    /**
     * The property names of a style attribute's declarations, in order, as a browser splits them: at each {@code ;}
     * outside a quoted string (which ends at its quote or a line break) and outside parentheses, a backslash escaping
     * the next character; empty parts are skipped.
     */
    static List<String> properties(String style) {
        List<String> names = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        char quote = 0;
        int depth = 0;
        for (int i = 0; i < style.length(); i++) {
            char c = style.charAt(i);
            if (c == '\\' && i + 1 < style.length()) {
                part.append(c).append(style.charAt(++i));
                continue;
            }
            if (quote != 0) {
                if (c == quote || c == '\n') {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth = Math.max(0, depth - 1);
            } else if (c == ';' && depth == 0) {
                add(names, part);
                part.setLength(0);
                continue;
            }
            part.append(c);
        }
        add(names, part);
        return names;
    }

    private static void add(List<String> names, CharSequence declaration) {
        String text = declaration.toString().strip();
        if (!text.isEmpty()) {
            int colon = text.indexOf(':');
            names.add((colon < 0 ? text : text.substring(0, colon)).strip().toLowerCase(Locale.ROOT));
        }
    }
}
