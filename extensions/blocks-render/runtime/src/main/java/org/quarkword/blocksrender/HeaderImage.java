package org.quarkword.blocksrender;

import java.util.Map;

/**
 * WordPress's {@code get_header_image_tag()} for the current site's active theme, as a theme prints it in its page
 * header. The image, its size and its alternative text come from the theme mods {@code header_image} and
 * {@code header_image_data} and the theme's {@code custom-header} support, read on every call. Calls run in the
 * request's render scope, whose content-media count the image takes part in.
 */
public interface HeaderImage {

    /**
     * {@code get_header_image_tag(attr)}: {@code ""} when there is no header image; else the {@code <img ... />} tag
     * WordPress prints.
     *
     * <ul>
     *   <li>The image is the {@code header_image} mod; without one the support's {@code default-image}, whose
     *       {@code %s} is the theme's template directory URI (a child theme's parent) and {@code %2$s} the stylesheet
     *       directory URI. A stored mod is never formatted. The value {@code remove-header}, an empty text, a value
     *       that is not a text, a URL whose protocol WordPress refuses ({@code javascript:}) and the random-header
     *       values {@code random-default-image} and {@code random-uploaded-image} give no image. The URL is trimmed,
     *       a scheme-relative one and one of any {@code word://} scheme get {@code http} (or {@code https} on a secure
     *       request), then it is sanitised as {@code esc_url_raw} does.
     *   <li>Its attributes are, in order, {@code src}, {@code width} and {@code height} (each the {@code absint} of
     *       {@code header_image_data}'s value when the mod holds that key, else of the support's), and {@code alt}
     *       (the raw alternative text of the attachment {@code header_image_data} names, else {@code ""}; never the
     *       site name); then the caller's {@code attr}, which replaces a value in place or adds a key at the end; then,
     *       for an attachment header without a caller {@code srcset}, the {@code srcset} of the image shown at those
     *       dimensions and its {@code sizes} (the caller's when given), both only when both exist; then the loading
     *       attributes of the {@code get_header_image_tag} context for the keys not set yet. A {@code loading},
     *       {@code fetchpriority} or {@code decoding} that is empty as PHP reads it ({@code ""} or {@code "0"}) is
     *       left out. Every value is attribute-escaped.
     *   <li>The {@code get_header_image_tag} context takes the image as in the viewport wherever it renders (before the
     *       header, in or after the loop, after the footer): it gets the request's one high-priority slot when it is
     *       large enough and the slot is free, and counts toward the request's media only when it has at least the
     *       priority pixel count.
     * </ul>
     *
     * @param attr the caller's attributes in order (an empty map for none)
     */
    String html(Map<String, String> attr);
}
