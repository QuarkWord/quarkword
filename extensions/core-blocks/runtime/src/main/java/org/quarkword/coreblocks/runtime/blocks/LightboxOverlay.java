package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpkses.Kses;

/**
 * The image lightbox's overlay, printed once at the end of the page's body when an image of the request got the
 * lightbox (WordPress's {@code block_core_image_print_lightbox_overlay}, hooked to {@code wp_footer} at priority 10
 * when the first such image renders, so after the duotone SVG filters): the dialog with its close, previous and next
 * buttons, the two image containers the script fills, a live region and the scrim. The close buttons' fill is
 * {@code #000} and the scrim's background {@code #fff}; with a theme.json, the global styles' text colour and
 * background replace them when they are not empty as PHP reads them, escaped as attribute values (a value is never
 * checked as a colour, as WordPress does not check it; it stays inside its attribute). The markup is WordPress's, tabs
 * and line breaks included. The once-per-request mark is a slot of the request's {@link RenderScope}.
 */
final class LightboxOverlay {

    /** The {@code wp_footer} priority of the overlay. */
    static final int OVERLAY_PRIORITY = 10;

    private static final String DEFAULT_CLOSE = "#000";

    private static final String DEFAULT_BACKGROUND = "#fff";

    private boolean added;

    private LightboxOverlay() {}

    /** Adds the overlay to {@code scope}'s footer markup, unless the request already has it. */
    static void addOnce(RenderScope scope, GlobalSettings settings) {
        LightboxOverlay overlay = scope.slot(LightboxOverlay.class, LightboxOverlay::new);
        if (overlay.added) {
            return;
        }
        overlay.added = true;
        String close = DEFAULT_CLOSE;
        String background = DEFAULT_BACKGROUND;
        if (settings.themeHasThemeJson()) {
            close = colour(settings.style("color", "text").orElse(null), close);
            background = colour(settings.style("color", "background").orElse(null), background);
        }
        // block_core_image_print_lightbox_overlay, hooked to wp_footer at priority 10 while the image renders
        scope.assets().addFooterMarkup(markup(close, background), OVERLAY_PRIORITY);
    }

    /**
     * A global style colour as the overlay writes it: in PHP's string form, escaped as an attribute value, when it is
     * not empty as PHP reads it ({@code ""}, {@code "0"}, {@code 0}, {@code false} and an empty list are), else
     * {@code fallback}. A list or an object that is not empty prints {@code Array}, as PHP converts it.
     */
    private static String colour(JsonNode value, String fallback) {
        if (!PhpValues.truthy(value)) {
            return fallback;
        }
        String text = PhpValues.scalarString(value);
        return Kses.escAttr(text == null ? "Array" : text);
    }

    /**
     * The overlay with the close buttons' fill {@code close} and the scrim's background {@code background}, as given.
     */
    static String markup(String close, String background) {
        Objects.requireNonNull(close, "close");
        Objects.requireNonNull(background, "background");
        return "\t\t<div\n"
                + "\t\t\tclass=\"wp-lightbox-overlay zoom\"\n"
                + "\t\t\taria-label=\"Enlarged images\"\n"
                + "\t\t\tdata-wp-interactive=\"core/image\"\n"
                + "\t\t\tdata-wp-router-region='{ \"id\": \"core/image-overlay\", \"attachTo\": \"body\" }'\n"
                + "\t\t\tdata-wp-key=\"wp-lightbox-overlay\"\n"
                + "\t\t\tdata-wp-context='{}'\n"
                + "\t\t\tdata-wp-bind--role=\"state.roleAttribute\"\n"
                + "\t\t\tdata-wp-bind--aria-label=\"state.ariaLabel\"\n"
                + "\t\t\tdata-wp-bind--aria-modal=\"state.ariaModal\"\n"
                + "\t\t\tdata-wp-class--active=\"state.overlayEnabled\"\n"
                + "\t\t\tdata-wp-class--show-closing-animation=\"state.overlayOpened\"\n"
                + "\t\t\tdata-wp-watch---focus=\"callbacks.setOverlayFocus\"\n"
                + "\t\t\tdata-wp-watch---inert=\"callbacks.setInertElements\"\n"
                + "\t\t\tdata-wp-on--keydown=\"actions.handleKeydown\"\n"
                + "\t\t\tdata-wp-on--touchstart=\"actions.handleTouchStart\"\n"
                + "\t\t\tdata-wp-on--touchmove=\"actions.handleTouchMove\"\n"
                + "\t\t\tdata-wp-on--touchend=\"actions.handleTouchEnd\"\n"
                + "\t\t\tdata-wp-on--click=\"actions.hideLightbox\"\n"
                + "\t\t\tdata-wp-on-window--resize=\"callbacks.setOverlayStyles\"\n"
                + "\t\t\tdata-wp-on-window--scroll=\"actions.handleScroll\"\n"
                + "\t\t\tdata-wp-bind--style=\"state.overlayStyles\"\n"
                + "\t\t\ttabindex=\"-1\"\n"
                + "\t\t\t>\n"
                + "\t\t\t\t<button type=\"button\" style=\""
                + "fill:"
                + close
                + "\" class=\"wp-lightbox-close-button\" data-wp-bind--aria-label=\"state.closeButtonAriaLabel\">\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-close-icon\""
                + " data-wp-bind--hidden=\"!state.hasNavigationIcon\"><svg xmlns=\"http://www.w3.org/2000/svg\""
                + " viewBox=\"0 0 24 24\" width=\"20\" height=\"20\" aria-hidden=\"true\" focusable=\"false\"><path"
                + " d=\"m13.06 12 6.47-6.47-1.06-1.06L12 10.94 5.53 4.47 4.47 5.53 10.94 12l-6.47 6.47 1.06 1.06L12"
                + " 13.06l6.47 6.47 1.06-1.06L13.06 12Z\"></path></svg></span>\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-close-text\""
                + " data-wp-bind--hidden=\"!state.hasNavigationText\">Close</span>\n"
                + "\t\t\t\t</button>\n"
                + "\t\t\t\t<button type=\"button\" style=\""
                + "fill:"
                + close
                + "\" class=\"wp-lightbox-navigation-button wp-lightbox-navigation-button-prev\""
                + " data-wp-bind--hidden=\"!state.hasNavigation\" data-wp-on--click=\"actions.showPreviousImage\""
                + " data-wp-bind--aria-label=\"state.prevButtonAriaLabel\">\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-icon\""
                + " data-wp-bind--hidden=\"!state.hasNavigationIcon\"><svg xmlns=\"http://www.w3.org/2000/svg\""
                + " viewBox=\"0 0 24 24\" width=\"28\" height=\"28\" aria-hidden=\"true\" focusable=\"false\"><path"
                + " d=\"M14.6 7l-1.2-1L8 12l5.4 6 1.2-1-4.6-5z\"></path></svg></span>\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-text\""
                + " data-wp-bind--hidden=\"!state.hasNavigationText\">Previous</span>\n"
                + "\t\t\t\t</button>\n"
                + "\t\t\t\t<div class=\"lightbox-image-container\">\n"
                + "\t\t\t\t\t<figure data-wp-bind--class=\"state.selectedImage.figureClassNames\""
                + " data-wp-bind--style=\"state.figureStyles\">\n"
                + "\t\t\t\t\t\t<img data-wp-bind--alt=\"state.selectedImage.alt\""
                + " data-wp-bind--class=\"state.selectedImage.imgClassNames\" data-wp-bind--style=\"state.imgStyles\""
                + " data-wp-bind--src=\"state.selectedImage.currentSrc\">\n"
                + "\t\t\t\t\t</figure>\n"
                + "\t\t\t\t</div>\n"
                + "\t\t\t\t<div class=\"lightbox-image-container\">\n"
                + "\t\t\t\t\t<figure data-wp-bind--class=\"state.selectedImage.figureClassNames\""
                + " data-wp-bind--style=\"state.figureStyles\">\n"
                + "\t\t\t\t\t\t<img\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--alt=\"state.selectedImage.alt\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--class=\"state.selectedImage.imgClassNames\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--style=\"state.imgStyles\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--src=\"state.enlargedSrc\"\n"
                + "\t\t\t\t\t\t\tdata-wp-bind--srcset=\"state.enlargedSrcset\"\n"
                + "\t\t\t\t\t\t\tsizes=\"100vw\"\n"
                + "\t\t\t\t\t\t>\n"
                + "\t\t\t\t\t</figure>\n"
                + "\t\t\t\t</div>\n"
                + "\t\t\t\t<button type=\"button\" style=\""
                + "fill:"
                + close
                + "\" class=\"wp-lightbox-navigation-button wp-lightbox-navigation-button-next\""
                + " data-wp-bind--hidden=\"!state.hasNavigation\" data-wp-on--click=\"actions.showNextImage\""
                + " data-wp-bind--aria-label=\"state.nextButtonAriaLabel\">\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-text\""
                + " data-wp-bind--hidden=\"!state.hasNavigationText\">Next</span>\n"
                + "\t\t\t\t\t<span class=\"wp-lightbox-navigation-icon\""
                + " data-wp-bind--hidden=\"!state.hasNavigationIcon\"><svg xmlns=\"http://www.w3.org/2000/svg\""
                + " viewBox=\"0 0 24 24\" width=\"28\" height=\"28\" aria-hidden=\"true\" focusable=\"false\"><path"
                + " d=\"M10.6 6L9.4 7l4.6 5-4.6 5 1.2 1 5.4-6z\"></path></svg></span>\n"
                + "\t\t\t\t</button>\n"
                + "\t\t\t\t<div data-wp-text=\"state.ariaLabel\" aria-live=\"polite\" aria-atomic=\"true\""
                + " class=\"screen-reader-text\"></div>\n"
                + "\t\t\t\t<div class=\"scrim\" style=\""
                + "background-color: "
                + background
                + "\" aria-hidden=\"true\"></div>\n"
                + "\t\t</div>";
    }
}
