package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** How a navigation's submenus open, as WordPress reads it from a submenu's context or a navigation's attributes. */
final class SubmenuVisibility {

    private SubmenuVisibility() {}

    /**
     * The submenu visibility of {@code values} (a submenu's context, or a navigation's attributes):
     *
     * <ul>
     *   <li>a legacy {@code openSubmenusOnClick} that is set (not null) decides: {@code "click"} when it is not empty
     *       as PHP reads it ({@code true}, {@code 1}, {@code "x"}), else {@code "hover"} ({@code false}, {@code 0},
     *       {@code "0"}, {@code ""}, an empty list);
     *   <li>else {@code submenuVisibility} when it is set: its text as it is ({@code "Click"} and {@code "bogus"} name
     *       no mode), or {@code ""} for a value that is not a text (a number, a boolean or a list name no mode either,
     *       as WordPress compares them strictly);
     *   <li>else {@code "hover"}.
     * </ul>
     */
    static String of(ObjectNode values) {
        JsonNode legacy = values.get("openSubmenusOnClick");
        if (legacy != null && !legacy.isNull()) {
            return PhpValues.truthy(legacy) ? "click" : "hover";
        }
        JsonNode visibility = values.get("submenuVisibility");
        if (visibility == null || visibility.isNull()) {
            return "hover";
        }
        return visibility.isTextual() ? visibility.textValue() : "";
    }
}
