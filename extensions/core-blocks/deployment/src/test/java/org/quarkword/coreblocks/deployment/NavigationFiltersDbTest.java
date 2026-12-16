package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.NavigationFiltersExpected.*;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The two filters WordPress 7.1.3 adds for {@code core/navigation}, on both databases, with the markup and the
 * {@code block-supports} styles its php runs print for the same blocks (directive processing off): the typography
 * back-compat filter before the block renders, and the filter after it that writes the per-breakpoint layout
 * properties and copies the layout and states classes to the navigation's containers.
 */
class NavigationFiltersDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NavigationFiltersDbTest.class,
            NavigationFiltersExpected.class,
            CoreRenders.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    ThemeSupports theme;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void typographicPresets() {
        // the preset prefixes of the font style, weight, decoration and transform stripped, strikethrough written
        // line-through; other typography keys and other prefixes left to the typography support
        assertRendered(TY_NV12_IN, TY_NV12_HTML, TY_NV12_CSS);
        assertRendered(TY_KEYS_IN, TY_KEYS_HTML, TY_KEYS_CSS);
        assertRendered(TY_PREFIX_IN, TY_PREFIX_HTML, TY_PREFIX_CSS);
        assertRendered(TY_SHAPES_IN, TY_SHAPES_HTML, TY_SHAPES_CSS);
        assertRendered(TY_EMPTY_NAV_IN, TY_EMPTY_NAV_HTML, TY_EMPTY_NAV_CSS);
    }

    @Test
    void otherBlocksKeepTheirPresets() {
        // a paragraph and a navigation link inside the navigation keep the prefixes and strikethrough
        assertRendered(TY_OTHER_BLOCK_IN, TY_OTHER_BLOCK_HTML, TY_OTHER_BLOCK_CSS);
    }

    @Test
    void statesClassCopied() {
        // the first wp-states-<8 hex digits> found in the navigation's own class, copied to every element of
        // wp-block-navigation__container after it, up to an element of a navigation that is not a container
        assertRendered(CC_STATES_IN, CC_STATES_HTML, CC_STATES_CSS);
        assertRendered(ST_READ_IN, ST_READ_HTML, ST_READ_CSS);
        assertRendered(CC_CUSTOM_CLASS_IN, CC_CUSTOM_CLASS_HTML, CC_CUSTOM_CLASS_CSS);
        assertRendered(ST_WALK_IN, ST_WALK_HTML, ST_WALK_CSS);
        assertRendered(ST_WALK_SUB_IN, ST_WALK_SUB_HTML, ST_WALK_SUB_CSS);
        // an element that holds a states class already, the same or another, gets no second one; the layout class
        // is added as any class is
        assertRendered(SUB_STATES_IN, SUB_STATES_HTML, SUB_STATES_CSS);
        assertRendered(OTHER_STATES_IN, OTHER_STATES_HTML, OTHER_STATES_CSS);
        assertRendered(SUB_LAYOUT_IN, SUB_LAYOUT_HTML, SUB_LAYOUT_CSS);
        assertRendered(SUB_OUTER_IN, SUB_OUTER_HTML, SUB_OUTER_CSS);
        assertRendered(SUB_DASH_IN, SUB_DASH_HTML, SUB_DASH_CSS);
        assertRendered(CC_HTML_IN, CC_HTML_HTML, CC_HTML_CSS);
        // a states class inside the navigation (an element of custom HTML, a link's own hover states) is not read
        assertRendered(ST_INNER_ONLY_IN, ST_INNER_ONLY_HTML, ST_INNER_ONLY_CSS);
        assertRendered(ST_LINK_HOVER_IN, ST_LINK_HOVER_HTML, ST_LINK_HOVER_CSS);
    }

    @Test
    void statesClassStopsAtANestedNavigation() throws Exception {
        // a template part between two links holds a navigation: its list gets nothing, nor does anything after it
        fixtures.templatePart(
                theme.stylesheet(),
                "np",
                null,
                "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"Inner\"} -->"
                        + "<!-- wp:navigation-link {\"label\":\"c\",\"url\":\"https://example.com/c\"} /-->"
                        + "<!-- /wp:navigation -->",
                "publish");
        // the part's navigation is named "Inner" (core-blocks D78: WordPress's discarded render of the outer
        // navigation's blocks counted that name once, so it writes "Inner 2")
        assertRendered(
                CC_NESTED_PART_IN,
                CC_NESTED_PART_HTML.replace("aria-label=\"Inner 2\"", "aria-label=\"Inner\""),
                CC_NESTED_PART_CSS);
    }

    @Test
    void viewportLayout() {
        // per breakpoint with a layout, the five layout properties of the saved layout merged with the breakpoint's,
        // under wp-block-navigation-<n> (from the request's wp_unique_id sequence) in the breakpoint's media query
        assertRendered(CC_LAYOUT_IN, CC_LAYOUT_HTML, CC_LAYOUT_CSS);
        assertRendered(CC_LAYOUT_FULL_IN, CC_LAYOUT_FULL_HTML, CC_LAYOUT_FULL_CSS);
        assertRendered(CC_BOTH_IN, CC_BOTH_HTML, CC_BOTH_CSS);
        assertRendered(CC_IDS_IN, CC_IDS_HTML, CC_IDS_CSS);
        assertRendered(CC_EMPTY_IN, CC_EMPTY_HTML, CC_EMPTY_CSS);
        assertRendered(ST_LAYOUT_AND_CLASS_IN, ST_LAYOUT_AND_CLASS_HTML, ST_LAYOUT_AND_CLASS_CSS);
        assertRendered(H_CONTAINER_CLASS_IN, H_CONTAINER_CLASS_HTML, H_CONTAINER_CLASS_CSS);
    }

    @Test
    void viewportLayoutShapes() {
        // a breakpoint layout counts when it is a non-empty object or list; values are compared exactly; a saved
        // layout that is not an object counts as empty; the desktop breakpoint and unknown keys are not read
        assertRendered(LAY_SHAPES_IN, LAY_SHAPES_HTML, LAY_SHAPES_CSS);
        assertRendered(LAY_STR_IN, LAY_STR_HTML, LAY_STR_CSS);
        assertRendered(LAY_TRUE_IN, LAY_TRUE_HTML, LAY_TRUE_CSS);
        assertRendered(LAY_BASE_STR_IN, LAY_BASE_STR_HTML, LAY_BASE_STR_CSS);
        assertRendered(LAY_BASE_LIST_IN, LAY_BASE_LIST_HTML, LAY_BASE_LIST_CSS);
        assertRendered(LAY_TYPES_IN, LAY_TYPES_HTML, LAY_TYPES_CSS);
        assertRendered(LAY_O_LIST_IN, LAY_O_LIST_HTML, LAY_O_LIST_CSS);
        assertRendered(LAY_W_LIST_IN, LAY_W_LIST_HTML, LAY_W_LIST_CSS);
    }

    @Test
    void aNavigationThatWritesNothingTakesNoId() {
        // the navigation stopped by its nesting guard writes nothing and takes no layout id: the next one takes
        // modal-1 and wp-block-navigation-2
        assertRendered(H_GUARDED2_IN, H_GUARDED2_HTML, H_GUARDED2_CSS);
    }

    @Test
    void unchangedWithoutClasses() {
        // neither a layout nor a states class: the markup is the navigation's own, byte for byte, and nothing is stored
        assertRendered(CC_NONE_IN, CC_NONE_HTML, CC_NONE_CSS);
        assertRendered(CC_HOVER_IN, CC_HOVER_HTML, CC_HOVER_CSS);
        assertThat(CC_NONE_CSS).isEmpty();
    }

    private void assertRendered(String markup, String html, String css) {
        Rendered rendered = CoreRenders.doBlocks(rendering, markup, Optional.empty());
        assertThat(rendered.html()).isEqualTo(html);
        assertThat(rendered.supportCss()).isEqualTo(css);
    }
}
