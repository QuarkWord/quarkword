package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
import org.quarkword.lib.wpkses.Kses;

/** Theme file references ({@code file:./...}) in theme.json data, resolved to URLs. */
public final class ThemeFileUris {

    static final String PREFIX = "file:./";

    private ThemeFileUris() {}

    /**
     * {@code WP_Theme_JSON_Resolver::resolve_theme_file_uris()}: each {@code styles.background.backgroundImage.url}
     * of the root and of each block style that is a text starting with {@code file:./} becomes
     * {@code esc_url_raw(themeFileUri(rest))}, where {@code rest} is the text with every {@code file:./} removed and
     * {@code themeFileUri} is the caller's {@code get_theme_file_uri}. Returns a new document of the same origin.
     */
    public static ThemeJson resolve(ThemeJson merged, UnaryOperator<String> themeFileUri) {
        Objects.requireNonNull(merged, "merged");
        Objects.requireNonNull(themeFileUri, "themeFileUri");
        ObjectNode data = (ObjectNode) merged.rawData();
        List<String[]> targets = new ArrayList<>();
        targets.add(new String[] {"styles", "background", "backgroundImage", "url"});
        JsonNode blocks = PhpArrays.getPath(data, "styles", "blocks");
        if (blocks.isObject()) {
            blocks.fieldNames()
                    .forEachRemaining(name -> targets.add(
                            new String[] {"styles", "blocks", name, "background", "backgroundImage", "url"}));
        }
        Kses kses = Kses.wordPress();
        for (String[] path : targets) {
            JsonNode url = PhpArrays.getPath(data, path);
            if (url.isTextual() && url.textValue().startsWith(PREFIX)) {
                String rest = url.textValue().replace(PREFIX, "");
                String href = themeFileUri.apply(rest);
                PhpArrays.setPath(data, PhpArrays.NODES.textNode(kses.escUrlRaw(href == null ? "" : href)), path);
            }
        }
        return new ThemeJson(merged.environment(), merged.origin(), data, merged.warnings());
    }
}
