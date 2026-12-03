package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The position support's render filter on {@code core/group}, {@code core/cover} and the probe
 * {@code qw/all}: the verification items' HTML and stored CSS as WordPress 7.1.3 recorded them, then inputs settled
 * with php through the parity driver ({@code supports_render}): the shapes of {@code style.position}, the top offset
 * as PHP interpolates it, the strict theme settings and the counter.
 *
 * <p>The bs-<theme>.jsonl recordings rendered each theme's items in one PHP process, so a recorded {@code wp-container-N} counts every
 * {@code wp_unique_id} call made before it in that process; each item here starts from that count.
 */
class PositionTest {

    private static final String P = "<!-- wp:paragraph --><p>One</p><!-- /wp:paragraph -->";

    /**
     * {@code (item, counter taken before it)}: in the recorded {@code block} run an earlier block style variation
     * took the first number, then the position items took one each (the fixed one too).
     */
    static Stream<Arguments> items() {
        return Stream.of(
                Arguments.of("classic 15", ReaderItems.render("classic", 15), 0),
                Arguments.of("classicsup 2", ReaderItems.render("classicsup", 2), 0),
                Arguments.of("item 91", LayoutItems.item(91), 1),
                Arguments.of("item 132", LayoutItems.item(132), 1),
                Arguments.of("item 133", LayoutItems.item(133), 2),
                Arguments.of("item 134", LayoutItems.item(134), 3),
                Arguments.of("item 135", LayoutItems.item(135), 4),
                Arguments.of("item 136", LayoutItems.item(136), 5),
                Arguments.of("item 181", LayoutItems.item(181), 7));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(String g, ReaderItems.Item item, int taken) {
        SupportsPipelines.Rendered out = renderAfter(item.theme(), item.in(), taken, null);
        assertThat(out.html()).as(g + " html: " + item.desc()).isEqualTo(item.html());
        assertThat(out.css()).as(g + " stored CSS: " + item.desc()).isEqualTo(item.css());
    }

    @Test
    void counterAdvancesForUnsupportedTypes() {
        // items 134 then 135 in one request: the fixed group the theme does not allow still took wp-container-4
        String markup = LayoutItems.item(134).in() + LayoutItems.item(135).in();
        SupportsPipelines.Rendered out = renderAfter("block", markup, 3, null);
        assertThat(out.html())
                .isEqualTo(
                        "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">One</p></div><div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow wp-container-5 is-position-sticky\"><p class=\"wp-block-paragraph\">One</p></div>");
        assertThat(out.css()).isEqualTo(".wp-container-5{position:sticky;z-index:10;}");

        // php: a non-empty style.position takes a number whatever its shape (a text, a list, an unknown or non-text
        // type, sides only); PHP-empty ones ({}, 0, "0") and an unsupported block (core/cover) take none
        StringBuilder in = new StringBuilder();
        for (String position : new String[] {
            "\"sticky\"", "[\"sticky\"]", "{\"type\":\"Sticky\"}", "{\"type\":[\"sticky\"]}", "{\"type\":0}",
            "{\"top\":\"1px\"}", "{}", "0", "\"0\"", "1"
        }) {
            in.append(group("{\"style\":{\"position\":" + position + "}}"));
        }
        in.append(
                "<!-- wp:cover {\"style\":{\"position\":{\"type\":\"sticky\"}}} --><div class=\"wp-block-cover\">x</div>"
                        + "<!-- /wp:cover -->");
        in.append(group("{\"style\":{\"position\":{\"type\":\"sticky\"}}}"));
        SupportsPipelines.Rendered many = renderAfter("block", in.toString(), 0, null);
        assertThat(many.html()).endsWith(STICKY_OPEN + "wp-container-8 is-position-sticky\">x</div>");
        assertThat(many.css()).isEqualTo(".wp-container-8{position:sticky;z-index:10;}");
    }

    private static final String STICKY_OPEN =
            "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow ";

    @Test
    void topOffsetAsPhpInterpolatesIt() {
        // php (theme block): the integer 0 and "0" become 0px, a float zero stays PHP's text, true is 1, false is
        // empty, an array is "Array" (a PHP warning), an integer beyond 64 bits is PHP's float text
        String[][] cases = {
            {"0", "0px"},
            {"0.0", "0"},
            {"-0.0", "-0"},
            {"1.5", "1.5"},
            {"true", "1"},
            {"false", ""},
            {"[\"a\"]", "Array"},
            {"\"1e2\"", "1e2"},
            {"12345678901234567890", "1.2345678901235E+19"}
        };
        for (String[] c : cases) {
            SupportsPipelines.Rendered out = renderAfter(
                    "block", group("{\"style\":{\"position\":{\"type\":\"sticky\",\"top\":" + c[0] + "}}}"), 0, null);
            assertThat(out.html()).as(c[0]).isEqualTo(STICKY_OPEN + "wp-container-1 is-position-sticky\">x</div>");
            assertThat(out.css())
                    .as(c[0])
                    .isEqualTo(".wp-container-1{top:calc(" + c[1]
                            + " + var(--wp-admin--admin-bar--position-offset, 0px));position:sticky;z-index:10;}");
        }
    }

    @Test
    void otherSidesGoToTheStyleEngineAsTheyAre() {
        // php: a null top is left out; the integer 0, an array, true and a float are dropped by the engine; "0" stays
        SupportsPipelines.Rendered out = renderAfter(
                "block",
                group(
                        "{\"style\":{\"position\":{\"type\":\"sticky\",\"top\":null,\"left\":0,\"right\":\"0\",\"bottom\":[1]}}}"),
                0,
                null);
        assertThat(out.html()).isEqualTo(STICKY_OPEN + "wp-container-1 is-position-sticky\">x</div>");
        assertThat(out.css()).isEqualTo(".wp-container-1{right:0;position:sticky;z-index:10;}");
        out = renderAfter(
                "block",
                group("{\"style\":{\"position\":{\"type\":\"sticky\",\"left\":true,\"right\":1.5}}}"),
                0,
                null);
        assertThat(out.css()).isEqualTo(".wp-container-1{position:sticky;z-index:10;}");
    }

    @Test
    void longTopOffsetIsKeptWhereWordPressDropsIt() {
        // lib-wp-kses difference 3: WordPress's safecss_filter_attr gives up on a declaration of about 8 KB (PCRE
        // limits) and drops the top, its CSS being ".wp-container-1{position:sticky;z-index:10;}" (php); QuarkWord's
        // sanitiser keeps it. The classes are the same in both.
        String top = "1".repeat(8997) + "px";
        SupportsPipelines.Rendered out = renderAfter(
                "block", group("{\"style\":{\"position\":{\"type\":\"sticky\",\"top\":\"" + top + "\"}}}"), 0, null);
        assertThat(out.html()).isEqualTo(STICKY_OPEN + "wp-container-1 is-position-sticky\">x</div>");
        assertThat(out.css())
                .isEqualTo(".wp-container-1{top:calc(" + top
                        + " + var(--wp-admin--admin-bar--position-offset, 0px));position:sticky;z-index:10;}");
    }

    @Test
    void existingClassesAreKeptOnce() {
        // php: the classes are added token by token, so a class the markup already has is not repeated
        SupportsPipelines.Rendered out = renderAfter(
                "block",
                "<!-- wp:group {\"style\":{\"position\":{\"type\":\"sticky\"}}} --><div class=\"wp-block-group wp-container-99"
                        + " is-position-sticky\">x</div><!-- /wp:group -->",
                20,
                null);
        assertThat(out.html())
                .isEqualTo(
                        "<div class=\"wp-block-group wp-container-99 is-position-sticky is-layout-flow wp-block-group-is-layout-flow wp-container-21\">x</div>");
        assertThat(out.css()).isEqualTo(".wp-container-21{position:sticky;z-index:10;}");
    }

    @Test
    void fixedNeedsTheThemeSettingExactlyTrue() {
        // php: theme block with {"settings":{"position":{"fixed":true}}} merged into its theme.json
        ObjectNode fixed = settings("block");
        ((ObjectNode) fixed.path("settings").path("position")).put("fixed", true);
        SupportsPipelines.Rendered out = renderAfter(
                "block",
                group("{\"style\":{\"position\":{\"type\":\"fixed\",\"top\":\"0\"}}}")
                        + group(
                                "{\"style\":{\"position\":{\"type\":\"fixed\",\"top\":0,\"bottom\":\"0\",\"left\":\"1px\",\"right\":\"2px\"}}}")
                        + group("{\"style\":{\"position\":{\"type\":\"sticky\",\"top\":\"0\"}}}"),
                0,
                fixed);
        assertThat(out.html())
                .isEqualTo(STICKY_OPEN + "wp-container-1 is-position-fixed\">x</div>" + STICKY_OPEN
                        + "wp-container-2 is-position-fixed\">x</div>" + STICKY_OPEN
                        + "wp-container-3 is-position-sticky\">x</div>");
        assertThat(out.css())
                .isEqualTo(
                        ".wp-container-1{top:calc(0px + var(--wp-admin--admin-bar--position-offset, 0px));position:fixed;z-index:10;}"
                                + ".wp-container-2{top:calc(0px + var(--wp-admin--admin-bar--position-offset, 0px));right:2px;bottom:0;left:1px;position:fixed;z-index:10;}"
                                + ".wp-container-3{top:calc(0px + var(--wp-admin--admin-bar--position-offset, 0px));position:sticky;z-index:10;}");

        // php: {"sticky":"1","fixed":1} allows neither
        ObjectNode loose = settings("block");
        ((ObjectNode) loose.path("settings").path("position"))
                .put("sticky", "1")
                .put("fixed", 1);
        out = renderAfter(
                "block",
                group("{\"style\":{\"position\":{\"type\":\"sticky\",\"top\":\"0\"}}}")
                        + group("{\"style\":{\"position\":{\"type\":\"fixed\",\"top\":\"0\"}}}"),
                0,
                loose);
        assertThat(out.html())
                .isEqualTo(
                        "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\">x</div>".repeat(2));
        assertThat(out.css()).isEmpty();
    }

    private static String group(String attributes) {
        return "<!-- wp:group " + attributes + " --><div class=\"wp-block-group\">x</div><!-- /wp:group -->";
    }

    /** The theme fixture's dump, a copy to change. */
    private static ObjectNode settings(String theme) {
        return (ObjectNode) ThemeFixture.load(theme).json().deepCopy();
    }

    /**
     * {@code markup} rendered on {@code theme} in a fresh scope whose {@code wp_unique_id} counter has given out
     * {@code taken} numbers; with {@code dump} (a theme fixture's shape), the scope's settings snapshot is taken from it
     * before any filter reads the theme's.
     */
    static SupportsPipelines.Rendered renderAfter(String theme, String markup, int taken, ObjectNode dump) {
        return ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            for (int i = 0; i < taken; i++) {
                scope.uniqueId("taken-");
            }
            if (dump != null) {
                SettingsSnapshot.of(
                        scope,
                        new FixedGlobalSettings(
                                dump.path("settings"),
                                dump.path("styles"),
                                dump.path("hasThemeJson").asBoolean()));
            }
            return SupportsPipelines.render(theme, markup);
        });
    }
}
