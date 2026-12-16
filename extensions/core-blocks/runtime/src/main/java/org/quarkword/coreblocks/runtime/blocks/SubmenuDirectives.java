package org.quarkword.coreblocks.runtime.blocks;

import java.util.Objects;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * The directives an interactive navigation with submenus writes on its submenus, as WordPress writes them: one
 * forward walk over the navigation's inner markup with a single cursor, no recursion.
 *
 * <p>For each {@code <li>} whose class holds {@code has-child}, in document order, the item gets the submenu's
 * directives (and the hover pair when the navigation opens its submenus on hover); then the cursor moves on to the
 * <em>next</em> {@code button.wp-block-navigation-submenu__toggle} and, from there, to the <em>next</em>
 * {@code ul.wp-block-navigation__submenu-container}, wherever they are, before it looks for the next item. So an item
 * without a toggle sends the cursor past every later item to a later toggle, or to the end of the markup, and those
 * items are left as they are, as in WordPress. New attributes go right after the tag name; an attribute the tag
 * already has is rewritten where it is. Linear in the markup.
 */
final class SubmenuDirectives {

    /** The submenu context, written as WordPress writes it, with its spaces. */
    static final String CONTEXT = "{ \"submenuOpenedBy\": { \"click\": false, \"hover\": false, \"focus\": false },"
            + " \"type\": \"submenu\", \"modal\": null, \"previousFocus\": null }";

    private static final TagQuery ITEM = new TagQuery("LI", "has-child", 1, false);

    private static final TagQuery TOGGLE = new TagQuery("BUTTON", "wp-block-navigation-submenu__toggle", 1, false);

    private static final TagQuery SUBMENU = new TagQuery("UL", "wp-block-navigation__submenu-container", 1, false);

    private SubmenuDirectives() {}

    /** {@code html} with the submenu directives (see the class); {@code hover} adds the pointer pair to each item. */
    static String add(String html, boolean hover) {
        Objects.requireNonNull(html, "html");
        HtmlTagProcessor tags = new HtmlTagProcessor(html);
        while (tags.nextTag(ITEM)) {
            tags.setAttribute("data-wp-interactive", "core/navigation");
            tags.setAttribute("data-wp-context", CONTEXT);
            tags.setAttribute("data-wp-watch", "callbacks.initMenu");
            tags.setAttribute("data-wp-on--focusout", "actions.handleMenuFocusout");
            tags.setAttribute("data-wp-on--keydown", "actions.handleMenuKeydown");
            tags.setAttribute("tabindex", "-1");
            if (hover) {
                tags.setAttribute("data-wp-on--pointerenter", "actions.openMenuOnHover");
                tags.setAttribute("data-wp-on--pointerleave", "actions.closeMenuOnHover");
            }
            if (tags.nextTag(TOGGLE)) {
                tags.setAttribute("data-wp-on--click", "actions.toggleMenuOnClick");
                tags.setAttribute("data-wp-bind--aria-expanded", "state.isSubmenuOpen");
            }
            if (tags.nextTag(SUBMENU)) {
                tags.setAttribute("data-wp-on--focus", "actions.openMenuOnFocus");
            }
        }
        return tags.getUpdatedHtml();
    }
}
