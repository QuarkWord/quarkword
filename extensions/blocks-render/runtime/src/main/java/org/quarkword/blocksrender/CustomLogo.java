package org.quarkword.blocksrender;

import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * WordPress's {@code get_custom_logo()} for the current site, as a theme prints it in its page header and as the site
 * logo block writes it. Calls run in the request's render scope.
 *
 * <ul>
 *   <li>The logo is the attachment the {@code custom_logo} theme mod names: the {@code site_logo} option whenever that
 *       option exists, whatever it holds ({@code ""} included), else the mod stored for the active theme. The value
 *       names one when PHP reads it as true and it is an integer, a float or a numeric text ({@code is_numeric}: white
 *       space around it, a sign, a fraction or an exponent allowed), whose PHP {@code (int)} is above 0: {@code " 7"},
 *       {@code "7.9"} and {@code "7e0"} name attachment 7; {@code "7abc"}, {@code "-7"}, {@code "0x7"}, {@code true},
 *       a list and an object name none. The logo is a site setting, not a post, so no viewer check applies: an
 *       attachment of the current site shows whoever asks, as in WordPress.
 *   <li>There is no logo when the mod names nothing, or names an attachment that does not exist on the site, is not
 *       an image (its type is not {@code image/...}: a PDF, even with a preview) or has no image file.
 *   <li>The image is {@code wp_get_attachment_image(id, 'full')} with the attributes {@code get_custom_logo} gives:
 *       {@code width} and {@code height} (each left out when 0), {@code src}, {@code class="custom-logo"},
 *       {@code alt}, the loading attributes of the {@code wp_get_attachment_image} context with {@code loading} set
 *       to false (so the image counts as in the viewport, takes the request's one high-priority slot when it is large
 *       enough, and is never lazy or counted; decided on the dimensions before {@code absint}, as WordPress passes
 *       them), and the srcset and sizes of the written dimensions.
 *   <li>The {@code alt} is {@code ""} when the logo is unlinked on the home page; else the site name as
 *       {@code get_bloginfo('name', 'display')} writes it (texturized, characters converted, escaped) when the
 *       attachment's alternative text is empty as PHP reads it ({@code ""} or {@code "0"}); else that text with its
 *       tags stripped and trimmed.
 *   <li>The link is {@code <a href="home_url('/')" class="custom-logo-link" rel="home">}, with
 *       {@code aria-current="page"} on the unpaged front page and on the unpaged blog home that is not the posts page.
 *       When the theme's {@code custom-logo} setting {@code unlink-homepage-logo} is true as PHP reads it, the unpaged
 *       front page writes {@code <span class="custom-logo-link">} instead.
 * </ul>
 */
public interface CustomLogo {

    /** {@code get_custom_logo()}: the logo's link (or span) and image, {@code ""} without a logo. */
    String html();

    /**
     * The logo with its image written at the dimensions {@code resize} gives for the shown file's width and height
     * (the site logo block's width filter); empty without a logo.
     */
    Optional<Logo> logo(UnaryOperator<Size> resize);

    /** The width and height an image is written at, before {@code absint}. */
    record Size(long width, long height) {}

    /**
     * A logo as {@code get_custom_logo} builds it.
     *
     * @param image the {@code <img ... />} tag
     * @param unlinked whether the logo is unlinked on this page (the unpaged front page of a theme asking for it)
     * @param home the escaped home URL the link points to
     * @param current whether the link marks the current page ({@code aria-current="page"})
     */
    record Logo(String image, boolean unlinked, String home, boolean current) {

        /** {@code get_custom_logo()}'s markup: the span when unlinked, else the link. */
        public String html() {
            return unlinked ? "<span class=\"custom-logo-link\">" + image + "</span>" : link("");
        }

        /**
         * The link around the image, with {@code before} (attribute text ending in a space, or {@code ""}) written
         * before its {@code href}.
         */
        public String link(String before) {
            return "<a " + before + "href=\"" + home + "\" class=\"custom-logo-link\" rel=\"home\""
                    + (current ? " aria-current=\"page\"" : "") + ">" + image + "</a>";
        }
    }
}
