package org.quarkword.coreblocks.deployment;

/**
 * WordPress's navigation markup, in the pieces its runs print, for the navigation tests: the plain and responsive
 * navigation classes, the responsive container's text with its white space and icons, byte for byte, and the lists and
 * items of a navigation of links.
 */
final class NavigationExpected {

    private NavigationExpected() {}

    static final String PLAIN = "class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"";

    static final String RESPONSIVE_CLASS =
            "class=\"is-responsive wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"";

    static final String DIRECTIVES =
            " \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\",\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'";

    static final String OPEN = "aria-label=\"Open menu\" class=\"wp-block-navigation__responsive-container-open\"";

    static final String OPEN_ALWAYS =
            "aria-label=\"Open menu\" class=\"wp-block-navigation__responsive-container-open always-shown\"";

    static final String OPEN_TEXT = " class=\"wp-block-navigation__responsive-container-open\"";

    static final String HANDLE =
            "<svg width=\"24\" height=\"24\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M4 7.5h16v1.5H4z\"></path><path d=\"M4 15h16v1.5H4z\"></path></svg>";

    static final String MENU =
            "<svg width=\"24\" height=\"24\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\"><path d=\"M5 5v1.5h14V5H5z\"></path><path d=\"M5 12.8h14v-1.5H5v1.5z\"></path><path d=\"M5 19h14v-1.5H5V19z\"></path></svg>";

    static final String CLOSE =
            "<button aria-label=\"Close menu\" class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"m13.06 12 6.47-6.47-1.06-1.06L12 10.94 5.53 4.47 4.47 5.53 10.94 12l-6.47 6.47 1.06 1.06L12 13.06l6.47 6.47 1.06-1.06L13.06 12Z\"></path></svg></button>";

    static final String OVERLAY_CLOSE = "<button data-wp-on--click=\"actions.closeMenuOnClick\""
            + " class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg"
            + " xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\""
            + " aria-hidden=\"true\" focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1"
            + " 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1z\" /></svg></button>";

    static final String CLOSE_TEXT =
            "<button  class=\"wp-block-navigation__responsive-container-close\" \n\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n\t\t\t>Close</button>";

    /** A plain navigation named {@code name} (none when null), its list labelled {@code listLabel}, holding {@code items}. */
    static String named(String name, String listLabel, String items) {
        return "<nav " + PLAIN + (name == null ? "" : " aria-label=\"" + name + "\"") + ">"
                + "<ul class=\"wp-block-navigation__container wp-block-navigation\""
                + (listLabel == null ? "" : " aria-label=\"" + listLabel + "\"") + ">" + items + "</ul></nav>";
    }

    static String item(String label) {
        return "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/" + label + "\"><span"
                + " class=\"wp-block-navigation-item__label\">" + label + "</span></a></li>";
    }

    /** A navigation inside an overlay part: a div. */
    static String div(String name, String label) {
        return "<div " + PLAIN + (name == null ? "" : " aria-label=\"" + name + "\"") + ">"
                + "<ul class=\"wp-block-navigation__container wp-block-navigation\""
                + (name == null ? "" : " aria-label=\"" + name + "\"") + ">" + item(label) + "</ul></div>";
    }
    /** The responsive list: {@code classes} after the container class, labelled when given, holding link {@code label}. */
    static String ul(String classes, String label, String linkLabel) {
        return "<ul class=\"wp-block-navigation__container " + classes + "wp-block-navigation\""
                + (label == null ? "" : " aria-label=\"" + label + "\"") + ">" + item(linkLabel) + "</ul>";
    }

    /**
     * A responsive navigation as WordPress's runs print it: {@code navAttributes} on the nav, the open button's
     * {@code open} attributes and {@code openContent}, the container's classes after its own ({@code containerTail},
     * which closes the class value and holds the style when the default {@code "  "} gap is not wanted), modal
     * {@code modal}, the {@code close} button, the {@code content} and the {@code overlay}.
     */
    static String container(
            String navAttributes,
            String open,
            String openContent,
            String containerTail,
            int modal,
            String close,
            String content,
            String overlay) {
        String tail = containerTail.contains("\"") ? containerTail : containerTail + "\" ";
        return "<nav " + navAttributes + DIRECTIVES + "><button aria-haspopup=\"dialog\" " + open + " \n"
                + "\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n"
                + "\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n"
                + "\t\t\t>" + openContent + "</button>\n"
                + "\t\t\t\t<div class=\"wp-block-navigation__responsive-container" + tail + " id=\"modal-" + modal
                + "\" \n"
                + "\t\t\t\tdata-wp-class--has-modal-open=\"state.isMenuOpen\"\n"
                + "\t\t\t\tdata-wp-class--is-menu-open=\"state.isMenuOpen\"\n"
                + "\t\t\t\tdata-wp-watch=\"callbacks.initMenu\"\n"
                + "\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n"
                + "\t\t\t\tdata-wp-on--focusout=\"actions.handleMenuFocusout\"\n"
                + "\t\t\t\ttabindex=\"-1\"\n"
                + "\t\t\t>\n"
                + "\t\t\t\t\t<div class=\"wp-block-navigation__responsive-close\" tabindex=\"-1\">\n"
                + "\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-dialog\" \n"
                + "\t\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n"
                + "\t\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n"
                + "\t\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n"
                + "\t\t\t>\n"
                + "\t\t\t\t\t\t\t" + close + "\n"
                + "\t\t\t\t\t\t\t<div class=\"wp-block-navigation__responsive-container-content\" \n"
                + "\t\t\t\tdata-wp-watch=\"callbacks.focusFirstElement\"\n"
                + "\t\t\t id=\"modal-" + modal + "-content\">\n"
                + "\t\t\t\t\t\t\t\t" + content + "\n"
                + "\t\t\t\t\t\t\t\t" + overlay + "\n"
                + "\t\t\t\t\t\t\t</div>\n"
                + "\t\t\t\t\t\t</div>\n"
                + "\t\t\t\t\t</div>\n"
                + "\t\t\t\t</div></nav>";
    }
}
