package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.quarkword.coreblocks.runtime.Bounded;

/**
 * The submenu directive walk over a navigation's list markup, with WordPress 7.1.3's output for the same navigations
 * (its php runs, directive processing off): one forward cursor, so an item without a toggle sends the cursor past
 * later items; and a bound on the walk over thousands of items, side by side and nested.
 */
class SubmenuDirectivesTest {

    @Test
    void anItemWithoutAToggleSendsTheCursorToTheEnd() {
        // hover, no submenu icons: the first item is decorated, then no toggle follows, so neither its list nor the
        // second item is
        assertThat(SubmenuDirectives.add(CURSOR_IN, true)).isEqualTo(CURSOR_OUT);
    }

    @Test
    void aToggleOfAnotherItemIsSkippedOnTheWayToTheNextItem() {
        // click: no hover pair; the toggle of a submenu without children (no has-child) is skipped
        assertThat(SubmenuDirectives.add(CLICK_IN, false)).isEqualTo(CLICK_OUT);
    }

    @Test
    void markupWithoutItemsIsKept() {
        String html = "<ul class=\"x\"><li class=\"HAS-CHILD has-children\">a</li></ul>";
        assertThat(SubmenuDirectives.add(html, true)).isSameAs(html);
    }

    @Test
    void thousandsOfItemsAreWalkedInOnePassWithoutRecursion() throws Exception {
        String item = "<li class=\"has-child\"><button class=\"wp-block-navigation-submenu__toggle\">t</button>"
                + "<ul class=\"wp-block-navigation__submenu-container\">";
        // 20,000 items side by side, then 20,000 nested ones, each walked on a 256 KB stack
        String siblings = (item + "</ul></li>").repeat(20_000);
        String nested = item.repeat(20_000) + "</ul></li>".repeat(20_000);
        for (String html : new String[] {siblings, nested}) {
            AtomicReference<String> walked = new AtomicReference<>();
            Thread thread = new Thread(
                    null,
                    () -> walked.set(Bounded.bounded("walk", html.length(), () -> SubmenuDirectives.add(html, true))),
                    "walk",
                    256 * 1024);
            thread.start();
            thread.join();
            String out = walked.get();
            assertThat(out).isNotNull();
            assertThat(count(out, "data-wp-on--pointerenter=")).isEqualTo(20_000);
            assertThat(count(out, "data-wp-bind--aria-expanded=")).isEqualTo(20_000);
            assertThat(count(out, "data-wp-on--focus=")).isEqualTo(20_000);
        }
    }

    private static int count(String html, String needle) {
        int count = 0;
        for (int at = html.indexOf(needle); at >= 0; at = html.indexOf(needle, at + needle.length())) {
            count++;
        }
        return count;
    }

    private static final String CURSOR_IN =
            "<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\"><li class=\"wp-block-navigation-item "
                    + "has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://example.com/P1\"><span "
                    + "class=\"wp-block-navigation-item__label\">P1</span></a><ul class=\"wp-block-navigation__submenu-container "
                    + "wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a "
                    + "class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c1\"><span class=\"wp-block-navigation-item__label\">c1</span></a></li></ul></li><li "
                    + "class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" "
                    + "href=\"https://example.com/P2\"><span class=\"wp-block-navigation-item__label\">P2</span></a><ul "
                    + "class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item "
                    + "wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c2\"><span "
                    + "class=\"wp-block-navigation-item__label\">c2</span></a></li></ul></li></ul>";

    private static final String CURSOR_OUT =
            "<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\"><li data-wp-context=\"{ "
                    + "&quot;submenuOpenedBy&quot;: { &quot;click&quot;: false, &quot;hover&quot;: false, &quot;focus&quot;: "
                    + "false }, &quot;type&quot;: &quot;submenu&quot;, &quot;modal&quot;: null, &quot;previousFocus&quot;: "
                    + "null }\" data-wp-interactive=\"core/navigation\" data-wp-on--focusout=\"actions.handleMenuFocusout\" "
                    + "data-wp-on--keydown=\"actions.handleMenuKeydown\" data-wp-on--pointerenter=\"actions.openMenuOnHover\" "
                    + "data-wp-on--pointerleave=\"actions.closeMenuOnHover\" data-wp-watch=\"callbacks.initMenu\" tabindex=\"-1\" "
                    + "class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" "
                    + "href=\"https://example.com/P1\"><span class=\"wp-block-navigation-item__label\">P1</span></a><ul "
                    + "class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item "
                    + "wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c1\"><span "
                    + "class=\"wp-block-navigation-item__label\">c1</span></a></li></ul></li><li class=\"wp-block-navigation-item "
                    + "has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://example.com/P2\"><span "
                    + "class=\"wp-block-navigation-item__label\">P2</span></a><ul class=\"wp-block-navigation__submenu-container "
                    + "wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a "
                    + "class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c2\"><span class=\"wp-block-navigation-item__label\">c2</span></a></li></ul></li></ul>";

    private static final String CLICK_IN =
            "<ul class=\"wp-block-navigation__container wp-block-navigation\"><li class=\"wp-block-navigation-item "
                    + "has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"P1 submenu\" class=\"wp-block-navigation-item__content "
                    + "wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P1</span></button><span "
                    + "class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" "
                    + "height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path "
                    + "d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container "
                    + "wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a "
                    + "class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c1\"><span class=\"wp-block-navigation-item__label\">c1</span></a></li></ul></li><li "
                    + "class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"P2 "
                    + "submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span "
                    + "class=\"wp-block-navigation-item__label\">P2</span></button></li><li class=\"wp-block-navigation-item "
                    + "has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"P3 submenu\" class=\"wp-block-navigation-item__content "
                    + "wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P3</span></button><span "
                    + "class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" "
                    + "height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path "
                    + "d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container "
                    + "wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a "
                    + "class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c3\"><span class=\"wp-block-navigation-item__label\">c3</span></a></li></ul></li></ul>";

    private static final String CLICK_OUT =
            "<ul class=\"wp-block-navigation__container wp-block-navigation\"><li data-wp-context=\"{ &quot;submenuOpenedBy&quot;: "
                    + "{ &quot;click&quot;: false, &quot;hover&quot;: false, &quot;focus&quot;: false }, &quot;type&quot;: "
                    + "&quot;submenu&quot;, &quot;modal&quot;: null, &quot;previousFocus&quot;: null }\" data-wp-interactive=\"core/navigation\" "
                    + "data-wp-on--focusout=\"actions.handleMenuFocusout\" data-wp-on--keydown=\"actions.handleMenuKeydown\" "
                    + "data-wp-watch=\"callbacks.initMenu\" tabindex=\"-1\" class=\"wp-block-navigation-item has-child "
                    + "open-on-click wp-block-navigation-submenu\"><button data-wp-bind--aria-expanded=\"state.isSubmenuOpen\" "
                    + "data-wp-on--click=\"actions.toggleMenuOnClick\" aria-label=\"P1 submenu\" class=\"wp-block-navigation-item__content "
                    + "wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P1</span></button><span "
                    + "class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" "
                    + "height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path "
                    + "d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul data-wp-on--focus=\"actions.openMenuOnFocus\" "
                    + "class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item "
                    + "wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c1\"><span "
                    + "class=\"wp-block-navigation-item__label\">c1</span></a></li></ul></li><li class=\"wp-block-navigation-item "
                    + "open-on-click wp-block-navigation-submenu\"><button aria-label=\"P2 submenu\" class=\"wp-block-navigation-item__content "
                    + "wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P2</span></button></li><li "
                    + "data-wp-context=\"{ &quot;submenuOpenedBy&quot;: { &quot;click&quot;: false, &quot;hover&quot;: "
                    + "false, &quot;focus&quot;: false }, &quot;type&quot;: &quot;submenu&quot;, &quot;modal&quot;: null, "
                    + "&quot;previousFocus&quot;: null }\" data-wp-interactive=\"core/navigation\" data-wp-on--focusout=\"actions.handleMenuFocusout\" "
                    + "data-wp-on--keydown=\"actions.handleMenuKeydown\" data-wp-watch=\"callbacks.initMenu\" tabindex=\"-1\" "
                    + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button data-wp-bind--aria-expanded=\"state.isSubmenuOpen\" "
                    + "data-wp-on--click=\"actions.toggleMenuOnClick\" aria-label=\"P3 submenu\" class=\"wp-block-navigation-item__content "
                    + "wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P3</span></button><span "
                    + "class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" "
                    + "height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path "
                    + "d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul data-wp-on--focus=\"actions.openMenuOnFocus\" "
                    + "class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item "
                    + "wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/c3\"><span "
                    + "class=\"wp-block-navigation-item__label\">c3</span></a></li></ul></li></ul>";
}
