package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The colours navigation writes from its own attributes, as WordPress builds them for the navigation and for its
 * responsive container: a named colour that is set (as text, even {@code ""}) gives its class pair and wins over the
 * custom one; otherwise a custom colour that is set (as text, even {@code ""}) gives the plain class and an inline
 * declaration written as it is. The text colour comes before the background colour.
 */
final class NavigationColors {

    /** The classes, in order, and the inline declarations, each ending in {@code ;} ({@code ""} for none). */
    record Colours(List<String> classes, String style) {

        Colours {
            classes = List.copyOf(classes);
            Objects.requireNonNull(style, "style");
        }
    }

    private NavigationColors() {}

    /** The navigation's own colours: {@code textColor}, {@code customTextColor} and the background pair. */
    static Colours navigation(JsonNode attributes) {
        return of(attributes, "textColor", "customTextColor", "backgroundColor", "customBackgroundColor");
    }

    /** The responsive container's colours: the overlay pairs. */
    static Colours overlay(JsonNode attributes) {
        return of(
                attributes,
                "overlayTextColor",
                "customOverlayTextColor",
                "overlayBackgroundColor",
                "customOverlayBackgroundColor");
    }

    private static Colours of(
            JsonNode attributes, String text, String customText, String background, String customBackground) {
        List<String> classes = new ArrayList<>(4);
        StringBuilder style = new StringBuilder();
        colour(attributes, text, customText, "has-text-color", "-color", "color", classes, style);
        colour(
                attributes,
                background,
                customBackground,
                "has-background",
                "-background-color",
                "background-color",
                classes,
                style);
        return new Colours(classes, style.toString());
    }

    private static void colour(
            JsonNode attributes,
            String named,
            String custom,
            String hasClass,
            String suffix,
            String property,
            List<String> classes,
            StringBuilder style) {
        String name = text(attributes, named);
        if (name != null) {
            classes.add(hasClass);
            classes.add("has-" + name + suffix);
            return;
        }
        String value = text(attributes, custom);
        if (value != null) {
            classes.add(hasClass);
            style.append(property).append(": ").append(value).append(';');
        }
    }

    /** The attribute as text, or null when it is missing or not text (the schema keeps text only). */
    private static String text(JsonNode attributes, String key) {
        JsonNode value = attributes.get(key);
        return value != null && value.isTextual() ? value.textValue() : null;
    }
}
