package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The accordion and its items, each render a request of its own. The values are WordPress 7.1.3's for the same markup
 * with {@code do_blocks} on a classic theme, each in a fresh process, without the directive processing (which would
 * add {@code aria-expanded} to the toggles and evaluate the bound classes): QuarkWord does not run it yet.
 */
class AccordionTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(AccordionTest.class, CoreRenders.class);

    static final ObjectMapper JSON = new ObjectMapper();

    static final String MODULE = "@wordpress/block-library/accordion/view";

    /** The state an item writes: WordPress's function, as its JSON shows it. */
    static final Map<String, ObjectNode> STATE = Map.of("core/accordion", object("{\"isOpen\":{}}"));

    @Inject
    BlockRendering rendering;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    private static ObjectNode object(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** An item as the editor saves it, with a heading titled {@code title} and a panel holding {@code body}. */
    static String item(String title, String body, String attributes, boolean open) {
        return "<!-- wp:accordion-item" + attributes + " --><div class=\"wp-block-accordion-item"
                + (open ? " is-open" : "") + "\"><!-- wp:accordion-heading {\"title\":\"" + title + "\"} --><h3"
                + " class=\"wp-block-accordion-heading\"><button type=\"button\""
                + " class=\"wp-block-accordion-heading__toggle\"><span"
                + " class=\"wp-block-accordion-heading__toggle-title\">" + title + "</span><span"
                + " class=\"wp-block-accordion-heading__toggle-icon\" aria-hidden=\"true\">+</span></button></h3>"
                + "<!-- /wp:accordion-heading --><!-- wp:accordion-panel --><div role=\"region\""
                + " class=\"wp-block-accordion-panel\">" + body + "</div><!-- /wp:accordion-panel --></div>"
                + "<!-- /wp:accordion-item -->";
    }

    /** An accordion as the editor saves it, around {@code items}. */
    static String accordion(String attributes, String items) {
        return "<!-- wp:accordion" + attributes + " --><div role=\"group\" class=\"wp-block-accordion\">" + items
                + "</div><!-- /wp:accordion -->";
    }

    /** The accordion's opener as WordPress writes it, for {@code autoclose}. */
    static String accordionOpener(boolean autoclose) {
        return "<div data-wp-context=\"{ &quot;autoclose&quot;: " + autoclose + ", &quot;accordionItems&quot;: []"
                + " }\" data-wp-interactive=\"core/accordion\" role=\"group\" class=\"wp-block-accordion"
                + " is-layout-flow wp-block-accordion-is-layout-flow\">";
    }

    /** A rendered item of {@link #item}, with the id number {@code n}. */
    static String renderedItem(int n, String title, String body, boolean open, boolean openClass) {
        String id = "accordion-item-" + n;
        return "<div data-wp-class--is-open=\"state.isOpen\" data-wp-context=\"{ &quot;id&quot;: &quot;" + id
                + "&quot;, &quot;openByDefault&quot;: " + open + " }\""
                + " data-wp-init=\"callbacks.initAccordionItems\""
                + " data-wp-on-window--hashchange=\"callbacks.hashChange\" class=\"wp-block-accordion-item"
                + (openClass ? " is-open" : "") + " is-layout-flow wp-block-accordion-item-is-layout-flow\"><h3"
                + " class=\"wp-block-accordion-heading\"><button aria-controls=\"" + id + "-panel\""
                + " data-wp-bind--aria-expanded=\"state.isOpen\" data-wp-on--click=\"actions.toggle\" id=\"" + id
                + "\" type=\"button\" class=\"wp-block-accordion-heading__toggle\"><span"
                + " class=\"wp-block-accordion-heading__toggle-title\">" + title + "</span><span"
                + " class=\"wp-block-accordion-heading__toggle-icon\" aria-hidden=\"true\">+</span></button></h3><div"
                + " aria-labelledby=\"" + id + "\" data-wp-bind--hidden=\"state.isHidden\""
                + " data-wp-on--beforematch=\"actions.handleBeforeMatch\" id=\"" + id + "-panel\" role=\"region\""
                + " class=\"wp-block-accordion-panel is-layout-flow wp-block-accordion-panel-is-layout-flow\">" + body
                + "</div></div>";
    }

    @Test
    void twoItemsSecondOpen() {
        Rendered rendered = render(accordion(
                "",
                item("Q1", "<!-- wp:paragraph --><p>A1</p><!-- /wp:paragraph --><img src=\"x\">", "", false)
                        + item("Q2", "<p>A2</p><img src=\"y\">", " {\"openByDefault\": true}", true)));
        assertThat(rendered)
                .isEqualTo(new Rendered(
                        accordionOpener(false)
                                + renderedItem(
                                        1,
                                        "Q1",
                                        "<p class=\"wp-block-paragraph\">A1</p><img fetchpriority=\"low\" src=\"x\">",
                                        false,
                                        false)
                                + renderedItem(2, "Q2", "<p>A2</p><img src=\"y\">", true, true)
                                + "</div>",
                        List.of(
                                "wp-block-accordion-heading",
                                "wp-block-paragraph",
                                "wp-block-accordion-panel",
                                "wp-block-accordion-item",
                                "wp-block-accordion"),
                        List.of(MODULE),
                        STATE,
                        Map.of(),
                        "",
                        List.of()));
        // QuarkWord differs here (README D33): the directives are not processed on the server, so no toggle has
        // aria-expanded and no panel is hidden; WordPress's processing writes both
        assertThat(rendered.html()).doesNotContain(" aria-expanded=").doesNotContain(" hidden");
    }

    @Test
    void autocloseEmptyNoClass() {
        Rendered autoclose = render(accordion(" {\"autoclose\": true}", item("Q", "<p>A</p>", "", false)));
        assertThat(autoclose)
                .isEqualTo(new Rendered(
                        accordionOpener(true) + renderedItem(1, "Q", "<p>A</p>", false, false) + "</div>",
                        List.of(
                                "wp-block-accordion-heading",
                                "wp-block-accordion-panel",
                                "wp-block-accordion-item",
                                "wp-block-accordion"),
                        List.of(MODULE),
                        STATE,
                        Map.of(),
                        "",
                        List.of()));

        // a void accordion renders nothing and queues nothing
        assertThat(render("<!-- wp:accordion /-->"))
                .isEqualTo(new Rendered("", List.of(), List.of(), Map.of(), Map.of(), "", List.of()));

        // without the class: the content as it is, with its layout classes; the module is queued, no state is written
        assertThat(render("<!-- wp:accordion --><div role=\"group\">x</div><!-- /wp:accordion -->"))
                .isEqualTo(new Rendered(
                        "<div class=\"is-layout-flow wp-block-accordion-is-layout-flow\" role=\"group\">x</div>",
                        List.of("wp-block-accordion"),
                        List.of(MODULE),
                        Map.of(),
                        Map.of(),
                        "",
                        List.of()));
    }

    @Test
    void itemAloneMissingPanelInvalidOpen() {
        // the three in one request: the item whose panel is missing still draws the second id
        String alone = item("Q", "<p>A</p>", "", false);
        String missingPanel = accordion(
                "",
                "<!-- wp:accordion-item --><div class=\"wp-block-accordion-item\"><h3><button"
                        + " class=\"wp-block-accordion-heading__toggle\">Q</button></h3><img src=x></div>"
                        + "<!-- /wp:accordion-item -->");
        String invalidOpen = accordion("", item("Q", "<p>A</p>", " {\"openByDefault\": \"yes\"}", true));
        Rendered rendered = render(alone + missingPanel + invalidOpen);
        assertThat(rendered)
                .isEqualTo(new Rendered(
                        renderedItem(1, "Q", "<p>A</p>", false, false)
                                // no directive without a panel; the closed item's image still gets low priority
                                + accordionOpener(false)
                                + "<div class=\"wp-block-accordion-item is-layout-flow"
                                + " wp-block-accordion-item-is-layout-flow\"><h3><button"
                                + " class=\"wp-block-accordion-heading__toggle\">Q</button></h3><img"
                                + " fetchpriority=\"low\" src=x></div></div>"
                                // "yes" is no boolean: the item counts as closed, its saved is-open class stays
                                + accordionOpener(false)
                                + renderedItem(3, "Q", "<p>A</p>", false, true)
                                + "</div>",
                        List.of(
                                "wp-block-accordion-heading",
                                "wp-block-accordion-panel",
                                "wp-block-accordion-item",
                                "wp-block-accordion"),
                        List.of(MODULE),
                        STATE,
                        Map.of(),
                        "",
                        List.of()));
    }

    @Test
    void emptyItemsDrawNoIdAndBlankOnesWriteTheState() {
        // a void item, and a top-level item saved as 0, render nothing and draw no id
        String next = "<!-- wp:accordion-item --><div class=\"wp-block-accordion-item\"><h3"
                + " class=\"wp-block-accordion-heading\"><button type=\"button\""
                + " class=\"wp-block-accordion-heading__toggle\">T</button></h3><div role=\"region\""
                + " class=\"wp-block-accordion-panel\">p</div></div><!-- /wp:accordion-item -->";
        for (String empty :
                List.of("<!-- wp:accordion-item /-->", "<!-- wp:accordion-item -->0<!-- /wp:accordion-item -->")) {
            Rendered rendered = render(empty + next);
            assertThat(rendered.html()).as(empty).contains("id=\"accordion-item-1\"");
            assertThat(rendered.styles()).as(empty).containsExactly("wp-block-accordion-item");
        }
        // inside another block, an item saved as 0 is rendered: it draws the first id and writes the state
        Rendered nested = render(accordion("", "<!-- wp:accordion-item -->0<!-- /wp:accordion-item -->" + next));
        assertThat(nested.html()).contains(">0<div").contains("id=\"accordion-item-2\"");
        assertThat(nested.interactivityState()).isEqualTo(STATE);
        // white space draws an id and writes the state; the output counts as empty, so nothing stays queued
        assertThat(render("<!-- wp:accordion-item --> <!-- /wp:accordion-item -->"))
                .isEqualTo(new Rendered(" ", List.of(), List.of(), STATE, Map.of(), "", List.of()));
    }

    @Test
    void nestedItemsDrawTheirIdsAfterTheirInnerBlocks() {
        String inner = accordion("", item("I", "inner", "", false));
        String html = render(accordion(
                        "", item("O", "<!-- wp:paragraph --><p>o</p><!-- /wp:paragraph -->" + inner, "", false)))
                .html();
        // WordPress draws an item's id in its callback, after its inner blocks rendered: the inner item is the first
        assertThat(html.indexOf("id=\"accordion-item-2\"")).isLessThan(html.indexOf("id=\"accordion-item-1\""));
    }

    private static final String LIGHTBOX = "<!-- wp:image {\"lightbox\":{\"enabled\":true}} --><figure"
            + " class=\"wp-block-image\"><img src=\"http://example.org/b.jpg\" alt=\"b\"/></figure><!-- /wp:image -->";

    private static final String PLAIN = "<!-- wp:image --><figure class=\"wp-block-image\"><img"
            + " src=\"http://example.org/a.jpg\" alt=\"\"/></figure><!-- /wp:image -->";

    @Test
    void storesAndModulesFollowTheOrderTheyAreFirstWritten() {
        String accordion = accordion("", item("Q", "<p>A</p>", "", false));
        List<String> accordionFirst = List.of("core/accordion", "core/image");
        List<String> imageFirst = List.of("core/image", "core/accordion");
        String imageModule = "@wordpress/block-library/image/view";
        record Case(String markup, List<String> stores) {}
        for (Case c : List.of(
                new Case(accordion + LIGHTBOX, accordionFirst),
                new Case(PLAIN + accordion + LIGHTBOX, accordionFirst),
                new Case(LIGHTBOX + accordion, imageFirst),
                // the image inside an item renders before the item's callback writes the accordion's store
                new Case(accordion("", item("Q", LIGHTBOX, "", false)), imageFirst),
                new Case(accordion("", item("Q", LIGHTBOX, " {\"openByDefault\":true}", true)), imageFirst))) {
            Rendered rendered = render(c.markup());
            assertThat(List.copyOf(rendered.interactivityState().keySet()))
                    .as(c.markup())
                    .isEqualTo(c.stores());
            assertThat(rendered.scriptModules())
                    .as(c.markup())
                    .isEqualTo(
                            c.stores().get(0).equals("core/image")
                                    ? List.of(imageModule, MODULE)
                                    : List.of(MODULE, imageModule));
            assertThat(rendered.interactivityConfig().keySet()).containsExactly("core/image");
        }
    }
}
