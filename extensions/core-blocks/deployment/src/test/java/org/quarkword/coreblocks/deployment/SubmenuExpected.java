package org.quarkword.coreblocks.deployment;

import static org.quarkword.coreblocks.deployment.NavigationExpected.item;

/**
 * WordPress's output for navigations with submenus, as its php runs print it with directive processing off: the
 * submenu directives of an interactive navigation, written by its forward walk, and the navigations around them. The
 * pieces every case repeats are named once; page links write the home address as {@code {home}} and each page's id as
 * {@code {<name>}}.
 */
final class SubmenuExpected {

    private SubmenuExpected() {}

    static final String NAVIGATION_VIEW = "@wordpress/block-library/navigation/view";

    static final String PLAIN_NAV =
            "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"";

    static final String LIST = "<ul class=\"wp-block-navigation__container wp-block-navigation\"";

    static final String SUBMENU_LIST = "class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\">";

    /** The directives every decorated item gets first, with a space after them. */
    static final String LI = "data-wp-context=\"{ &quot;submenuOpenedBy&quot;: { &quot;click&quot;: false,"
            + " &quot;hover&quot;: false, &quot;focus&quot;: false }, &quot;type&quot;: &quot;submenu&quot;,"
            + " &quot;modal&quot;: null, &quot;previousFocus&quot;: null }\" data-wp-interactive=\"core/navigation\""
            + " data-wp-on--focusout=\"actions.handleMenuFocusout\" data-wp-on--keydown=\"actions.handleMenuKeydown\" ";

    /** The hover pair of an item, with a space after it. */
    static final String HOVER = "data-wp-on--pointerenter=\"actions.openMenuOnHover\""
            + " data-wp-on--pointerleave=\"actions.closeMenuOnHover\" ";

    /** The directives every decorated item gets last, with a space after them. */
    static final String WATCH = "data-wp-watch=\"callbacks.initMenu\" tabindex=\"-1\" ";

    /** A decorated toggle's directives, with a space after them. */
    static final String TOGGLE =
            "data-wp-bind--aria-expanded=\"state.isSubmenuOpen\" data-wp-on--click=\"actions.toggleMenuOnClick\" ";

    /** A decorated submenu list's directive, with a space after it. */
    static final String FOCUS = "data-wp-on--focus=\"actions.openMenuOnFocus\" ";

    static final String CHEVRON = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\""
            + " viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path"
            + " d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg>";

    /** A submenu's link to {@code https://example.com/<label>}. */
    static String anchor(String label) {
        return "<a class=\"wp-block-navigation-item__content\" href=\"https://example.com/" + label + "\"><span"
                + " class=\"wp-block-navigation-item__label\">" + label + "</span></a>";
    }

    /** The rest of a hover or always submenu's toggle after its directives: its label, classes and chevron. */
    static String iconToggle(String label) {
        return "aria-label=\"" + label + " submenu\" class=\"wp-block-navigation__submenu-icon"
                + " wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">" + CHEVRON + "</button>";
    }

    /** The rest of a click submenu's toggle after its directives, and the chevron after it. */
    static String clickToggle(String label) {
        return "aria-label=\"" + label + " submenu\" class=\"wp-block-navigation-item__content"
                + " wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span"
                + " class=\"wp-block-navigation-item__label\">" + label + "</span></button><span"
                + " class=\"wp-block-navigation__submenu-icon\">" + CHEVRON + "</span>";
    }

    static final String NESTED_HOVER = PLAIN_NAV + ">" + LIST + "><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "<li "
            + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("I") + "<button " + TOGGLE + iconToggle("I") + "<ul " + FOCUS + SUBMENU_LIST + item("l")
            + "</ul></li></ul></li></ul></nav>";
    static final String MODES = "[click]" + PLAIN_NAV + " aria-label=\"click\">" + LIST + " aria-label=\"click\"><li "
            + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[hover]" + PLAIN_NAV
            + " aria-label=\"hover\">" + LIST + " aria-label=\"hover\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[always]" + PLAIN_NAV + " aria-label=\"always\">" + LIST
            + " aria-label=\"always\"><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-always wp-block-navigation-submenu\">" + anchor("P")
            + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[always-noicon]" + PLAIN_NAV + " aria-label=\"always-noicon\">" + LIST
            + " aria-label=\"always-noicon\"><li class=\"wp-block-navigation-item has-child open-always wp-block-navigation-submenu\">"
            + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[click-noicon]" + PLAIN_NAV
            + " aria-label=\"click-noicon\">" + LIST + " aria-label=\"click-noicon\"><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[legacy-true]"
            + PLAIN_NAV + " aria-label=\"legacy-true\">" + LIST + " aria-label=\"legacy-true\"><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[legacy-false-always]" + PLAIN_NAV + " aria-label=\"legacy-false-always\">" + LIST
            + " aria-label=\"legacy-false-always\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[legacy-null-click]" + PLAIN_NAV + " aria-label=\"legacy-null-click\">" + LIST
            + " aria-label=\"legacy-null-click\"><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[legacy-one]"
            + PLAIN_NAV + " aria-label=\"legacy-one\">" + LIST + " aria-label=\"legacy-one\"><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[legacy-zero-str]"
            + PLAIN_NAV + " aria-label=\"legacy-zero-str\">" + LIST + " aria-label=\"legacy-zero-str\"><li " + LI
            + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[legacy-x]" + PLAIN_NAV + " aria-label=\"legacy-x\">" + LIST
            + " aria-label=\"legacy-x\"><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[legacy-list]"
            + PLAIN_NAV + " aria-label=\"legacy-list\">" + LIST + " aria-label=\"legacy-list\"><li " + LI + HOVER
            + WATCH + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[end]";
    static final String CASTS = "[icon-zero-str]" + PLAIN_NAV + " aria-label=\"icon-zero-str\">" + LIST
            + " aria-label=\"icon-zero-str\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
            + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[icon-one-str]" + PLAIN_NAV
            + " aria-label=\"icon-one-str\">" + LIST + " aria-label=\"icon-one-str\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[icon-empty]" + PLAIN_NAV + " aria-label=\"icon-empty\">" + LIST
            + " aria-label=\"icon-empty\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[icon-zero]" + PLAIN_NAV + " aria-label=\"icon-zero\">" + LIST
            + " aria-label=\"icon-zero\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
            + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[icon-null]" + PLAIN_NAV
            + " aria-label=\"icon-null\">" + LIST + " aria-label=\"icon-null\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[icon-false-str]" + PLAIN_NAV + " aria-label=\"icon-false-str\">" + LIST
            + " aria-label=\"icon-false-str\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[icon-list]" + PLAIN_NAV + " aria-label=\"icon-list\">" + LIST
            + " aria-label=\"icon-list\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[vis-case]" + PLAIN_NAV + " aria-label=\"vis-case\">" + LIST
            + " aria-label=\"vis-case\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
            + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[vis-num]" + PLAIN_NAV
            + " aria-label=\"vis-num\">" + LIST
            + " aria-label=\"vis-num\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
            + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>[vis-bogus]" + PLAIN_NAV
            + " aria-label=\"vis-bogus\">" + LIST + " aria-label=\"vis-bogus\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[vis-null]" + PLAIN_NAV + " aria-label=\"vis-null\">" + LIST
            + " aria-label=\"vis-null\"><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>[end]";
    static final String RESPONSIVE_MODES =
            "[always]<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"always\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\" aria-label=\"Open menu\" class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t><svg width=\"24\" height=\"24\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M4 7.5h16v1.5H4z\"></path><path d=\"M4 15h16v1.5H4z\"></path></svg></button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-1\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button aria-label=\"Close menu\" class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"m13.06 12 6.47-6.47-1.06-1.06L12 10.94 5.53 4.47 4.47 5.53 10.94 12l-6.47 6.47 1.06 1.06L12 13.06l6.47 6.47 1.06-1.06L13.06 12Z\"></path></svg></button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-1-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\" aria-label=\"always\"><li "
                    + LI + WATCH
                    + "class=\"wp-block-navigation-item has-child open-always wp-block-navigation-submenu\">"
                    + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
                    + "</ul></li></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>[click]<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"click\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\"  class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t>Menu</button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-2\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button  class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t>Close</button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-2-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\" aria-label=\"click\"><li "
                    + LI + WATCH
                    + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button "
                    + TOGGLE + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
                    + "</ul></li></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>[bogus]<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"bogus\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\"  class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t>Menu</button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-3\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button  class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t>Close</button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-3-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\" aria-label=\"bogus\"><li "
                    + LI + HOVER + WATCH
                    + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
                    + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
                    + "</ul></li></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>[legacy-x]<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"legacy-x\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\"  class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t>Menu</button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-4\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button  class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t>Close</button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-4-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\" aria-label=\"legacy-x\"><li "
                    + LI + WATCH
                    + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button "
                    + TOGGLE + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
                    + "</ul></li></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>[legacy-empty]<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"legacy-empty\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\"  class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t>Menu</button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-5\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button  class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t>Close</button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-5-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\" aria-label=\"legacy-empty\"><li "
                    + LI + HOVER + WATCH
                    + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
                    + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
                    + "</ul></li></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>[end]";
    static final String CURSOR_WITHOUT_TOGGLES =
            "<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\" aria-label=\"Open menu\" class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t><svg width=\"24\" height=\"24\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M4 7.5h16v1.5H4z\"></path><path d=\"M4 15h16v1.5H4z\"></path></svg></button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-1\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button aria-label=\"Close menu\" class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"m13.06 12 6.47-6.47-1.06-1.06L12 10.94 5.53 4.47 4.47 5.53 10.94 12l-6.47 6.47 1.06 1.06L12 13.06l6.47 6.47 1.06-1.06L13.06 12Z\"></path></svg></button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-1-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\"><li "
                    + LI + HOVER + WATCH + "class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
                    + anchor("P1") + "<ul " + SUBMENU_LIST + item("c1")
                    + "</ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
                    + anchor("P2") + "<ul " + SUBMENU_LIST + item("c2")
                    + "</ul></li></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>";
    static final String CURSOR_CLICK = PLAIN_NAV + ">" + LIST + "><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P1") + "<ul " + FOCUS + SUBMENU_LIST + item("c1")
            + "</ul></li><li class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"P2 submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P2</span></button></li><li "
            + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P3") + "<ul " + FOCUS + SUBMENU_LIST + item("c3") + "</ul></li></ul></nav>";
    static final String CUSTOM_HTML = PLAIN_NAV + ">" + LIST + "><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li><ul><li " + LI + HOVER
            + "class=\"x has-child\" tabindex=\"-1\" data-wp-watch=\"callbacks.initMenu\"><button data-wp-bind--aria-expanded=\"state.isSubmenuOpen\" class=\"wp-block-navigation-submenu__toggle\" data-wp-on--click=\"actions.toggleMenuOnClick\">t</button><ul "
            + FOCUS
            + "class=\"wp-block-navigation__submenu-container\">x</ul></li><li class=\"HAS-CHILD\">u</li></ul></ul></nav>";
    static final String CUSTOM_HTML_ONLY =
            "<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\"  class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t>Menu</button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-1\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button  class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t>Close</button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-1-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\"><ul><li class=\"has-child\">u</li></ul></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>";
    static final String NO_SUBMENUS = PLAIN_NAV + ">" + LIST + ">" + item("a") + "</ul></nav>";
    static final String NO_ICON =
            PLAIN_NAV + ">" + LIST + "><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
                    + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>";
    static final String CLICK_NO_ICON = PLAIN_NAV + ">" + LIST + "><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>";
    static final String STICKY = PLAIN_NAV + ">" + LIST + "><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>" + PLAIN_NAV + " aria-label=\"Second\">" + LIST + " aria-label=\"Second\">"
            + item("a") + "</ul></nav>";
    static final String STICKY_AFTER_NO_ICON =
            PLAIN_NAV + ">" + LIST + "><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
                    + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>" + PLAIN_NAV
                    + " aria-label=\"Second\">" + LIST + " aria-label=\"Second\">" + item("a") + "</ul></nav>";
    static final String NOT_YET_STICKY = PLAIN_NAV + " aria-label=\"First\">" + LIST + " aria-label=\"First\">"
            + item("a") + "</ul></nav>" + PLAIN_NAV + ">" + LIST
            + "><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">" + anchor("P") + "<ul "
            + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>";
    static final String STICKY_THEN_NO_ICON = PLAIN_NAV + ">" + LIST + "><li " + LI + HOVER + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
            + "</ul></li></ul></nav>" + PLAIN_NAV + " aria-label=\"Second\">" + LIST + " aria-label=\"Second\">"
            + item("a") + "</ul></nav>";
    static final String GROUPED_SUBMENU = PLAIN_NAV + ">" + LIST
            + "><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\"><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + iconToggle("P") + "<ul " + SUBMENU_LIST + item("c")
            + "</ul></li></div></div></ul></nav>";
    static final String SYNCED_SUBMENU = PLAIN_NAV + ">" + LIST
            + "><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("P") + "<button " + iconToggle("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li></ul></nav>";
    static final String CHILDLESS_SUBMENU = PLAIN_NAV + ">" + LIST
            + "><li class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"P submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P</span></button></li></ul></nav>"
            + PLAIN_NAV + " aria-label=\"Second\">" + LIST + " aria-label=\"Second\">" + item("a") + "</ul></nav>";
    static final String STICKY_SYNCED_SUBMENU =
            PLAIN_NAV + " aria-label=\"First\">" + LIST + " aria-label=\"First\"><li " + LI + HOVER + WATCH
                    + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
                    + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
                    + "</ul></li></ul></nav>" + PLAIN_NAV + " aria-label=\"Second\">" + LIST
                    + " aria-label=\"Second\"><li " + LI + HOVER + WATCH
                    + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
                    + anchor("Q") + "<button " + TOGGLE + iconToggle("Q") + "<ul " + FOCUS + SUBMENU_LIST + item("d")
                    + "</ul></li></ul></nav>";
    static final String PAGES_HOVER = PLAIN_NAV + ">" + LIST
            + "><ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li><li "
            + LI + HOVER + WATCH
            + "class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button "
            + TOGGLE + iconToggle("Contact") + "<ul " + FOCUS
            + "class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul></ul></nav>";
    static final String PAGES_CLICK = PLAIN_NAV + ">" + LIST
            + "><ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li><li "
            + LI + WATCH
            + "class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-click\"><button " + TOGGLE
            + "aria-label=\"Contact submenu\" class=\" wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Contact</button><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\">"
            + CHEVRON + "</span><ul " + FOCUS
            + "class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-click has-background has-contrast-background-color\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul></ul></nav>";
    static final String PAGES_FLAT = PLAIN_NAV + ">" + LIST
            + "><ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a></li></ul></ul></nav>";
    static final String PAGES_PRIVATE_PARENT = PLAIN_NAV + ">" + LIST
            + "><ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li></ul></ul></nav>";
    static final String PAGES_DRAFT_PARENT = PLAIN_NAV + ">" + LIST
            + "><ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li></ul></ul></nav>";
    static final String PAGES_LEAF_PARENT = PLAIN_NAV + " aria-label=\"N\"></nav>" + PLAIN_NAV
            + " aria-label=\"Second\">" + LIST + " aria-label=\"Second\">" + item("a") + "</ul></nav>";
    static final String FALLBACK_PAGES = PLAIN_NAV + ">" + LIST
            + "><ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li><li "
            + LI + HOVER + WATCH
            + "class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button "
            + TOGGLE + iconToggle("Contact") + "<ul " + FOCUS
            + "class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul></ul></nav>";
    static final String FALLBACK_PAGES_RESPONSIVE =
            "<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\" aria-label=\"Open menu\" class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t><svg width=\"24\" height=\"24\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M4 7.5h16v1.5H4z\"></path><path d=\"M4 15h16v1.5H4z\"></path></svg></button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container\"  id=\"modal-1\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button aria-label=\"Close menu\" class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"m13.06 12 6.47-6.47-1.06-1.06L12 10.94 5.53 4.47 4.47 5.53 10.94 12l-6.47 6.47 1.06 1.06L12 13.06l6.47 6.47 1.06-1.06L13.06 12Z\"></path></svg></button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-1-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\"><ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li><li "
                    + LI + HOVER + WATCH
                    + "class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button "
                    + TOGGLE + iconToggle("Contact") + "<ul " + FOCUS
                    + "class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul></ul>\n\t\t\t\t\t\t\t\t\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>";
    static final String PART_IN_OWN_BLOCKS = PLAIN_NAV + " aria-label=\"Outer\">" + LIST + " aria-label=\"Outer\">"
            + item("a") + "<div class=\"wp-block-template-part\">" + PLAIN_NAV + " aria-label=\"Inner 2\">" + LIST
            + " aria-label=\"Inner\"><li " + HOVER + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav></div></ul></nav>";
    static final String PART_IN_MENU = PLAIN_NAV + " aria-label=\"Outer\">" + LIST + ">" + item("a")
            + "<div class=\"wp-block-template-part\">" + PLAIN_NAV + " aria-label=\"Inner\">" + LIST
            + " aria-label=\"Inner\"><li " + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav></div></ul></nav>"
            + PLAIN_NAV + " aria-label=\"Third\">" + LIST + " aria-label=\"Third\">" + item("b") + "</ul></nav>";
    static final String PART_IN_OWN_BLOCKS_THEN_PLAIN = PLAIN_NAV + " aria-label=\"Outer\">" + LIST
            + " aria-label=\"Outer\">" + item("a") + "<div class=\"wp-block-template-part\">" + PLAIN_NAV
            + " aria-label=\"Inner 2\">" + LIST + " aria-label=\"Inner\"><li " + HOVER + LI + WATCH
            + "class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button " + TOGGLE
            + clickToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c") + "</ul></li></ul></nav></div></ul></nav>"
            + PLAIN_NAV + " aria-label=\"Third\">" + LIST + " aria-label=\"Third\">" + item("b") + "</ul></nav>";
    static final String OVERLAY_SUBMENU =
            "<nav class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"R\" \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'><button aria-haspopup=\"dialog\"  class=\"wp-block-navigation__responsive-container-open\" \n\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t>Menu</button>\n\t\t\t\t<div class=\"wp-block-navigation__responsive-container disable-default-overlay\"  id=\"modal-1\" \n\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n\t\t\t\ttabindex=\"-1\"\n\t\t\t>\n\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n\t\t\t>\n\t\t\t\t\t\t\t<button  class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t>Close</button>\n\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n\t\t\t id=\"modal-1-content\">\n\t\t\t\t\t\t\t\t<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\" aria-label=\"R\">"
                    + item("a")
                    + "</ul>\n\t\t\t\t\t\t\t\t<div class=\"wp-block-navigation__overlay-container\"><div class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"In\">"
                    + LIST + " aria-label=\"In\"><li " + LI + HOVER + WATCH
                    + "class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
                    + anchor("P") + "<button " + TOGGLE + iconToggle("P") + "<ul " + FOCUS + SUBMENU_LIST + item("c")
                    + "</ul></li></ul></div></div>\n\t\t\t\t\t\t\t</div>\n\t\t\t\t\t\t</div>\n\t\t\t\t\t</div>\n\t\t\t\t</div></nav>"
                    + PLAIN_NAV + " aria-label=\"After\">" + LIST + " aria-label=\"After\">" + item("b")
                    + "</ul></nav>";
    static final String AFTER =
            PLAIN_NAV + " aria-label=\"After\">" + LIST + " aria-label=\"After\">" + item("b") + "</ul></nav>";
    static final String SYNCED_SUBMENU_SECOND = PLAIN_NAV + " aria-label=\"Second\">" + LIST
            + " aria-label=\"Second\"><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\">"
            + anchor("Q") + "<button " + iconToggle("Q") + "<ul " + SUBMENU_LIST + item("d") + "</ul></li></ul></nav>";

    static final String KEPT_RENDER_SEES_THE_FLAG = PLAIN_NAV + " aria-label=\"Outer\">" + LIST
            + " aria-label=\"Outer\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\">"
            + anchor("P") + "<ul " + SUBMENU_LIST + item("c") + "</ul></li><div class=\"wp-block-template-part\">"
            + PLAIN_NAV + " aria-label=\"Inner 2\">" + LIST + " aria-label=\"Inner\">" + item("i") + "<li " + LI + HOVER
            + WATCH + "class=\"has-child\">h</li></ul></nav></div></ul></nav>";
}
