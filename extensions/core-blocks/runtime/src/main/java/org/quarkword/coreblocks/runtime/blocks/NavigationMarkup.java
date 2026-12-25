package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Kses;

/**
 * The markup navigation writes around its blocks, as WordPress writes it: the classes and styles it gives the
 * {@code <nav>} and its lists, the responsive container and the overlay template part's touches. The container's
 * text, its white space and its icons are written as WordPress's output has them, byte for byte.
 */
final class NavigationMarkup {

    /** The script module an interactive navigation queues. */
    static final String VIEW_MODULE = "@wordpress/block-library/navigation/view";

    /** The directives a responsive navigation writes on its {@code <nav>}, after the wrapper attributes. */
    static final String NAV_DIRECTIVES = " \n\t\t data-wp-interactive=\"core/navigation\" data-wp-context='"
            + "{\"overlayOpenedBy\":{\"click\":false,\"hover\":false,\"focus\":false},\"type\":\"overlay\","
            + "\"roleAttribute\":\"\",\"ariaLabel\":\"Menu\"}'";

    private static final Map<String, String> JUSTIFIED = Map.of(
            "left", "items-justified-left",
            "right", "items-justified-right",
            "center", "items-justified-center",
            "space-between", "items-justified-space-between");

    private static final String HANDLE_ICON = "<svg width=\"24\" height=\"24\" xmlns=\"http://www.w3.org/2000/svg\""
            + " viewBox=\"0 0 24 24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M4 7.5h16v1.5H4z\"></path>"
            + "<path d=\"M4 15h16v1.5H4z\"></path></svg>";

    private static final String MENU_ICON = "<svg width=\"24\" height=\"24\" xmlns=\"http://www.w3.org/2000/svg\""
            + " viewBox=\"0 0 24 24\"><path d=\"M5 5v1.5h14V5H5z\"></path><path d=\"M5 12.8h14v-1.5H5v1.5z\"></path>"
            + "<path d=\"M5 19h14v-1.5H5V19z\"></path></svg>";

    private static final String CLOSE_ICON = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\""
            + " width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"m13.06 12"
            + " 6.47-6.47-1.06-1.06"
            + "L12 10.94 5.53 4.47 4.47 5.53 10.94 12l-6.47 6.47 1.06 1.06L12 13.06l6.47 6.47 1.06-1.06L13.06 12Z\">"
            + "</path></svg>";

    private static final Kses KSES = Kses.wordPress();

    private NavigationMarkup() {}

    /**
     * Whether the navigation is responsive: its {@code overlayMenu} is text other than {@code never}, or its legacy
     * {@code isResponsive} is set to a value PHP calls true.
     */
    static boolean responsive(JsonNode attributes) {
        JsonNode overlayMenu = attributes.get("overlayMenu");
        boolean menu = overlayMenu != null
                && overlayMenu.isTextual()
                && !overlayMenu.textValue().equals("never");
        return menu || PhpValues.truthy(attributes.get("isResponsive"));
    }

    /**
     * The navigation's own classes, space-separated: its colours, its font size ({@code has-<fontSize>-font-size}),
     * {@code is-responsive}, its layout's {@code items-justified-<left|right|center|space-between>},
     * {@code is-vertical} and {@code no-wrap}, and {@code has-text-decoration-<value>} for a saved text decoration PHP
     * does not call empty. The values are written as saved.
     */
    static String classes(JsonNode attributes, boolean responsive) {
        List<String> classes =
                new ArrayList<>(NavigationColors.navigation(attributes).classes());
        JsonNode fontSize = attributes.get("fontSize");
        if (fontSize != null && fontSize.isTextual()) {
            classes.add("has-" + fontSize.textValue() + "-font-size");
        }
        if (responsive) {
            classes.add("is-responsive");
        }
        JsonNode layout = attributes.get("layout");
        if (layout != null && layout.isObject()) {
            String justify = text(layout.get("justifyContent"));
            String justified = justify == null ? null : JUSTIFIED.get(justify);
            if (justified != null) {
                classes.add(justified);
            }
            if ("vertical".equals(text(layout.get("orientation")))) {
                classes.add("is-vertical");
            }
            if ("nowrap".equals(text(layout.get("flexWrap")))) {
                classes.add("no-wrap");
            }
        }
        JsonNode decoration = textDecoration(attributes);
        if (decoration != null && !decoration.isContainerNode() && PhpValues.truthy(decoration)) {
            classes.add("has-text-decoration-" + PhpValues.phpString(decoration));
        }
        return String.join(" ", classes);
    }

    /**
     * The navigation's own inline style: the saved {@code styles} value (not a block attribute WordPress declares; as
     * PHP writes it as text), then the custom colours, then {@code font-size: <customFontSize>px;} when there is a
     * {@code customFontSize} and no named font size (any value, written as PHP writes it as text).
     */
    static String styles(JsonNode attributes) {
        StringBuilder style = new StringBuilder();
        JsonNode styles = attributes.get("styles");
        if (styles != null) {
            style.append(PhpValues.phpString(styles));
        }
        style.append(NavigationColors.navigation(attributes).style());
        JsonNode fontSize = attributes.get("fontSize");
        if ((fontSize == null || !fontSize.isTextual()) && attributes.has("customFontSize")) {
            style.append("font-size: ")
                    .append(PhpValues.phpString(attributes.get("customFontSize")))
                    .append("px;");
        }
        return style.toString();
    }

    /** The overlay template part as rendered, once navigation has touched it, and whether it holds a close button. */
    record Overlay(String html, boolean closes) {}

    /**
     * WordPress's touches on a rendered overlay part: every {@code button.wp-block-navigation-overlay-close} gets
     * {@code data-wp-on--click="actions.closeMenuOnClick"} and every {@code <img>} {@code fetchpriority="low"}, each
     * set where the tag processor sets it (an existing value replaced in place). One pass over the markup.
     */
    static Overlay overlay(String html) {
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        boolean closes = false;
        while (processor.nextTag()) {
            String tag = processor.getTag();
            if ("BUTTON".equals(tag) && processor.hasClass("wp-block-navigation-overlay-close")) {
                processor.setAttribute("data-wp-on--click", "actions.closeMenuOnClick");
                closes = true;
            } else if ("IMG".equals(tag)) {
                processor.setAttribute("fetchpriority", "low");
            }
        }
        return new Overlay(processor.getUpdatedHtml(), closes);
    }

    /**
     * The responsive container around {@code inner}: the open button, the container {@code modalId} with its overlay
     * colours (or {@code disable-default-overlay} when there is an overlay part), the dialog, the close button (left
     * out when the overlay part has its own) and the content with {@code inner} and the overlay part.
     */
    static String responsiveContainer(JsonNode attributes, String inner, String modalId, Optional<Overlay> overlay) {
        JsonNode hasIcon = attributes.get("hasIcon");
        boolean icon = hasIcon == null || PhpValues.truthy(hasIcon);
        boolean always = "always".equals(text(attributes.get("overlayMenu")));
        String openContent = icon ? ("menu".equals(text(attributes.get("icon"))) ? MENU_ICON : HANDLE_ICON) : "Menu";
        StringBuilder container = new StringBuilder("wp-block-navigation__responsive-container");
        if (always) {
            container.append(" hidden-by-default");
        }
        String style = "";
        if (overlay.isPresent()) {
            container.append(" disable-default-overlay");
        } else {
            NavigationColors.Colours colours = NavigationColors.overlay(attributes);
            for (String name : colours.classes()) {
                container.append(' ').append(name);
            }
            String safe = KSES.safeCss(colours.style());
            if (!safe.isEmpty()) {
                style = "style=\"" + Kses.escAttr(safe) + "\"";
            }
        }
        String close = overlay.isPresent() && overlay.get().closes()
                ? ""
                : "<button " + (icon ? "aria-label=\"Close menu\"" : "")
                        + " class=\"wp-block-navigation__responsive-container-close\" \n"
                        + "\t\t\t\tdata-wp-on--click=\"actions.closeMenuOnClick\"\n"
                        + "\t\t\t>" + (icon ? CLOSE_ICON : "Close") + "</button>";
        String overlayHtml = overlay.map(
                        o -> "<div class=\"wp-block-navigation__overlay-container\">" + o.html() + "</div>")
                .orElse("");
        return "<button aria-haspopup=\"dialog\" " + (icon ? "aria-label=\"Open menu\"" : "")
                + " class=\"wp-block-navigation__responsive-container-open" + (always ? " always-shown" : "")
                + "\" \n"
                + "\t\t\t\tdata-wp-on--click=\"actions.openMenuOnClick\"\n"
                + "\t\t\t\tdata-wp-on--keydown=\"actions.handleMenuKeydown\"\n"
                + "\t\t\t>" + openContent + "</button>\n"
                + "\t\t\t\t<div class=\"" + Kses.escAttr(container.toString()) + "\" " + style + " id=\"" + modalId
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
                + "\t\t\t id=\"" + modalId + "-content\">\n"
                + "\t\t\t\t\t\t\t\t" + inner + "\n"
                + "\t\t\t\t\t\t\t\t" + overlayHtml + "\n"
                + "\t\t\t\t\t\t\t</div>\n"
                + "\t\t\t\t\t\t</div>\n"
                + "\t\t\t\t\t</div>\n"
                + "\t\t\t\t</div>";
    }

    /** {@code style.typography.textDecoration} when the style and its typography are objects. */
    private static JsonNode textDecoration(JsonNode attributes) {
        JsonNode style = attributes.get("style");
        if (style == null || !style.isObject()) {
            return null;
        }
        JsonNode typography = style.get("typography");
        return typography != null && typography.isObject() ? typography.get("textDecoration") : null;
    }

    private static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : null;
    }
}
