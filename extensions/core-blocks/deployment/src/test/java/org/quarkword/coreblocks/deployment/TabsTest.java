package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * Tabs, their tab list and their panels, each render a request of its own. The values are WordPress 7.1.3's for the
 * same markup with {@code do_blocks} on a classic theme, each in a fresh process, without the directive processing
 * (which would give every panel {@code hidden}): QuarkWord does not run it yet. Where QuarkWord differs (anchors are
 * escaped once, panels are counted per tabs block, a list or object anchor counts as absent), the test says so.
 */
class TabsTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(TabsTest.class, CoreRenders.class);

    static final ObjectMapper JSON = new ObjectMapper();

    static final String MODULE = "@wordpress/block-library/tabs/view";

    /** The style handles a tabs block with a tab list and panels queues, in queue order. */
    static final List<String> STYLES =
            List.of("wp-block-tab-list", "wp-block-tab-panel", "wp-block-tab-panels", "wp-block-tabs");

    @Inject
    BlockRendering rendering;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    static ObjectNode object(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String escaped(String text) {
        return text.replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /**
     * A tabs block as the editor saves it: the attribute object {@code attributes} ({@code ""} for none), a tab list
     * with a button per label and a panel per label; {@code anchors} gives the panels' anchors ({@code null} for none).
     * An anchor is saved in the attributes and as the element's {@code id}.
     */
    static String tabs(String attributes, String anchor, List<String> labels, List<String> anchors) {
        StringBuilder buttons = new StringBuilder();
        StringBuilder panels = new StringBuilder();
        for (int i = 0; i < labels.size(); i++) {
            buttons.append("<button type=\"button\" role=\"tab\">")
                    .append(labels.get(i))
                    .append("</button>");
            String panelAnchor = i < anchors.size() ? anchors.get(i) : null;
            String panelAttributes = panelAnchor == null
                    ? "{\"label\":\"" + labels.get(i) + "\"}"
                    : "{\"label\":\"" + labels.get(i) + "\",\"anchor\":\"" + panelAnchor.replace("\"", "\\\"") + "\"}";
            panels.append("<!-- wp:tab-panel ")
                    .append(panelAttributes)
                    .append(" --><section")
                    .append(panelAnchor == null ? "" : " id=\"" + escaped(panelAnchor) + "\"")
                    .append(" role=\"tabpanel\" tabindex=\"0\" class=\"wp-block-tab-panel\"><p>P")
                    .append(i)
                    .append("</p></section><!-- /wp:tab-panel -->");
        }
        return "<!-- wp:tabs" + (attributes.isEmpty() ? "" : " " + attributes) + " --><div"
                + (anchor == null ? "" : " id=\"" + escaped(anchor) + "\"") + " class=\"wp-block-tabs\">"
                + "<!-- wp:tab-list --><div role=\"tablist\" class=\"wp-block-tab-list\">" + buttons
                + "</div><!-- /wp:tab-list --><!-- wp:tab-panels --><div class=\"wp-block-tab-panels\">" + panels
                + "</div><!-- /wp:tab-panels --></div><!-- /wp:tabs -->";
    }

    static String tabs(String attributes, List<String> labels) {
        return tabs(attributes, null, labels, List.of());
    }

    /** The tabs block's rendered opener, its context's {@code tabsId} given as escaped JSON. */
    static String opener(String tabsIdJson, String active, String idAttribute) {
        return "<div data-wp-context=\"{&quot;tabsId&quot;:" + tabsIdJson + ",&quot;activeTabIndex&quot;:" + active
                + "}\" data-wp-init=\"callbacks.onTabsInit\" data-wp-interactive=\"core/tabs\""
                + " data-wp-on--keydown=\"actions.handleTabKeyDown\"" + idAttribute
                + " class=\"wp-block-tabs is-layout-flow wp-block-tabs-is-layout-flow\">";
    }

    static String opener(String tabsId) {
        return opener("&quot;" + tabsId + "&quot;", "0", "");
    }

    static final String LIST = "<div aria-label=\"Tabbed content\" role=\"tablist\" class=\"wp-block-tab-list"
            + " is-layout-flex wp-block-tab-list-is-layout-flex\">";

    /** The {@code index}-th rendered button, controlling the panel whose id is {@code id} (attribute-escaped). */
    static String button(int index, String id, String label) {
        return "<button aria-controls=\"" + id + "\" data-wp-bind--aria-selected=\"state.isActiveTab\""
                + " data-wp-bind--tabindex=\"state.tabIndexAttribute\" data-wp-context=\"{&quot;tabIndex&quot;:" + index
                + "}\" data-wp-on--click=\"actions.handleTabClick\" data-wp-on--keydown=\"actions.handleTabKeyDown\""
                + " id=\"tab__" + id + "\" type=\"button\" role=\"tab\">" + label + "</button>";
    }

    /** A rendered panel whose id is {@code id} (attribute-escaped). */
    static String panel(String id, String body) {
        return "<section aria-labelledby=\"tab__" + id + "\" data-wp-bind--hidden=\"!state.isActiveTab\" id=\"" + id
                + "\" role=\"tabpanel\" tabindex=\"0\" class=\"wp-block-tab-panel is-layout-flow"
                + " wp-block-tab-panel-is-layout-flow\">" + body + "</section>";
    }

    /** A rendered tabs block whose buttons control {@code buttonIds} and whose panels have {@code panelIds}. */
    static String rendered(String opener, List<String> labels, List<String> buttonIds, List<String> panelIds) {
        StringBuilder out = new StringBuilder(opener).append(LIST);
        for (int i = 0; i < labels.size(); i++) {
            out.append(button(i, buttonIds.get(i), labels.get(i)));
        }
        out.append("</div><div class=\"wp-block-tab-panels\">");
        for (int i = 0; i < panelIds.size(); i++) {
            out.append(panel(panelIds.get(i), "<p>P" + i + "</p>"));
        }
        return out.append("</div></div>").toString();
    }

    static List<String> generated(String tabsId, int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(tabsId + "-tab-" + i);
        }
        return ids;
    }

    @Test
    void basicTwoTabs() {
        Rendered rendered = render(tabs("", List.of("One", "Two")));
        List<String> ids = generated("tabs_1", 2);
        assertThat(rendered)
                .isEqualTo(new Rendered(
                        rendered(opener("tabs_1"), List.of("One", "Two"), ids, ids),
                        STYLES,
                        List.of(MODULE),
                        Map.of("core/tabs", object("{\"tabs_1\":[\"tabs_1-tab-0\",\"tabs_1-tab-1\"]}")),
                        Map.of(),
                        "",
                        List.of()));
        // QuarkWord differs here (README D33): the directives are not processed on the server, so no panel is hidden
        // and nothing has aria-expanded; WordPress's processing writes hidden on every panel, which the view module
        // removes from the active one
        assertThat(rendered.html()).doesNotContain(" hidden").doesNotContain(" aria-expanded=");
    }

    @Test
    void activeIndexAndGeneratedIdAfterAnchors() {
        List<String> ids = generated("tabs_1", 2);
        assertThat(render(tabs("{\"activeTabIndex\":1}", List.of("One", "Two"))).html())
                .isEqualTo(rendered(opener("&quot;tabs_1&quot;", "1", ""), List.of("One", "Two"), ids, ids));

        // two anchored blocks and a third without an anchor, in one request: only the third draws an id, the first
        String anchored = tabs("{\"anchor\":\"a\"}", "a", List.of("One", "Two"), List.of())
                + tabs("{\"anchor\":\"b\"}", "b", List.of("Three"), List.of());
        Rendered rendered = render(anchored + tabs("", List.of("A")));
        assertThat(rendered.html())
                .isEqualTo(rendered(
                                opener("&quot;a&quot;", "0", " id=\"a\""),
                                List.of("One", "Two"),
                                generated("a", 2),
                                generated("a", 2))
                        + rendered(
                                opener("&quot;b&quot;", "0", " id=\"b\""),
                                List.of("Three"),
                                generated("b", 1),
                                generated("b", 1))
                        + rendered(opener("tabs_1"), List.of("A"), generated("tabs_1", 1), generated("tabs_1", 1)));
        assertThat(rendered.interactivityState())
                .isEqualTo(Map.of(
                        "core/tabs",
                        object("{\"a\":[\"a-tab-0\",\"a-tab-1\"],\"b\":[\"b-tab-0\"],\"tabs_1\":[\"tabs_1-tab-0\"]}")));
    }

    static final String OUTSIDE_PANELS = "<!-- wp:tab-panel --><section class=\"wp-block-tab-panel\"><p>x</p></section>"
            + "<!-- /wp:tab-panel --><!-- wp:tab-panel --><section class=\"wp-block-tab-panel\"><p>y</p></section>"
            + "<!-- /wp:tab-panel -->";

    static final String OUTSIDE_LIST = "<!-- wp:tab-list {\"ariaLabel\":\"<b>Nav</b> & \\\"x\\\"\"} --><div"
            + " class=\"wp-block-tab-list\"><button>a</button></div><!-- /wp:tab-list -->";

    @Test
    void emptyAnchorRendersNothing() {
        // an empty anchor counts as given: no id is drawn, and the block renders nothing, writes no state and leaves
        // nothing queued
        assertThat(render(tabs("{\"anchor\":\"\"}", "", List.of("One"), List.of())))
                .isEqualTo(new Rendered("", List.of(), List.of(), Map.of(), Map.of(), "", List.of()));
        // so do "0", 0 and false, which PHP reads as empty
        for (String anchor : List.of("\"0\"", "0", "false")) {
            assertThat(render("<!-- wp:tabs {\"anchor\":" + anchor + "} --><div class=\"wp-block-tabs\">x</div>"
                                    + "<!-- /wp:tabs -->")
                            .html())
                    .as(anchor)
                    .isEmpty();
        }
    }

    @Test
    void panelAndListOutsideTabs() {
        // in one request after the empty-anchored block: panels without a tabs id are counted on one counter for the
        // request, which that block's panel took first
        Rendered rendered =
                render(tabs("{\"anchor\":\"\"}", "", List.of("One"), List.of()) + OUTSIDE_PANELS + OUTSIDE_LIST);
        assertThat(rendered)
                .isEqualTo(new Rendered(
                        "<section aria-labelledby=\"tab__tab-1\" data-wp-bind--hidden=\"!state.isActiveTab\""
                                + " id=\"tab-1\" class=\"wp-block-tab-panel is-layout-flow"
                                + " wp-block-tab-panel-is-layout-flow\"><p>x</p></section><section"
                                + " aria-labelledby=\"tab__tab-2\" data-wp-bind--hidden=\"!state.isActiveTab\""
                                + " id=\"tab-2\" class=\"wp-block-tab-panel is-layout-flow"
                                + " wp-block-tab-panel-is-layout-flow\"><p>y</p></section><div"
                                + " aria-label=\"Nav &amp; &quot;x&quot;\" class=\"wp-block-tab-list is-layout-flex"
                                + " wp-block-tab-list-is-layout-flex\"><button>a</button></div>",
                        List.of("wp-block-tab-panel", "wp-block-tab-list"),
                        List.of(),
                        Map.of(),
                        Map.of(),
                        "",
                        List.of()));
    }

    @Test
    void moreButtonsThanPanelsAndTheReverse() {
        String threeButtons = tabs("", List.of("One", "Two"))
                .replace(
                        "<button type=\"button\" role=\"tab\">One</button>",
                        "<button type=\"button\" role=\"tab\">One</button><button>X</button><button>Y</button>");
        Rendered rendered = render(tabs("", List.of("One")) + threeButtons);
        List<String> second = generated("tabs_2", 2);
        String secondHtml = opener("tabs_2") + LIST + button(0, "tabs_2-tab-0", "One")
                // the list runs out at the second button: any button takes the next id, the rest stay as saved
                + "<button aria-controls=\"tabs_2-tab-1\" data-wp-bind--aria-selected=\"state.isActiveTab\""
                + " data-wp-bind--tabindex=\"state.tabIndexAttribute\" data-wp-context=\"{&quot;tabIndex&quot;:1}\""
                + " data-wp-on--click=\"actions.handleTabClick\" data-wp-on--keydown=\"actions.handleTabKeyDown\""
                + " id=\"tab__tabs_2-tab-1\">X</button><button>Y</button><button type=\"button\" role=\"tab\">Two"
                + "</button></div><div class=\"wp-block-tab-panels\">" + panel(second.get(0), "<p>P0</p>")
                + panel(second.get(1), "<p>P1</p>") + "</div></div>";
        assertThat(rendered.html())
                .isEqualTo(rendered(opener("tabs_1"), List.of("One"), generated("tabs_1", 1), generated("tabs_1", 1))
                        + secondHtml);
        assertThat(rendered.interactivityState())
                .isEqualTo(Map.of(
                        "core/tabs",
                        object("{\"tabs_1\":[\"tabs_1-tab-0\"],\"tabs_2\":[\"tabs_2-tab-0\",\"tabs_2-tab-1\"]}")));
    }

    @Test
    void hostileAnchorsAreEscapedOnce() {
        // QuarkWord differs here: WordPress escapes the panels' anchors for the list and escapes them again when it
        // writes the buttons, so a button controls "p&amp;1&quot;" while its panel's id is p&1"; QuarkWord escapes
        // them once, and the list in the state holds the ids themselves
        String tabsId = "my\"<tabs>&";
        String markup =
                tabs("{\"anchor\":\"my\\\"<tabs>&\"}", tabsId, List.of("One", "Two"), Arrays.asList("p&1\"", null));
        Rendered rendered = render(markup);
        String generated = escaped(tabsId) + "-tab-1";
        String html = opener("&quot;my\\&quot;&lt;tabs&gt;&amp;&quot;", "0", " id=\"" + escaped(tabsId) + "\"") + LIST
                + button(0, "p&amp;1&quot;", "One") + button(1, generated, "Two")
                + "</div><div class=\"wp-block-tab-panels\"><section aria-labelledby=\"tab__p&amp;1&quot;\""
                + " data-wp-bind--hidden=\"!state.isActiveTab\" id=\"p&amp;1&quot;\" role=\"tabpanel\" tabindex=\"0\""
                + " class=\"wp-block-tab-panel is-layout-flow wp-block-tab-panel-is-layout-flow\"><p>P0</p></section>"
                + panel(generated, "<p>P1</p>") + "</div></div>";
        assertThat(rendered.html()).isEqualTo(html);
        assertThat(rendered.interactivityState())
                .isEqualTo(Map.of("core/tabs", object("{\"my\\\"<tabs>&\":[\"p&1\\\"\",\"my\\\"<tabs>&-tab-1\"]}")));
    }

    @Test
    void sameAnchorInTwoBlocksCountsPerBlock() {
        // QuarkWord differs here: WordPress counts the panels of every block with the anchor "same" on one counter
        // for the request, so the second block's panels are same-tab-2 and same-tab-3 while its buttons control
        // same-tab-0 and same-tab-1; QuarkWord counts each block's panels from 0
        String markup = tabs("{\"anchor\":\"same\"}", "same", List.of("One", "Two"), List.of())
                + tabs("{\"anchor\":\"same\"}", "same", List.of("Three", "Four"), List.of());
        Rendered rendered = render(markup);
        String opener = opener("&quot;same&quot;", "0", " id=\"same\"");
        List<String> ids = generated("same", 2);
        assertThat(rendered.html())
                .isEqualTo(rendered(opener, List.of("One", "Two"), ids, ids)
                        + rendered(opener, List.of("Three", "Four"), ids, ids));
        assertThat(rendered.interactivityState())
                .isEqualTo(Map.of("core/tabs", object("{\"same\":[\"same-tab-0\",\"same-tab-1\"]}")));

        // nested blocks with one anchor: each counts its own panels, the inner rendering first
        String nested = tabs("{\"anchor\":\"s\"}", "s", List.of("One", "Two"), List.of())
                .replace("<p>P0</p>", tabs("{\"anchor\":\"s\"}", "s", List.of("In"), List.of()));
        String html = render(nested).html();
        assertThat(html).contains("id=\"s-tab-0\"").contains("id=\"s-tab-1\"").doesNotContain("s-tab-2");

        // one corner keeps WordPress's numbering: an inner block with the same id and the same list of panel ids
        // counts its panels on the outer block's counter, the inner ones rendering first (php: s-tab-0 and s-tab-1 for
        // the inner panels, s-tab-2 and s-tab-3 for the outer ones)
        String same = tabs("{\"anchor\":\"s\"}", "s", List.of("One", "Two"), List.of())
                .replace("<p>P0</p>", tabs("{\"anchor\":\"s\"}", "s", List.of("In1", "In2"), List.of()));
        String corner = render(same).html();
        // in the markup the outer first panel (s-tab-2) opens around the inner panels (s-tab-0, s-tab-1)
        int outerFirst = corner.indexOf(" id=\"s-tab-2\"");
        assertThat(outerFirst).isPositive();
        assertThat(corner.indexOf(" id=\"s-tab-0\"")).isGreaterThan(outerFirst);
        assertThat(corner.indexOf(" id=\"s-tab-1\"")).isGreaterThan(corner.indexOf(" id=\"s-tab-0\""));
        assertThat(corner.indexOf(" id=\"s-tab-3\"")).isGreaterThan(corner.indexOf(" id=\"s-tab-1\""));
    }

    @Test
    void valuesJsonCannotHoldLeaveTheContextOut() {
        // an infinite number cannot be encoded: WordPress's wp_json_encode gives false, which removes the attribute,
        // a saved one included; the state is still written
        for (String value : List.of("1e400", "-1e400")) {
            Rendered active = render(tabs("{\"activeTabIndex\":" + value + "}", List.of("One"))
                    .replace("<div class=\"wp-block-tabs\">", "<div data-wp-context=\"old\" class=\"wp-block-tabs\">"));
            assertThat(active.html())
                    .as(value)
                    .startsWith("<div data-wp-init=\"callbacks.onTabsInit\" data-wp-interactive=\"core/tabs\""
                            + " data-wp-on--keydown=\"actions.handleTabKeyDown\"  class=\"wp-block-tabs")
                    .doesNotContain("activeTabIndex");
            assertThat(active.interactivityState())
                    .isEqualTo(Map.of("core/tabs", object("{\"tabs_1\":[\"tabs_1-tab-0\"]}")));

            String inf = value.startsWith("-") ? "-INF" : "INF";
            Rendered anchor = render(tabs("{\"anchor\":" + value + "}", List.of("One")));
            assertThat(anchor.html())
                    .as(value)
                    .startsWith("<div data-wp-init=\"callbacks.onTabsInit\"")
                    .contains("id=\"" + inf + "-tab-0\"")
                    .contains("aria-controls=\"" + inf + "-tab-0\"");
            // PHP keys the state by the integer part of the infinite number, 0
            assertThat(anchor.interactivityState())
                    .isEqualTo(Map.of("core/tabs", object("{\"0\":[\"" + inf + "-tab-0\"]}")));
        }
    }

    @Test
    void anchorsThatAreNoTextReadAsPhpReadsThem() {
        // a number or true is the tabs id as saved in the context, and its PHP text in the ids
        Rendered number = render(tabs("{\"anchor\":5}", List.of("One")));
        assertThat(number.html())
                .startsWith(opener("5", "0", ""))
                .contains("id=\"5-tab-0\"")
                .contains("aria-controls=\"5-tab-0\"");
        assertThat(number.interactivityState()).isEqualTo(Map.of("core/tabs", object("{\"5\":[\"5-tab-0\"]}")));
        Rendered fraction = render(tabs("{\"anchor\":1.5}", List.of("One")));
        assertThat(fraction.html()).startsWith(opener("1.5", "0", "")).contains("id=\"1.5-tab-0\"");
        // PHP keys the state by the integer part
        assertThat(fraction.interactivityState()).isEqualTo(Map.of("core/tabs", object("{\"1\":[\"1.5-tab-0\"]}")));
        assertThat(render(tabs("{\"anchor\":true}", List.of("One"))).html())
                .startsWith(opener("true", "0", ""))
                .contains("id=\"1-tab-0\"");
        // null is no anchor
        assertThat(render(tabs("{\"anchor\":null}", List.of("One"))).html()).startsWith(opener("tabs_1"));
    }

    @Test
    void anchorListOrObjectCountsAsAbsent() {
        // QuarkWord differs here: WordPress stops the page with a TypeError; QuarkWord draws an id as for no anchor
        for (String anchor : List.of("[\"a\"]", "{\"a\":1}")) {
            Rendered rendered = render(tabs("{\"anchor\":" + anchor + "}", List.of("One")));
            List<String> ids = generated("tabs_1", 1);
            assertThat(rendered.html()).as(anchor).isEqualTo(rendered(opener("tabs_1"), List.of("One"), ids, ids));
        }
    }

    @Test
    void panelAnchorsThatAreNoText() {
        // the list takes a panel anchor's PHP text: a number as written, true "1"; a list or an object is "Array"
        // (WordPress warns about the conversion and writes it); "0", false and "" are empty, so the id is generated
        String markup = "<!-- wp:tabs --><div class=\"wp-block-tabs\"><!-- wp:tab-list --><div role=\"tablist\""
                + " class=\"wp-block-tab-list\"><button>a</button><button>b</button><button>c</button><button>d</button>"
                + "<button>e</button><button>f</button></div><!-- /wp:tab-list --></div><!-- /wp:tabs -->";
        String withPanels = markup.replace(
                "</div><!-- /wp:tabs -->",
                "<!-- wp:tab-panels --><div class=\"wp-block-tab-panels\">"
                        + "<!-- wp:tab-panel {\"anchor\":7} /--><!-- wp:tab-panel {\"anchor\":true} /-->"
                        + "<!-- wp:tab-panel {\"anchor\":[\"x\"]} /--><!-- wp:tab-panel {\"anchor\":\"0\"} /-->"
                        + "<!-- wp:tab-panel {\"anchor\":false} /--><!-- wp:tab-panel {\"anchor\":2.5} /-->"
                        + "</div><!-- /wp:tab-panels --></div><!-- /wp:tabs -->");
        assertThat(render(withPanels).interactivityState())
                .isEqualTo(Map.of(
                        "core/tabs",
                        object("{\"tabs_1\":[\"7\",\"1\",\"Array\",\"tabs_1-tab-3\",\"tabs_1-tab-4\",\"2.5\"]}")));
    }

    @Test
    void panelsTakeTheirIdFromTheirTagAndCountEveryRender() {
        String markup = "<!-- wp:tabs --><div class=\"wp-block-tabs\"><!-- wp:tab-panels --><div"
                + " class=\"wp-block-tab-panels\"><!-- wp:tab-panel /--><!-- wp:tab-panel --><section>a</section>"
                + "<!-- /wp:tab-panel --><!-- wp:tab-panel --><section id=\"0\" class=\"wp-block-tab-panel\">b</section>"
                + "<!-- /wp:tab-panel --><!-- wp:tab-panel --><section id=\"keep\" aria-labelledby=\"old\""
                + " class=\"wp-block-tab-panel\">c</section><!-- /wp:tab-panel --><!-- wp:tab-panel --><section id"
                + " class=\"wp-block-tab-panel\">d</section><!-- /wp:tab-panel --></div><!-- /wp:tab-panels --></div>"
                + "<!-- /wp:tabs -->";
        String html = render(markup).html();
        // the void panel and the panel without the class take an index each; an id "0" is empty; a bare id reads "1"
        assertThat(html)
                .contains("<section class=\"is-layout-flow wp-block-tab-panel-is-layout-flow\">a</section>")
                .contains("<section aria-labelledby=\"tab__tabs_1-tab-2\" data-wp-bind--hidden=\"!state.isActiveTab\""
                        + " id=\"tabs_1-tab-2\" class=")
                // a saved id stays, a saved aria-labelledby is replaced where it stands
                .contains("<section data-wp-bind--hidden=\"!state.isActiveTab\" id=\"keep\""
                        + " aria-labelledby=\"tab__keep\" class=")
                .contains("<section aria-labelledby=\"tab__1\" data-wp-bind--hidden=\"!state.isActiveTab\" id class=");
    }

    @Test
    void tabsWriteTheirStateBeforeLookingAtTheirMarkup() {
        // a void tabs block renders nothing but writes its (empty) list, as WordPress does
        assertThat(render("<!-- wp:tabs /-->").interactivityState())
                .isEqualTo(Map.of("core/tabs", object("{\"tabs_1\":[]}")));
        // without the class the markup stays as saved
        Rendered noClass = render("<!-- wp:tabs --><div class=\"x\">y</div><!-- /wp:tabs -->");
        assertThat(noClass.html()).isEqualTo("<div class=\"x is-layout-flow wp-block-tabs-is-layout-flow\">y</div>");
        assertThat(noClass.interactivityState()).isEqualTo(Map.of("core/tabs", object("{\"tabs_1\":[]}")));
    }
}
