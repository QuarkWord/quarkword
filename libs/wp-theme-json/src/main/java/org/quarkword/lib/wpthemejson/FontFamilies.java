package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The font families whose faces WordPress prints in the {@code wp-fonts-local} element, read from theme.json data
 * ({@code WP_Font_Face_Resolver}). Each family comes back as WordPress hands it to {@link FontFaces}: a list of faces,
 * each an object with the face's keys in kebab case, the family's name as {@code font-family}, and {@code src} as a
 * list whose theme file references are resolved.
 */
public final class FontFamilies {

    private FontFamilies() {}

    /**
     * {@code WP_Font_Face_Resolver::get_fonts_from_theme_json()}: the families of the merged settings'
     * {@code typography.fontFamilies}, every origin in the settings' order (default, theme, custom), that have a
     * non-empty {@code fontFace} and a non-empty {@code fontFamily}, with no de-duplication: a family the user's
     * styles repeat is listed twice.
     *
     * <p>The family's name is its {@code fontFamily} cut at the first comma, with double and single quotes trimmed from
     * both ends ({@code "Qw Sans", sans-serif} gives {@code Qw Sans}); a family whose name is then empty is skipped.
     * Each face becomes a copy with that name as {@code font-family} (replacing the face's own), a non-empty
     * {@code src} as a list in which each text starting with {@code file:./} is replaced by
     * {@code fileUri.apply(text with every "file:./" removed)}, and every key in kebab case, as WordPress converts
     * them: a converted key takes the place of an existing one, keys PHP reads as integers are dropped, and a later
     * key converting to the same name wins. A face that is {@code null} or {@code false} is read as an empty face.
     *
     * <p>Where WordPress stops with a type error, the shape is read as absent: a family whose {@code fontFamily} is a
     * list or object, or whose {@code fontFace} is neither a list nor an object, is skipped, as is a face that is a
     * text, a number or {@code true}; a {@code src} entry that is not a text is kept as it is.
     *
     * @param mergedSettings the merged settings ({@link ThemeJson#settings()})
     * @param fileUri WordPress's {@code get_theme_file_uri} for the active theme: called once for each {@code src}
     *     text starting with {@code file:./}, with the text after removing every {@code file:./}; nothing else reaches
     *     it
     * @return the families in order, each a new list of new faces
     */
    public static List<JsonNode> fromSettings(JsonNode mergedSettings, UnaryOperator<String> fileUri) {
        Objects.requireNonNull(mergedSettings, "mergedSettings");
        Objects.requireNonNull(fileUri, "fileUri");
        JsonNode families = PhpArrays.getPath(mergedSettings, "typography", "fontFamilies");
        if (PhpArrays.isEmpty(families)) {
            return List.of();
        }
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode byOrigin : PhpArrays.values(families)) {
            parse(PhpArrays.values(byOrigin), fileUri, out);
        }
        return List.copyOf(out);
    }

    /**
     * {@code WP_Font_Face_Resolver::get_fonts_from_style_variations()}: the theme style variations' families, as the
     * Site Editor's canvas prints them besides the active ones. Each variation's non-empty
     * {@code settings.typography.fontFamilies.theme} is appended in list order (lists appended, text keys replacing an
     * earlier family of the same key, as PHP's {@code array_merge}), and the whole list is read as
     * {@link #fromSettings} reads one origin. Block style partials in the list are skipped, as WordPress lists only
     * the theme scope; a variation's {@code theme} families that are not a list or an object are skipped (WordPress
     * stops with a type error).
     *
     * @param themeScope the theme's style variations in WordPress's order ({@link StyleVariations#list})
     * @param fileUri as for {@link #fromSettings}
     * @return the families in order, each a new list of new faces
     */
    public static List<JsonNode> fromVariations(List<StyleVariation> themeScope, UnaryOperator<String> fileUri) {
        Objects.requireNonNull(themeScope, "themeScope");
        Objects.requireNonNull(fileUri, "fileUri");
        ObjectNode merged = PhpArrays.NODES.objectNode();
        int next = 0;
        for (StyleVariation variation : themeScope) {
            if (variation.blockScope()) {
                continue;
            }
            JsonNode theme = PhpArrays.getPath(variation.tree(), "settings", "typography", "fontFamilies", "theme");
            if (PhpArrays.isEmpty(theme) || !PhpArrays.isArray(theme)) {
                continue;
            }
            for (Iterator<Map.Entry<String, JsonNode>> it =
                            PhpArrays.asObject(theme).fields();
                    it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                if (PhpArrays.isIntegerKey(e.getKey())) {
                    merged.set(Integer.toString(next++), e.getValue());
                } else {
                    merged.set(e.getKey(), e.getValue());
                }
            }
        }
        List<JsonNode> out = new ArrayList<>();
        parse(PhpArrays.values(merged), fileUri, out);
        return List.copyOf(out);
    }

    /** {@code parse_settings} for one origin's definitions. */
    private static void parse(List<JsonNode> definitions, UnaryOperator<String> fileUri, List<JsonNode> out) {
        for (JsonNode definition : definitions) {
            if (!PhpArrays.isArray(definition)) {
                continue;
            }
            JsonNode faces = PhpArrays.get(definition, "fontFace");
            JsonNode family = PhpArrays.get(definition, "fontFamily");
            if (PhpArrays.isEmpty(faces) || PhpArrays.isEmpty(family) || PhpArrays.isArray(family)) {
                continue;
            }
            String name = name(PhpArrays.toPhpString(family));
            if (name.isEmpty() || name.equals("0") || !PhpArrays.isArray(faces)) {
                continue;
            }
            ArrayNode converted = PhpArrays.NODES.arrayNode();
            for (JsonNode face : PhpArrays.values(faces)) {
                ObjectNode c = convert(face, name, fileUri);
                if (c != null) {
                    converted.add(c);
                }
            }
            out.add(converted);
        }
    }

    /** {@code maybe_parse_name_from_comma_separated_list}: the part before the first comma, quotes trimmed. */
    static String name(String fontFamily) {
        int comma = fontFamily.indexOf(',');
        String name = comma < 0 ? fontFamily : fontFamily.substring(0, comma);
        int start = 0;
        int end = name.length();
        while (start < end && isQuote(name.charAt(start))) {
            start++;
        }
        while (end > start && isQuote(name.charAt(end - 1))) {
            end--;
        }
        return name.substring(start, end);
    }

    private static boolean isQuote(char c) {
        return c == '"' || c == '\'';
    }

    /** {@code convert_font_face_properties} for one face; null for a face WordPress stops on. */
    private static ObjectNode convert(JsonNode face, String name, UnaryOperator<String> fileUri) {
        ObjectNode out;
        if (face.isNull() || (face.isBoolean() && !face.booleanValue())) {
            out = PhpArrays.NODES.objectNode();
        } else if (PhpArrays.isArray(face)) {
            out = PhpArrays.asObject(PhpArrays.copy(face));
        } else {
            return null;
        }
        out.put("font-family", name);
        JsonNode src = out.get("src");
        if (src != null && !PhpArrays.isEmpty(src)) {
            out.set("src", resolve(src, fileUri));
        }
        // WordPress walks a snapshot of the keys: each value is written under its kebab-case key (in place when that
        // key exists), and the old key is removed when it differs or is an integer key
        List<Map.Entry<String, JsonNode>> snapshot = new ArrayList<>();
        out.fields().forEachRemaining(e -> snapshot.add(Map.entry(e.getKey(), e.getValue())));
        for (Map.Entry<String, JsonNode> e : snapshot) {
            String key = e.getKey();
            String kebab = StyleEngine.toKebabCase(key);
            out.set(kebab, e.getValue());
            if (!kebab.equals(key) || PhpArrays.isIntegerKey(key)) {
                out.remove(key);
            }
        }
        return out;
    }

    /** {@code to_theme_file_uri((array) $src)}: the list with each theme file reference resolved. */
    private static JsonNode resolve(JsonNode src, UnaryOperator<String> fileUri) {
        if (!PhpArrays.isArray(src)) {
            src = PhpArrays.NODES.arrayNode().add(src);
        }
        if (src.isArray()) {
            ArrayNode out = PhpArrays.NODES.arrayNode();
            for (JsonNode url : src) {
                out.add(resolveOne(url, fileUri));
            }
            return out;
        }
        ObjectNode out = PhpArrays.NODES.objectNode();
        src.properties().forEach(e -> out.set(e.getKey(), resolveOne(e.getValue(), fileUri)));
        return out;
    }

    private static JsonNode resolveOne(JsonNode url, UnaryOperator<String> fileUri) {
        if (!url.isTextual() || !url.textValue().startsWith(ThemeFileUris.PREFIX)) {
            return url;
        }
        String href = fileUri.apply(url.textValue().replace(ThemeFileUris.PREFIX, ""));
        return PhpArrays.NODES.textNode(href == null ? "" : href);
    }
}
