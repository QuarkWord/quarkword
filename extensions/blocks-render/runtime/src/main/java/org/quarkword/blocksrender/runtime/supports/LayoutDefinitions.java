package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

/**
 * WordPress's layout definitions ({@code wp_get_layout_definitions}) as far as rendering reads them: the four layout
 * types by key, with their slug and the class name a container of that type gets. The shared {@code .is-layout-*}
 * rules of the global stylesheet are not part of block rendering. Internal to blocks-render, no compatibility promise.
 */
public final class LayoutDefinitions {

    /** A layout type: its slug and its container class. */
    public record Definition(String slug, String className) {}

    private static final Map<String, Definition> DEFINITIONS = Map.of(
            "default", new Definition("flow", "is-layout-flow"),
            "constrained", new Definition("constrained", "is-layout-constrained"),
            "flex", new Definition("flex", "is-layout-flex"),
            "grid", new Definition("grid", "is-layout-grid"));

    private LayoutDefinitions() {}

    /**
     * The container class of the layout type {@code type} (a layout's {@code type} value): a missing or null type is
     * {@code default} ({@code is-layout-flow}); a known key gives its class; anything else, an unknown name, a number,
     * a boolean or a container, gives {@code ""}.
     */
    public static String className(JsonNode type) {
        if (type == null || type.isMissingNode() || type.isNull()) {
            return DEFINITIONS.get("default").className();
        }
        if (!type.isTextual()) {
            return "";
        }
        Definition definition = DEFINITIONS.get(type.textValue());
        return definition == null ? "" : definition.className();
    }
}
