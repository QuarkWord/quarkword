package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Optional;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * QuarkWord's side of the render parity tier: the answer of the function {@code fn} on the input {@code in}, in the
 * shape the php driver writes as {@code out}. Empty while QuarkWord has no implementation of {@code fn} yet; the
 * parity test then only checks that WordPress answered. Each task adds its functions.
 */
final class RenderFunctions {

    private final GlobalSettings settings;

    RenderFunctions(GlobalSettings settings) {
        this.settings = settings;
    }

    Optional<JsonNode> ours(String fn, ObjectNode in) {
        return switch (fn) {
            // Task 3
            case "settings" -> Optional.of(settings());
            case "do_blocks" -> Optional.empty();
            default -> throw new IllegalArgumentException("unknown parity fn " + fn);
        };
    }

    private ObjectNode settings() {
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.put("theme_has_theme_json", settings.themeHasThemeJson());
        out.set("settings", settings.settings());
        out.set("styles", settings.styles());
        return out;
    }
}
