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
     * One theme file reference a resolution resolves, as {@code get_resolved_theme_uris} lists it.
     *
     * @param name the reference as written, {@code file:./} included
     * @param target the path it was found at, its keys joined by dots
     *     ({@code styles.blocks.core/group.background.backgroundImage.url})
     * @param href the URL it resolves to, as {@link #resolve} writes it
     */
    public record Link(String name, String target, String href) {

        public Link {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(href, "href");
        }
    }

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
        Kses kses = Kses.wordPress();
        for (String[] path : targets(data)) {
            JsonNode url = PhpArrays.getPath(data, path);
            if (isReference(url)) {
                PhpArrays.setPath(data, PhpArrays.NODES.textNode(href(kses, url.textValue(), themeFileUri)), path);
            }
        }
        return new ThemeJson(merged.environment(), merged.origin(), data, merged.warnings());
    }

    /**
     * {@code WP_Theme_JSON_Resolver::get_resolved_theme_uris()} of {@code data}'s raw data: the references
     * {@link #resolve} would resolve, in its order (the root's, then each block's in the data's order).
     */
    public static List<Link> links(ThemeJson data, UnaryOperator<String> themeFileUri) {
        Objects.requireNonNull(data, "data");
        return links(data.rawData(), themeFileUri);
    }

    /**
     * {@link #links(ThemeJson, UnaryOperator)} of theme.json-shaped data as it is (a document's raw data, a style
     * variation's or a user's data after the theme.json constructor); anything that is not an object has none.
     */
    public static List<Link> links(JsonNode data, UnaryOperator<String> themeFileUri) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(themeFileUri, "themeFileUri");
        List<Link> links = new ArrayList<>();
        if (!data.isObject()) {
            return links;
        }
        Kses kses = Kses.wordPress();
        for (String[] path : targets(data)) {
            JsonNode url = PhpArrays.getPath(data, path);
            if (isReference(url)) {
                links.add(new Link(url.textValue(), String.join(".", path), href(kses, url.textValue(), themeFileUri)));
            }
        }
        return links;
    }

    /** The paths a background image may be found at: the root's, then each block style's in the data's order. */
    private static List<String[]> targets(JsonNode data) {
        List<String[]> targets = new ArrayList<>();
        targets.add(new String[] {"styles", "background", "backgroundImage", "url"});
        JsonNode blocks = PhpArrays.getPath(data, "styles", "blocks");
        if (blocks.isObject()) {
            blocks.fieldNames()
                    .forEachRemaining(name -> targets.add(
                            new String[] {"styles", "blocks", name, "background", "backgroundImage", "url"}));
        }
        return targets;
    }

    private static boolean isReference(JsonNode url) {
        return url.isTextual() && url.textValue().startsWith(PREFIX);
    }

    private static String href(Kses kses, String reference, UnaryOperator<String> themeFileUri) {
        String href = themeFileUri.apply(reference.replace(PREFIX, ""));
        return kses.escUrlRaw(href == null ? "" : href);
    }
}
