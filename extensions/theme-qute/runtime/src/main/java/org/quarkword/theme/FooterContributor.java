package org.quarkword.theme;

/**
 * An item printed at the end of the page's body, standing for a callback of WordPress's {@code wp_footer}. Every bean
 * of this type is asked once per page, after the head, in the order of {@link #position}; the markup of each is
 * printed as it is given, one after the other.
 */
public interface FooterContributor {

    /** Where the item prints for {@code page}. */
    PagePosition position(PageContext page);

    /** The item's markup for {@code page}; {@code ""} prints nothing. */
    String footer(PageContext page);
}
