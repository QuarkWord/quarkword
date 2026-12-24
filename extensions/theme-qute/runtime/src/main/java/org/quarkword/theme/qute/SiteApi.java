package org.quarkword.theme.qute;

import io.quarkus.qute.RawString;

/**
 * The {@code site} root of the Qute API: the current site as its template tags print it. A member that stands for a
 * WordPress template tag gives that tag's output, escaped as WordPress escapes it there, as markup Qute prints as it
 * is; the other members are plain text, which Qute escapes. Each value is read from the current site when the page
 * first prints it and kept for that page only.
 */
public interface SiteApi {

    /** {@code bloginfo('name')}: the site name through the display filters (texturized, converted, escaped). */
    RawString name();

    /** {@code bloginfo('description')}: the tagline through the same display filters. */
    RawString description();

    /** {@code esc_url(home_url('/'))}: the address of the site's home page. */
    RawString url();

    /** {@code get_custom_logo()}: the logo's link and image, empty without a logo. */
    RawString customLogo();

    /** {@code get_header_image_tag()}: the header image, empty without one. */
    RawString headerImage();

    /** {@code get_bloginfo('charset')}: the site's character set, {@code UTF-8} when none is stored. */
    String charset();

    /** {@code get_bloginfo('language')}: the site's language, such as {@code en-US}. */
    String language();
}
