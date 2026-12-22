package org.quarkword.theme;

/**
 * An item of the page's head, standing for a callback of WordPress's {@code wp_head}. Every bean of this type is asked
 * once per page, after the page's body has rendered (so it sees what the body queued), in the order of
 * {@link #position}; the markup of each is printed as it is given, one after the other.
 */
public interface HeadContributor {

    /** Where the item prints for {@code page}. */
    PagePosition position(PageContext page);

    /** The item's markup for {@code page}; {@code ""} prints nothing. */
    String head(PageContext page);
}
